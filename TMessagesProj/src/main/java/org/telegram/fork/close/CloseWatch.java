package org.telegram.fork.close;

import android.os.SystemClock;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.fork.ForkAccounts;
import org.telegram.fork.ForkStore;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads what the close people of an account show, a few times a day and one after another. Only for people who
 * answer the owner in some way: they saved the owner as a contact, or they have written to the owner. What the
 * server returns already follows their privacy settings. Everything read stays in memory.
 * <p>
 * Called on the UI thread.
 */
public final class CloseWatch {

    /** The longest wait before asking again about someone who has not answered yet. */
    private static final long RETRY_MS = 5 * 60 * 1000L;
    /** The shortest wait between two looks at a person, whoever asks for it. */
    private static final long SOON_MS = 60 * 1000L;
    /** How often it is looked whether somebody's turn has come, while the process is awake. */
    private static final long TICK_MS = 20 * 1000L;
    /** The pause between two people, so that a long list is not asked about at once. */
    private static final long STEP_MS = 1500L;
    /** An answer that has not come after this long is not waited for. */
    private static final long ANSWER_MS = 30 * 1000L;
    /** Without news notifications the background only needs the clock for reminders, and birthdays change rarely. */
    private static final long REMINDER_TICK_MS = 60 * 60 * 1000L;
    private static final long REMINDER_LOOK_MS = 6 * 60 * 60 * 1000L;

    /** What a person shows right now, with what is needed to draw it. Held in memory only. */
    public static final class Shown {
        public final CloseBook.Current current = new CloseBook.Current();
        public TLRPC.Photo photo;
        public TL_stories.StoryItem story;
        public TLRPC.Document music;
    }

    private static final class Seen {
        Shown shown;
        long asked;
        boolean refused;
        /** A signal arrived too soon after a look and waits for its turn. */
        boolean signalled;
    }

    /** How one close person stands now. */
    public static final class State {
        public long id;
        public TLRPC.User user;
        /** Neither saved the owner nor ever wrote: nothing about them is read. */
        public boolean refused;
        public List<CloseBook.Item> news = new ArrayList<>();
        /** What they show, null until it is read. */
        public Shown shown;
        public int unread;
        public boolean unanswered;
        public int silentDays;
        /** The dates that come round within a week, the nearest first. */
        public List<CloseBook.Coming> coming = new ArrayList<>();
        public boolean planDue;

        public boolean needsAttention() {
            return !news.isEmpty() || unread > 0 || unanswered || planDue
                    || !coming.isEmpty() && coming.get(0).days == 0;
        }
    }

    private static final Map<String, Seen> seen = new HashMap<>();
    /** When the last answer came, by the user id of the account. */
    private static final Map<Long, Long> answered = new HashMap<>();
    /** People asked about and not yet answered for, and until when that is worth waiting. */
    private static int waiting;
    private static long waitingUntil;

    private CloseWatch() {
    }

    /** True while answers are on their way. */
    static boolean busy() {
        return waiting > 0 && SystemClock.elapsedRealtime() < waitingUntil;
    }

    private static void expect(long forMs) {
        waitingUntil = Math.max(waitingUntil, SystemClock.elapsedRealtime() + forMs);
    }

    public static CloseBook book(int account) {
        return new CloseBook(ForkStore.get(), ForkAccounts.userId(account));
    }

    /** When somebody of this account was last looked at, in milliseconds, 0 if not since the app started. */
    public static long lastLook(int account) {
        Long at = answered.get(ForkAccounts.userId(account));
        return at != null ? at : 0;
    }

    public static boolean hasPeople(int account) {
        return ForkAccounts.userId(account) != 0 && !book(account).people().isEmpty();
    }

    private static String key(int account, long personId) {
        return ForkAccounts.userId(account) + "." + personId;
    }

    private static boolean isPerson(TLRPC.User user) {
        return user != null && !user.bot && !user.self && !user.deleted && !UserObject.isService(user.id);
    }

    /** The time between two looks at a person, from the chosen period and the number of people watched. */
    static long pace() {
        int people = 0;
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (ForkAccounts.isListed(a)) {
                people += book(a).people().size();
            }
        }
        return CloseBook.pace(new CloseBook(ForkStore.get(), 0).period(), people);
    }

    /** How long until the background should wake again. */
    static long wake() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (CloseJobService.wants(a) && book(a).notifies()) {
                return pace();
            }
        }
        return Math.max(REMINDER_TICK_MS, pace());
    }

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (CloseJobService.wants(a)) {
                    refresh(a, false);
                }
            }
            CloseReminders.checkAll();
            AndroidUtilities.runOnUIThread(this, TICK_MS);
        }
    };

    /** Looks at the people in their turn for as long as the process is awake, in the background too. */
    public static void startClock() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, TICK_MS);
    }

    /**
     * The server has just told that something about a person changed: they are looked at now, not in their turn. It
     * tells this about new stories, names, usernames and photos, as long as the app is connected. May be called from
     * any thread.
     */
    public static void signal(int account, long personId) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!ForkAccounts.isListed(account) || !book(account).people().contains(personId)) {
                return;
            }
            Seen entry = seen.get(key(account, personId));
            long early = entry == null ? 0 : entry.asked + SOON_MS - System.currentTimeMillis();
            if (early <= 0) {
                look(account, Collections.singletonList(personId), SOON_MS);
            } else if (!entry.signalled) {
                entry.signalled = true;
                AndroidUtilities.runOnUIThread(() -> {
                    entry.signalled = false;
                    signal(account, personId);
                }, early + 100);
            }
        });
    }

    /**
     * Asks the server about the people whose turn has come; {@code now} when the owner opens the screen or asks for
     * it, which waits only a minute since the last look.
     *
     * @return how many people are being asked about.
     */
    public static int refresh(int account, boolean now) {
        CloseBook book = book(account);
        long pause = book.notifies() ? pace() : Math.max(REMINDER_LOOK_MS, pace());
        return look(account, book.people(), now ? SOON_MS : pause);
    }

    private static int look(int account, List<Long> people, long pause) {
        long now = System.currentTimeMillis();
        List<Long> due = new ArrayList<>();
        for (long personId : people) {
            String key = key(account, personId);
            Seen entry = seen.get(key);
            if (entry == null) {
                seen.put(key, entry = new Seen());
            }
            long wait = entry.shown == null ? Math.min(RETRY_MS, pause) : pause;
            if (entry.asked == 0 || now - entry.asked >= wait) {
                entry.asked = now;
                due.add(personId);
            }
        }
        if (due.isEmpty()) {
            return 0;
        }
        ConnectionsManager.getInstance(account).resumeNetworkMaybe();
        if (!busy()) {
            waiting = 0;
        }
        waiting += due.size();
        expect(ANSWER_MS + STEP_MS * due.size());
        MessagesController controller = MessagesController.getInstance(account);
        MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            ArrayList<TLRPC.User> loaded = new ArrayList<>();
            Set<Long> wrote = new HashSet<>();
            for (long personId : due) {
                if (controller.getUser(personId) == null) {
                    TLRPC.User user = storage.getUser(personId);
                    if (user != null) {
                        loaded.add(user);
                    }
                }
                if (hasWritten(storage, personId)) {
                    wrote.add(personId);
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                controller.putUsers(loaded, true);
                ask(account, due, wrote);
            });
        });
        return due.size();
    }

    private static void ask(int account, List<Long> due, Set<Long> wrote) {
        int turn = 0;
        for (long personId : due) {
            TLRPC.User user = MessagesController.getInstance(account).getUser(personId);
            Seen entry = seen.get(key(account, personId));
            if (entry == null || !isPerson(user)) {
                waiting--;
                continue;
            }
            entry.refused = !user.mutual_contact && !wrote.contains(personId);
            if (entry.refused) {
                entry.shown = null;
                waiting--;
                continue;
            }
            AndroidUtilities.runOnUIThread(() -> load(account, user, entry), STEP_MS * turn++);
        }
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
    }

    private static void load(int account, TLRPC.User user, Seen entry) {
        if (!book(account).people().contains(user.id)) {
            waiting--;
            return;
        }
        MessagesController.getInstance(account).loadFullUser(user, 0, true, full -> {
            // the answer brought a newer record of the person than the one asked with
            TLRPC.User newer = MessagesController.getInstance(account).getUser(user.id);
            Shown shown = read(full, newer != null ? newer : user);
            AndroidUtilities.runOnUIThread(() -> {
                TL_stories.StoryItem story = shown.story;
                if (story != null && story.media == null) {
                    // the profile may only name the story: fetching it does not count as watching it
                    fetchStory(account, user.id, story, whole -> {
                        shown.story = whole;
                        arrived(account, user, entry, shown);
                    });
                } else {
                    arrived(account, user, entry, shown);
                }
            });
        });
    }

    private static void arrived(int account, TLRPC.User user, Seen entry, Shown shown) {
        waiting--;
        if (!book(account).people().contains(user.id)) {
            return;
        }
        entry.shown = shown;
        answered.put(ForkAccounts.userId(account), System.currentTimeMillis());
        // the first look only remembers the state; later ones announce what is new
        CloseNotifier.announce(account, user, shown);
        CloseReminders.check(account);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
    }

    private static void fetchStory(int account, long personId, TL_stories.StoryItem named,
                                   Utilities.Callback<TL_stories.StoryItem> done) {
        TL_stories.TL_stories_getStoriesByID req = new TL_stories.TL_stories_getStoriesByID();
        req.peer = MessagesController.getInstance(account).getInputPeer(personId);
        req.id.add(named.id);
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TL_stories.StoryItem found = named;
            if (response instanceof TL_stories.TL_stories_stories) {
                for (TL_stories.StoryItem item : ((TL_stories.TL_stories_stories) response).stories) {
                    if (item.id == named.id && item.media != null) {
                        item.dialogId = personId;
                        found = item;
                    }
                }
            }
            done.run(found);
        }));
    }

    /** On the storage queue: whether the history on this device holds a message from them. */
    private static boolean hasWritten(MessagesStorage storage, long personId) {
        try {
            SQLiteCursor cursor = storage.getDatabase().queryFinalized(String.format(Locale.US,
                    "SELECT 1 FROM messages_v2 WHERE uid = %d AND out = 0 LIMIT 1", personId));
            try {
                return cursor.next();
            } finally {
                cursor.dispose();
            }
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /** The people who may be added: those who wrote to the owner, then the other mutual contacts. */
    public static void candidates(int account, Utilities.Callback<ArrayList<TLRPC.User>> done) {
        MessagesController controller = MessagesController.getInstance(account);
        MessagesStorage storage = MessagesStorage.getInstance(account);
        List<Long> contacts = new ArrayList<>();
        for (TLRPC.TL_contact contact : new ArrayList<>(ContactsController.getInstance(account).contacts)) {
            contacts.add(contact.user_id);
        }
        storage.getStorageQueue().postRunnable(() -> {
            Set<Long> wrote = new LinkedHashSet<>();
            try {
                SQLiteCursor cursor = storage.getDatabase().queryFinalized(
                        "SELECT uid FROM messages_v2 WHERE uid > 0 AND out = 0 GROUP BY uid ORDER BY MAX(date) DESC");
                try {
                    while (cursor.next()) {
                        wrote.add(cursor.longValue(0));
                    }
                } finally {
                    cursor.dispose();
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            Set<Long> ids = new LinkedHashSet<>(wrote);
            ids.addAll(contacts);
            ArrayList<TLRPC.User> found = new ArrayList<>();
            ArrayList<TLRPC.User> loaded = new ArrayList<>();
            ArrayList<TLRPC.User> others = new ArrayList<>();
            for (long id : ids) {
                TLRPC.User user = controller.getUser(id);
                if (user == null) {
                    user = storage.getUser(id);
                    if (user != null) {
                        loaded.add(user);
                    }
                }
                if (!isPerson(user)) {
                    continue;
                }
                if (wrote.contains(id)) {
                    found.add(user);
                } else if (user.mutual_contact) {
                    others.add(user);
                }
            }
            Collections.sort(others, (a, b) -> UserObject.getUserName(a).compareToIgnoreCase(UserObject.getUserName(b)));
            found.addAll(others);
            AndroidUtilities.runOnUIThread(() -> {
                controller.putUsers(loaded, true);
                done.run(found);
            });
        });
    }

    private static Shown read(TLRPC.UserFull full, TLRPC.User known) {
        Shown shown = new Shown();
        shown.photo = full.profile_photo;
        shown.music = full.saved_music;
        CloseBook.Current current = shown.current;
        // a saved contact answers with the name the owner gave, which says nothing about them
        if (!known.contact) {
            // as sent, not as the app would arrange it: changing a display setting is not news
            current.name = ((known.first_name != null ? known.first_name : "") + " "
                    + (known.last_name != null ? known.last_name : "")).trim();
            current.nameDate = full.settings != null ? full.settings.name_change_date : 0;
        }
        current.about = full.about;
        current.username = UserObject.getPublicUsername(full.user != null ? full.user : known);
        current.channelId = full.personal_channel_id;
        current.photoDate = full.profile_photo != null ? full.profile_photo.date : 0;
        current.musicId = full.saved_music != null ? full.saved_music.id : 0;
        if (full.birthday != null) {
            current.birthDay = full.birthday.day;
            current.birthMonth = full.birthday.month;
            current.birthYear = full.birthday.year;
        }
        if (full.stories != null) {
            for (TL_stories.StoryItem story : full.stories.stories) {
                if (!(story instanceof TL_stories.TL_storyItemDeleted) && story.id > current.storyMaxId) {
                    current.storyMaxId = story.id;
                    current.storyDate = story.date;
                    story.dialogId = known.id;
                    shown.story = story;
                }
            }
        }
        return shown;
    }

    public static State state(int account, long personId) {
        State state = new State();
        state.id = personId;
        MessagesController controller = MessagesController.getInstance(account);
        state.user = controller.getUser(personId);
        CloseBook book = book(account);
        state.planDue = !book.duePlans(personId, today()).isEmpty();

        long now = ConnectionsManager.getInstance(account).getCurrentTime();
        TLRPC.Dialog dialog = controller.dialogs_dict.get(personId);
        if (dialog != null) {
            state.unread = dialog.unread_count;
            ArrayList<MessageObject> last = controller.dialogMessage.get(personId);
            boolean incoming = last != null && !last.isEmpty() && !last.get(0).isOut();
            state.unanswered = CloseBook.unanswered(incoming, dialog.last_message_date, now);
            state.silentDays = CloseBook.silentDays(dialog.last_message_date, now);
        }

        Seen entry = seen.get(key(account, personId));
        state.refused = entry != null && entry.refused;
        if (entry != null && entry.shown != null) {
            state.shown = entry.shown;
            state.news = book.items(personId, entry.shown.current, now);
        }
        // dates written down here are known without reading the person
        state.coming = book.coming(personId, current(account, personId), today(), CloseBook.REMIND_DAYS[0]);
        return state;
    }

    /** What the person showed at the last look, null before the first one. */
    public static CloseBook.Current current(int account, long personId) {
        Seen entry = seen.get(key(account, personId));
        return entry != null && entry.shown != null ? entry.shown.current : null;
    }

    /** The person's profile as last read, null before the first look. */
    public static Shown shown(int account, long personId) {
        Seen entry = seen.get(key(account, personId));
        return entry != null ? entry.shown : null;
    }

    public static void markSeen(int account, long personId) {
        Seen entry = seen.get(key(account, personId));
        if (entry != null && entry.shown != null) {
            book(account).markSeen(personId, entry.shown.current);
            CloseNotifier.cancel(account, personId);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
        }
    }

    public static int attentionCount(int account) {
        int count = 0;
        for (long personId : book(account).people()) {
            if (state(account, personId).needsAttention()) {
                count++;
            }
        }
        return count;
    }

    /** Today as yyyymmdd. */
    public static int today() {
        Calendar calendar = Calendar.getInstance();
        return calendar.get(Calendar.YEAR) * 10000 + (calendar.get(Calendar.MONTH) + 1) * 100
                + calendar.get(Calendar.DAY_OF_MONTH);
    }

    /** Signing out removes the list and the diary from the device. */
    public static void onLogout(int account) {
        if (ForkAccounts.userId(account) != 0) {
            org.telegram.fork.tools.TakeoutExport.onLogout(account);
            CloseNotifier.cancelAll(account);
            book(account).clearAll();
            ForkStore.get().put("album." + ForkAccounts.userId(account), null);
        }
    }
}
