package org.telegram.fork.tools;

import static org.telegram.messenger.LocaleController.getString;

import org.telegram.fork.ForkStore;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The owner's export of their own data, done the way https://core.telegram.org/api/takeout asks: contacts, left
 * channels and the words of private chats and groups, into one zip file on the device. No files are downloaded.
 * Chats and messages that forbid copying, and messages meant to disappear, are left out.
 * <p>
 * One export at a time. It runs while the process lives; the screen reads {@link #current()} to follow it.
 */
public final class TakeoutExport {

    public enum Status { RUNNING, DONE, FAILED }

    /** What the owner chose to export. */
    public static final class Options {
        public boolean contacts = true;
        public boolean left = true;
        public boolean privates;
        public boolean groups;
        /** Messages older than this moment, in seconds, are left out; 0 for all. */
        public int since;
    }

    private static final String NAME = "fork_export.zip";
    private static final String DONE_KEY = "export.done";
    private static final int PAGE = 100;

    private static final class Target {
        long dialogId;
        String title;
        TLRPC.InputPeer input;
        /** The parts of the history that listed this chat. */
        final TreeSet<Integer> ranges = new TreeSet<>();
    }

    private interface Then {
        void run(TLObject response) throws IOException;
    }

    private interface Otherwise {
        void run(String error) throws IOException;
    }

    private static DispatchQueue queue;
    /** Read and replaced on the UI thread. */
    private static TakeoutExport current;

    private final int account;
    private final long userId;
    private final Options options;

    private volatile boolean cancelled;
    private volatile Status status = Status.RUNNING;
    private volatile int chatsDone;
    private volatile int chatsTotal;
    private volatile int messages;
    private volatile int leftOut;
    private volatile int waitSeconds;
    private volatile String error;

    // only touched on the export queue
    private long takeout;
    private ZipOutputStream zip;
    private final List<ForkRequests.Range> ranges = new ArrayList<>();
    private final Map<Long, Target> targets = new LinkedHashMap<>();
    private final Map<Long, String> names = new HashMap<>();

    private TakeoutExport(int account, Options options) {
        this.account = account;
        this.userId = UserConfig.getInstance(account).getClientUserId();
        this.options = options;
    }

    /** The export running or last finished since the app started, or null. */
    public static TakeoutExport current() {
        return current;
    }

    public Status status() {
        return status;
    }

    public long userId() {
        return userId;
    }

    public int chatsDone() {
        return chatsDone;
    }

    public int chatsTotal() {
        return chatsTotal;
    }

    public int messages() {
        return messages;
    }

    /** Messages and chats left out because they forbid copying or could not be read. */
    public int leftOut() {
        return leftOut;
    }

    /** How long the server wants the export to wait for safety, 0 when that is not why it failed. */
    public int waitSeconds() {
        return waitSeconds;
    }

    public String error() {
        return error;
    }

    /** @return false while another export runs. UI thread. */
    public static boolean start(int account, Options options) {
        if (current != null && current.status == Status.RUNNING) {
            return false;
        }
        discard();
        TakeoutExport export = new TakeoutExport(account, options);
        current = export;
        queue().postRunnable(() -> export.guard(export::begin));
        return true;
    }

    /** The finished file of this account, or null. */
    public static File ready(int account) {
        String owner = ForkStore.get().get(DONE_KEY);
        File file = file(NAME);
        return Long.toString(UserConfig.getInstance(account).getClientUserId()).equals(owner) && file.exists()
                ? file : null;
    }

    /** Stops a running export and removes whatever was written. UI thread. */
    public static void discard() {
        TakeoutExport export = current;
        current = null;
        ForkStore.get().put(DONE_KEY, null);
        if (export != null) {
            export.cancelled = true;
        }
        queue().postRunnable(() -> {
            if (export != null && export.status == Status.RUNNING) {
                export.finishOnServer(false);
                export.close();
            }
            delete(NAME);
            delete(NAME + ".part");
        });
    }

    /** Signing out takes the account's export with it. */
    public static void onLogout(int account) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (current != null && current.userId == userId || ready(account) != null) {
            discard();
        }
    }

    private static synchronized DispatchQueue queue() {
        if (queue == null) {
            queue = new DispatchQueue("forkExport");
        }
        return queue;
    }

    private static File file(String name) {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), name);
    }

    private static void delete(String name) {
        File file = file(name);
        if (file.exists() && !file.delete()) {
            FileLog.e("fork export: could not delete " + name);
        }
    }

    private interface Step {
        void run() throws IOException;
    }

    private void guard(Step step) {
        if (cancelled) {
            return;
        }
        try {
            step.run();
        } catch (Exception e) {
            FileLog.e(e);
            fail(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void ask(TLObject request, Then then, Otherwise otherwise) {
        ask(request, 0, then, otherwise);
    }

    private void ask(TLObject request, int flags, Then then, Otherwise otherwise) {
        ConnectionsManager connection = ConnectionsManager.getInstance(account);
        connection.resumeNetworkMaybe();
        connection.sendRequest(request, (response, failure) -> queue().postRunnable(() -> guard(() -> {
            if (failure != null) {
                otherwise.run(failure.text);
            } else if (response == null) {
                otherwise.run("empty answer");
            } else {
                then.run(response);
            }
        })), flags);
    }

    private TLObject inside(TLObject query) {
        return new ForkRequests.WithTakeout(takeout, query);
    }

    private void begin() throws IOException {
        zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file(NAME + ".part"))));
        ForkRequests.InitTakeout req = new ForkRequests.InitTakeout();
        req.contacts = options.contacts;
        req.users = options.privates;
        req.chats = options.groups;
        req.megagroups = options.groups || options.left;
        req.channels = options.left;
        ask(req, ConnectionsManager.RequestFlagFailOnServerErrors, response -> {
            takeout = ((ForkRequests.Takeout) response).id;
            contacts();
        }, failure -> {
            waitSeconds = ExportText.waitSeconds(failure);
            fail(failure);
        });
    }

    @SuppressWarnings("unchecked")
    private void contacts() throws IOException {
        if (!options.contacts) {
            leftChannels(new StringBuilder(), 0);
            return;
        }
        ask(inside(new ForkRequests.GetSaved()), response -> {
            StringBuilder out = new StringBuilder(ExportText.csv("phone", "first_name", "last_name", "saved"))
                    .append('\n');
            for (ForkRequests.SavedContact contact : ((Vector<ForkRequests.SavedContact>) response).objects) {
                out.append(ExportText.csv(contact.phone, contact.firstName, contact.lastName,
                        contact.date > 0 ? time(contact.date) : "")).append('\n');
            }
            entry("contacts.csv", out.toString());
            leftChannels(new StringBuilder(), 0);
        }, this::fail);
    }

    private void leftChannels(StringBuilder out, int offset) throws IOException {
        if (!options.left) {
            splitRanges();
            return;
        }
        if (offset == 0) {
            out.append(ExportText.csv("title", "id", "username")).append('\n');
        }
        ForkRequests.GetLeftChannels req = new ForkRequests.GetLeftChannels();
        req.offset = offset;
        ask(inside(req), response -> {
            TLRPC.messages_Chats found = (TLRPC.messages_Chats) response;
            for (TLRPC.Chat chat : found.chats) {
                out.append(ExportText.csv(chat.title, Long.toString(chat.id),
                        chat.username != null ? chat.username : "")).append('\n');
            }
            if (found instanceof TLRPC.TL_messages_chatsSlice && !found.chats.isEmpty()) {
                leftChannels(out, offset + found.chats.size());
            } else {
                entry("left_channels.csv", out.toString());
                splitRanges();
            }
        }, this::fail);
    }

    @SuppressWarnings("unchecked")
    private void splitRanges() throws IOException {
        if (!options.privates && !options.groups) {
            finish();
            return;
        }
        ask(inside(new ForkRequests.GetSplitRanges()), response -> {
            ranges.addAll(((Vector<ForkRequests.Range>) response).objects);
            dialogs(0, 0, 0, 0, new TLRPC.TL_inputPeerEmpty());
        }, this::fail);
    }

    /** Lists the chats of one range, the main list and then the archive. */
    private void dialogs(int range, int folder, int offsetDate, int offsetId, TLRPC.InputPeer offsetPeer)
            throws IOException {
        if (range >= ranges.size()) {
            chatsTotal = targets.size();
            history(new ArrayList<>(targets.values()), 0);
            return;
        }
        TLRPC.TL_messages_getDialogs req = new TLRPC.TL_messages_getDialogs();
        if (folder != 0) {
            req.flags = TLObject.FLAG_1;
            req.folder_id = folder;
        }
        req.offset_date = offsetDate;
        req.offset_id = offsetId;
        req.offset_peer = offsetPeer;
        req.limit = PAGE;
        Step next = () -> {
            if (folder == 0) {
                dialogs(range, 1, 0, 0, new TLRPC.TL_inputPeerEmpty());
            } else {
                dialogs(range + 1, 0, 0, 0, new TLRPC.TL_inputPeerEmpty());
            }
        };
        ask(inside(new ForkRequests.WithRange(ranges.get(range), req)), response -> {
            TLRPC.messages_Dialogs found = (TLRPC.messages_Dialogs) response;
            Map<Long, TLRPC.User> users = new HashMap<>();
            Map<Long, TLRPC.Chat> chats = new HashMap<>();
            for (TLRPC.User user : found.users) {
                users.put(user.id, user);
                names.put(user.id, UserObject.getUserName(user));
            }
            for (TLRPC.Chat chat : found.chats) {
                chats.put(chat.id, chat);
                names.put(-chat.id, chat.title);
            }
            int date = 0;
            int id = 0;
            TLRPC.InputPeer peer = null;
            for (TLRPC.Dialog dialog : found.dialogs) {
                if (dialog instanceof TLRPC.TL_dialogFolder || dialog.peer == null) {
                    continue;
                }
                long dialogId = DialogObject.getPeerDialogId(dialog.peer);
                TLRPC.InputPeer input = input(dialogId, users, chats);
                if (input == null) {
                    continue;
                }
                for (TLRPC.Message message : found.messages) {
                    if (message.id == dialog.top_message && DialogObject.getPeerDialogId(message.peer_id) == dialogId) {
                        date = message.date;
                        id = message.id;
                        peer = input;
                        break;
                    }
                }
                Target target = targets.get(dialogId);
                if (target == null) {
                    target = target(dialogId, input, users, chats);
                    if (target == null) {
                        continue;
                    }
                    targets.put(dialogId, target);
                }
                target.ranges.add(range);
            }
            // an offset that does not go further back would ask for the same pages for ever
            boolean moved = peer != null && (offsetDate == 0 || date < offsetDate
                    || date == offsetDate && id != offsetId);
            if (found instanceof TLRPC.TL_messages_dialogsSlice && moved) {
                dialogs(range, folder, date, id, peer);
            } else {
                next.run();
            }
        }, this::fail);
    }

    private TLRPC.InputPeer input(long dialogId, Map<Long, TLRPC.User> users, Map<Long, TLRPC.Chat> chats) {
        if (dialogId == userId) {
            return new TLRPC.TL_inputPeerSelf();
        }
        if (DialogObject.isUserDialog(dialogId)) {
            TLRPC.User user = users.get(dialogId);
            if (user == null) {
                return null;
            }
            TLRPC.TL_inputPeerUser input = new TLRPC.TL_inputPeerUser();
            input.user_id = user.id;
            input.access_hash = user.access_hash;
            return input;
        }
        TLRPC.Chat chat = chats.get(-dialogId);
        if (chat == null) {
            return null;
        }
        if (ChatObject.isChannel(chat)) {
            TLRPC.TL_inputPeerChannel input = new TLRPC.TL_inputPeerChannel();
            input.channel_id = chat.id;
            input.access_hash = chat.access_hash;
            return input;
        }
        TLRPC.TL_inputPeerChat input = new TLRPC.TL_inputPeerChat();
        input.chat_id = chat.id;
        return input;
    }

    /** @return null for a chat that does not belong in the export. */
    private Target target(long dialogId, TLRPC.InputPeer input, Map<Long, TLRPC.User> users,
                          Map<Long, TLRPC.Chat> chats) {
        Target target = new Target();
        target.dialogId = dialogId;
        target.input = input;
        if (DialogObject.isUserDialog(dialogId)) {
            if (!options.privates) {
                return null;
            }
            target.title = dialogId == userId ? getString(R.string.SavedMessages) : names.get(dialogId);
            return target;
        }
        TLRPC.Chat chat = chats.get(-dialogId);
        if (!options.groups || chat == null || ChatObject.isChannelAndNotMegaGroup(chat)
                || chat instanceof TLRPC.TL_chatForbidden || chat instanceof TLRPC.TL_channelForbidden) {
            return null;
        }
        if (chat.noforwards) {
            leftOut++;
            // remembered as seen, so that another range does not count it again
            targets.put(dialogId, target);
            target.input = null;
            target.title = chat.title;
            return null;
        }
        target.title = chat.title;
        return target;
    }

    private void history(List<Target> all, int index) throws IOException {
        chatsDone = index;
        if (index >= all.size()) {
            finish();
            return;
        }
        Target target = all.get(index);
        if (target.input == null) {
            history(all, index + 1);
            return;
        }
        // the newest part first, so that the file runs from new to old throughout
        List<Integer> parts = new ArrayList<>(target.ranges.descendingSet());
        if (!(target.input instanceof TLRPC.TL_inputPeerUser)) {
            part(all, index, parts, 0, 0, new boolean[1]);
            return;
        }
        // a private chat can forbid copying as a whole, which only the profile tells
        TLRPC.TL_inputUser user = new TLRPC.TL_inputUser();
        user.user_id = target.input.user_id;
        user.access_hash = target.input.access_hash;
        TLRPC.TL_users_getFullUser req = new TLRPC.TL_users_getFullUser();
        req.id = user;
        ask(req, response -> {
            TLRPC.UserFull full = ((TLRPC.TL_users_userFull) response).full_user;
            if (full.noforwards_my_enabled || full.noforwards_peer_enabled) {
                leftOut++;
                history(all, index + 1);
            } else {
                part(all, index, parts, 0, 0, new boolean[1]);
            }
        }, failure -> {
            // when that cannot be learnt, the chat is not copied
            leftOut++;
            history(all, index + 1);
        });
    }

    private void part(List<Target> all, int index, List<Integer> parts, int part, int offsetId, boolean[] opened)
            throws IOException {
        Target target = all.get(index);
        if (part >= parts.size()) {
            nextChat(all, index, opened[0]);
            return;
        }
        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = target.input;
        req.offset_id = offsetId;
        req.limit = PAGE;
        ask(inside(new ForkRequests.WithRange(ranges.get(parts.get(part)), req)), response -> {
            TLRPC.messages_Messages found = (TLRPC.messages_Messages) response;
            for (TLRPC.User user : found.users) {
                names.put(user.id, UserObject.getUserName(user));
            }
            for (TLRPC.Chat chat : found.chats) {
                names.put(-chat.id, chat.title);
            }
            StringBuilder out = new StringBuilder();
            int oldest = 0;
            boolean reachedStart = false;
            for (TLRPC.Message message : found.messages) {
                if (message.id > 0 && (oldest == 0 || message.id < oldest)) {
                    oldest = message.id;
                }
                if (message instanceof TLRPC.TL_messageEmpty || message instanceof TLRPC.TL_messageService) {
                    continue;
                }
                if (message.date < options.since) {
                    reachedStart = true;
                    continue;
                }
                boolean vanishing = message.media != null && message.media.ttl_seconds != 0;
                if (!ExportText.keeps(message.noforwards, message.ttl | message.ttl_period, vanishing)) {
                    leftOut++;
                    continue;
                }
                line(out, target, message);
                messages++;
            }
            if (out.length() > 0) {
                if (!opened[0]) {
                    zip.putNextEntry(new ZipEntry("chats/" + ExportText.fileName(target.title, target.dialogId) + ".txt"));
                    opened[0] = true;
                }
                zip.write(out.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (reachedStart) {
                // everything older is outside the chosen time
                nextChat(all, index, opened[0]);
            } else if (found.messages.isEmpty() || oldest == 0 || offsetId != 0 && oldest >= offsetId) {
                part(all, index, parts, part + 1, 0, opened);
            } else {
                part(all, index, parts, part, oldest, opened);
            }
        }, failure -> {
            if (failure != null && failure.startsWith("TAKEOUT")) {
                fail(failure);
                return;
            }
            // a chat that cannot be read does not stop the others
            leftOut++;
            nextChat(all, index, opened[0]);
        });
    }

    private void nextChat(List<Target> all, int index, boolean opened) throws IOException {
        if (opened) {
            zip.closeEntry();
        }
        history(all, index + 1);
    }

    private void line(StringBuilder out, Target target, TLRPC.Message message) {
        String sender = null;
        if (message.out) {
            sender = getString(R.string.ForkExportMe);
        } else if (message.from_id != null) {
            sender = names.get(DialogObject.getPeerDialogId(message.from_id));
        }
        if (sender == null) {
            sender = target.title;
        }
        out.append('[').append(time(message.date)).append("] ").append(sender).append(": ");
        String kind = kind(message.media);
        if (kind != null) {
            out.append('[').append(kind).append("] ");
        }
        if (message.message != null) {
            // further lines are indented, so that they cannot pass for messages of their own
            out.append(message.message.replace("\r", "").replace("\n", "\n    "));
        }
        out.append('\n');
    }

    private static String kind(TLRPC.MessageMedia media) {
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return getString(R.string.AttachPhoto);
        }
        if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            if (MessageObject.isStickerDocument(media.document)) {
                return getString(R.string.AttachSticker);
            }
            if (MessageObject.isVoiceDocument(media.document)) {
                return getString(R.string.AttachAudio);
            }
            if (MessageObject.isMusicDocument(media.document)) {
                return getString(R.string.AttachMusic);
            }
            if (MessageObject.isVideoDocument(media.document)
                    || MessageObject.isRoundVideoDocument(media.document)) {
                return getString(R.string.AttachVideo);
            }
            return getString(R.string.AttachDocument);
        }
        if (media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaVenue) {
            return getString(R.string.AttachLocation);
        }
        if (media instanceof TLRPC.TL_messageMediaContact) {
            return getString(R.string.AttachContact);
        }
        if (media instanceof TLRPC.TL_messageMediaPoll) {
            return getString(R.string.Poll);
        }
        return null;
    }

    private static String time(int seconds) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(seconds * 1000L));
    }

    private void entry(String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private void finish() throws IOException {
        entry("README.txt", getString(R.string.ForkExportReadme));
        zip.close();
        zip = null;
        if (!file(NAME + ".part").renameTo(file(NAME))) {
            throw new IOException("rename");
        }
        finishOnServer(true);
        chatsDone = chatsTotal;
        ForkStore.get().put(DONE_KEY, Long.toString(userId));
        status = Status.DONE;
    }

    private void fail(String why) {
        if (status != Status.RUNNING) {
            return;
        }
        error = why;
        finishOnServer(false);
        close();
        delete(NAME + ".part");
        status = Status.FAILED;
    }

    /** Nothing waits for the answer: the server ends an export of its own accord too. */
    private void finishOnServer(boolean success) {
        if (takeout == 0) {
            return;
        }
        ForkRequests.FinishTakeout req = new ForkRequests.FinishTakeout();
        req.success = success;
        ConnectionsManager.getInstance(account).sendRequest(inside(req), (response, failure) -> {
        });
        takeout = 0;
    }

    private void close() {
        if (zip != null) {
            try {
                zip.close();
            } catch (IOException e) {
                FileLog.e(e);
            }
            zip = null;
        }
    }
}
