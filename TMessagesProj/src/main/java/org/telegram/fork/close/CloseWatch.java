package org.telegram.fork.close;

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
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.EnumSet;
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

    private static final long FRESH_MS = 4 * 60 * 60 * 1000L;
    private static final long RETRY_MS = 5 * 60 * 1000L;
    private static final long FORCED_MS = 30 * 60 * 1000L;
    /** The pause between two people, so that a long list is not asked about at once. */
    private static final long STEP_MS = 1500L;

    private static final class Seen {
        CloseBook.Current current;
        long asked;
        boolean refused;
    }

    /** How one close person stands now. */
    public static final class State {
        public long id;
        public TLRPC.User user;
        /** Neither saved the owner nor ever wrote: nothing about them is read. */
        public boolean refused;
        public EnumSet<CloseBook.News> news = EnumSet.noneOf(CloseBook.News.class);
        public int unread;
        public boolean unanswered;
        public int silentDays;
        /** Days until the birthday when it is within a week, else -1. */
        public int birthdayIn = -1;
        public boolean planDue;

        public boolean needsAttention() {
            return !news.isEmpty() || unread > 0 || unanswered || planDue || birthdayIn == 0;
        }
    }

    private static final Map<String, Seen> seen = new HashMap<>();

    private CloseWatch() {
    }

    public static CloseBook book(int account) {
        return new CloseBook(ForkStore.get(), ForkAccounts.userId(account));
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

    /** Asks the server about the people whose state is old; {@code force} when the owner opens the screen. */
    public static void refresh(int account, boolean force) {
        long now = System.currentTimeMillis();
        List<Long> due = new ArrayList<>();
        for (long personId : book(account).people()) {
            String key = key(account, personId);
            Seen entry = seen.get(key);
            if (entry == null) {
                seen.put(key, entry = new Seen());
            }
            long wait = entry.current == null ? RETRY_MS : force ? FORCED_MS : FRESH_MS;
            if (entry.asked == 0 || now - entry.asked >= wait) {
                entry.asked = now;
                due.add(personId);
            }
        }
        if (due.isEmpty()) {
            return;
        }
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
    }

    private static void ask(int account, List<Long> due, Set<Long> wrote) {
        int turn = 0;
        for (long personId : due) {
            TLRPC.User user = MessagesController.getInstance(account).getUser(personId);
            Seen entry = seen.get(key(account, personId));
            if (entry == null || !isPerson(user)) {
                continue;
            }
            entry.refused = !user.mutual_contact && !wrote.contains(personId);
            if (entry.refused) {
                entry.current = null;
                continue;
            }
            AndroidUtilities.runOnUIThread(() -> load(account, user, entry), STEP_MS * turn++);
        }
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
    }

    private static void load(int account, TLRPC.User user, Seen entry) {
        if (!book(account).people().contains(user.id)) {
            return;
        }
        MessagesController.getInstance(account).loadFullUser(user, 0, true, full -> {
            CloseBook.Current current = read(full, user);
            AndroidUtilities.runOnUIThread(() -> {
                entry.current = current;
                // the first look only remembers the state
                book(account).news(user.id, current);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
            });
        });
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

    private static CloseBook.Current read(TLRPC.UserFull full, TLRPC.User known) {
        CloseBook.Current current = new CloseBook.Current();
        current.about = full.about;
        current.username = UserObject.getPublicUsername(full.user != null ? full.user : known);
        current.channelId = full.personal_channel_id;
        current.photoDate = full.profile_photo != null ? full.profile_photo.date : 0;
        current.musicId = full.saved_music != null ? full.saved_music.id : 0;
        if (full.birthday != null) {
            current.birthDay = full.birthday.day;
            current.birthMonth = full.birthday.month;
        }
        if (full.stories != null) {
            for (TL_stories.StoryItem story : full.stories.stories) {
                if (!(story instanceof TL_stories.TL_storyItemDeleted)) {
                    current.storyMaxId = Math.max(current.storyMaxId, story.id);
                }
            }
        }
        return current;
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
        if (entry != null && entry.current != null) {
            state.news = book.news(personId, entry.current);
            Calendar calendar = Calendar.getInstance();
            int days = CloseBook.daysUntilBirthday(entry.current.birthDay, entry.current.birthMonth,
                    calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
            state.birthdayIn = days <= 7 ? days : -1;
        }
        return state;
    }

    public static void markSeen(int account, long personId) {
        Seen entry = seen.get(key(account, personId));
        if (entry != null && entry.current != null) {
            book(account).markSeen(personId, entry.current);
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
            book(account).clearAll();
        }
    }
}
