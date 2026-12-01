package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import org.telegram.fork.ForkStore;
import org.telegram.fork.PinGate;
import org.telegram.fork.tools.AlbumPaging;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The photos of a few chosen groups as one album, month by month. Nothing is copied or kept: the pictures are shown
 * the way the chats show them, and a tap opens the chat at the photo.
 */
public class AlbumActivity extends ForkFragment {

    static final int MAX_GROUPS = 5;
    private static final int ID_CHOOSE = 1;
    private static final int ID_MORE = 2;
    private static final int PAGE = 60;
    private static final int IN_ROW = 3;

    private static final class Photo {
        long dialogId;
        MessageObject message;
    }

    /** Three square pictures side by side. */
    private final class Row extends LinearLayout {

        private final BackupImageView[] images = new BackupImageView[IN_ROW];
        private String bound = "";

        Row(Context context) {
            super(context);
            for (int i = 0; i < IN_ROW; i++) {
                images[i] = new BackupImageView(context);
                addView(images[i], LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 1, 1, 1, 1));
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int side = MeasureSpec.getSize(widthMeasureSpec) / IN_ROW;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
        }

        void bind(List<Photo> photos) {
            StringBuilder what = new StringBuilder();
            for (Photo photo : photos) {
                what.append(photo.dialogId).append(':').append(photo.message.getId()).append(' ');
            }
            if (bound.equals(what.toString())) {
                return;
            }
            bound = what.toString();
            for (int i = 0; i < IN_ROW; i++) {
                Photo photo = i < photos.size() ? photos.get(i) : null;
                images[i].setVisibility(photo != null ? VISIBLE : INVISIBLE);
                if (photo == null) {
                    images[i].setOnClickListener(null);
                    continue;
                }
                TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.message.photoThumbs, 320);
                images[i].setImage(ImageLocation.getForObject(size, photo.message.photoThumbsObject), "120_120",
                        (android.graphics.drawable.Drawable) null, photo.message);
                images[i].setOnClickListener(v ->
                        ForkPreview.open(AlbumActivity.this, photo.dialogId, photo.message.getId()));
            }
        }
    }

    private final List<Long> chats = new ArrayList<>();
    private final List<Photo> photos = new ArrayList<>();
    private final Map<String, Row> rows = new HashMap<>();
    private AlbumPaging paging;
    private int waiting;
    private boolean failed;
    /** Rises when the chosen groups change, so that late answers for the earlier choice are dropped. */
    private int round;

    static String key(long userId) {
        return "album." + userId;
    }

    static List<Long> chosen(long userId) {
        List<Long> chosen = new ArrayList<>();
        String stored = ForkStore.get().get(key(userId));
        if (stored != null) {
            for (String id : stored.split(",")) {
                try {
                    chosen.add(Long.parseLong(id));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return chosen;
    }

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkAlbum);
    }

    @Override
    public View createView(Context context) {
        // the old rows belong to the old context
        rows.clear();
        return super.createView(context);
    }

    @Override
    public void onResume() {
        List<Long> now = chosen(getUserConfig().getClientUserId());
        if (PinGate.isOpen() && (paging == null || !now.equals(chats))) {
            round++;
            chats.clear();
            chats.addAll(now);
            photos.clear();
            rows.clear();
            paging = new AlbumPaging(chats);
            waiting = 0;
            failed = false;
            load();
        }
        super.onResume();
    }

    private void load() {
        failed = false;
        for (long dialogId : paging.next()) {
            int asked = round;
            TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
            req.peer = getMessagesController().getInputPeer(dialogId);
            req.q = "";
            req.filter = new TLRPC.TL_inputMessagesFilterPhotos();
            req.offset_id = paging.offsetId(dialogId);
            req.limit = PAGE;
            waiting++;
            int token = getConnectionsManager().sendRequest(req, (response, error) ->
                    AndroidUtilities.runOnUIThread(() -> {
                        if (isFinished || asked != round) {
                            return;
                        }
                        waiting--;
                        if (response instanceof TLRPC.messages_Messages) {
                            arrived(dialogId, (TLRPC.messages_Messages) response);
                        } else {
                            failed = true;
                        }
                        refresh();
                    }));
            getConnectionsManager().bindRequestToGuid(token, classGuid);
        }
    }

    private void arrived(long dialogId, TLRPC.messages_Messages found) {
        getMessagesController().putUsers(found.users, false);
        getMessagesController().putChats(found.chats, false);
        TLRPC.Message oldest = null;
        for (TLRPC.Message message : found.messages) {
            if (oldest == null || message.id < oldest.id) {
                oldest = message;
            }
            // hidden and self destructing photos stay in their chat
            if (!(message.media instanceof TLRPC.TL_messageMediaPhoto) || message.media.spoiler
                    || message.media.ttl_seconds != 0 || message.ttl != 0) {
                continue;
            }
            Photo photo = new Photo();
            photo.dialogId = dialogId;
            photo.message = new MessageObject(currentAccount, message, false, false);
            if (photo.message.photoThumbs != null && !photo.message.photoThumbs.isEmpty()) {
                photos.add(photo);
            }
        }
        boolean last = oldest == null || found instanceof TLRPC.TL_messages_messages;
        paging.page(dialogId, oldest != null ? oldest.date : 0, oldest != null ? oldest.id : 0, last);
        Collections.sort(photos, (a, b) -> Integer.compare(b.message.messageOwner.date, a.message.messageOwner.date));
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(ID_CHOOSE, LocaleController.formatString(R.string.ForkAlbumChoose,
                chats.size(), MAX_GROUPS)).accent());
        if (chats.isEmpty() || paging == null) {
            items.add(UItem.asShadow(getString(R.string.ForkAlbumInfo)));
            return;
        }
        items.add(UItem.asShadow(null));
        int frontier = paging.frontier();
        List<Photo> row = new ArrayList<>();
        Calendar calendar = Calendar.getInstance();
        int month = 0;
        int shown = 0;
        for (Photo photo : photos) {
            int date = photo.message.messageOwner.date;
            // a group still loading may hold newer ones
            if (date < frontier) {
                break;
            }
            calendar.setTimeInMillis(date * 1000L);
            int its = calendar.get(Calendar.YEAR) * 100 + calendar.get(Calendar.MONTH) + 1;
            if (its != month) {
                add(items, row);
                month = its;
                items.add(UItem.asHeader(String.format(java.util.Locale.US, "%02d.%d", its % 100, its / 100)));
            }
            row.add(photo);
            shown++;
            if (row.size() == IN_ROW) {
                add(items, row);
            }
        }
        add(items, row);
        if (waiting > 0) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsLoading)));
            return;
        }
        if (failed) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsFailed)));
        }
        if (!paging.next().isEmpty()) {
            items.add(UItem.asButton(ID_MORE, getString(R.string.ForkAlbumMore)).accent());
        } else if (shown == 0) {
            items.add(UItem.asShadow(getString(R.string.ForkAlbumNone)));
        }
        items.add(UItem.asShadow(null));
    }

    /** Puts the gathered pictures into one row and starts the next. */
    private void add(ArrayList<UItem> items, List<Photo> row) {
        if (row.isEmpty() || getContext() == null) {
            return;
        }
        String key = row.get(0).dialogId + ":" + row.get(0).message.getId();
        Row view = rows.get(key);
        if (view == null) {
            rows.put(key, view = new Row(getContext()));
        }
        view.bind(new ArrayList<>(row));
        items.add(UItem.asCustom(view, LayoutHelper.WRAP_CONTENT));
        row.clear();
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_CHOOSE) {
            presentFragment(new AlbumPickActivity());
        } else if (item.id == ID_MORE && waiting == 0) {
            load();
            refresh();
        }
    }
}
