package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.os.Bundle;
import android.view.View;

import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseJobService;
import org.telegram.fork.close.CloseNotifier;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.ProfileNotificationsActivity;

import java.util.ArrayList;

/** One close person: chat, profile, their own notification sound, dates, the diary, their channel and removal. */
public class ClosePersonActivity extends ForkFragment {

    private static final int ID_CHAT = 1;
    private static final int ID_PROFILE = 2;
    private static final int ID_SOUND = 3;
    private static final int ID_DIARY = 4;
    private static final int ID_REMOVE = 5;
    private static final int ID_DATES = 6;
    private static final int ID_MEMORIES = 7;
    private static final int ID_CHANNEL = 8;

    /** The newest post of the person's channel in words, null until it is read. */
    private String post;
    /** The channel whose newest post was asked for. */
    private long asked;

    private static final int POST_LENGTH = 200;

    private final long personId;

    public ClosePersonActivity(long personId) {
        this.personId = personId;
    }

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        TLRPC.User user = getMessagesController().getUser(personId);
        return user != null ? UserObject.getUserName(user) : Long.toString(personId);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(ID_CHAT, getString(R.string.ForkCloseChat)));
        items.add(UItem.asButton(ID_PROFILE, getString(R.string.ForkCloseProfile)));
        items.add(UItem.asButton(ID_SOUND, getString(R.string.ForkCloseSound)));
        items.add(UItem.asShadow(null));
        items.add(UItem.asButton(ID_DATES, getString(R.string.ForkCloseDates)).accent());
        items.add(UItem.asButton(ID_DIARY, getString(R.string.ForkDiary)).accent());
        items.add(UItem.asButton(ID_MEMORIES, getString(R.string.ForkMemories)));
        items.add(UItem.asShadow(null));
        TLRPC.Chat channel = channel();
        if (channel != null) {
            items.add(UItem.asHeader(getString(R.string.ForkCloseKindChannel)));
            items.add(UItem.asButton(ID_CHANNEL, channel.title, getString(R.string.ForkCloseChannelOpen)));
            items.add(UItem.asShadow(post));
            readPost(channel);
        }
        items.add(UItem.asButton(ID_REMOVE, getString(R.string.ForkCloseRemove)).red());
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        Bundle args = new Bundle();
        args.putLong("user_id", personId);
        if (item.id == ID_CHAT) {
            presentFragment(new ChatActivity(args));
        } else if (item.id == ID_PROFILE) {
            presentFragment(new ProfileActivity(args));
        } else if (item.id == ID_SOUND) {
            Bundle notifications = new Bundle();
            notifications.putLong("dialog_id", personId);
            presentFragment(new ProfileNotificationsActivity(notifications));
        } else if (item.id == ID_DIARY) {
            presentFragment(new CloseDiaryActivity(personId));
        } else if (item.id == ID_DATES) {
            presentFragment(new CloseDatesActivity(personId));
        } else if (item.id == ID_MEMORIES) {
            presentFragment(new MemoriesActivity(personId));
        } else if (item.id == ID_CHANNEL) {
            TLRPC.Chat channel = channel();
            if (channel != null) {
                Bundle chat = new Bundle();
                chat.putLong("chat_id", channel.id);
                presentFragment(new ChatActivity(chat));
            }
        } else if (item.id == ID_REMOVE) {
            confirmRemove();
        }
    }

    /** The channel on the person's profile, once the person has been read. */
    private TLRPC.Chat channel() {
        CloseBook.Current shows = CloseWatch.current(currentAccount, personId);
        return shows != null && shows.channelId != 0 ? getMessagesController().getChat(shows.channelId) : null;
    }

    /**
     * Only a public channel can stand on a profile, so its newest post is readable without joining. Just a taste of it
     * is shown; reading goes on in the channel itself.
     */
    private void readPost(TLRPC.Chat channel) {
        if (asked == channel.id) {
            return;
        }
        asked = channel.id;
        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = getMessagesController().getInputPeer(-channel.id);
        req.limit = 1;
        int token = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.messages_Messages)) {
                return;
            }
            for (TLRPC.Message message : ((TLRPC.messages_Messages) response).messages) {
                String text = ForkPreview.text(currentAccount, message);
                if (!text.isEmpty()) {
                    post = LocaleController.formatDateTime(message.date, true) + "\n"
                            + ForkPreview.cut(text, POST_LENGTH);
                    refresh();
                }
            }
        }));
        getConnectionsManager().bindRequestToGuid(token, classGuid);
    }

    private void confirmRemove() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkCloseRemove));
        builder.setMessage(getString(R.string.ForkCloseRemoveInfo));
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            CloseNotifier.cancel(currentAccount, personId);
            CloseWatch.book(currentAccount).remove(personId);
            CloseJobService.schedule();
            getNotificationCenter().postNotificationName(org.telegram.messenger.NotificationCenter.newSuggestionsAvailable);
            finishFragment();
        });
        showDialog(builder.create());
    }
}
