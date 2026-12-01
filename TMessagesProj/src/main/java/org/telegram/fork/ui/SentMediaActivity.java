package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.fork.tools.ForkRequests;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** What the owner sent lately, searched over all chats at once. The server answers with one page only. */
public class SentMediaActivity extends ForkFragment {

    private static final int ID_SEARCH = 1;
    private static final int ID_KIND = 10;
    private static final int ID_RESULT = 100;
    private static final int LIMIT = 100;
    private static final int ROW_LENGTH = 60;

    private static final int[] KINDS = {R.string.ForkSentPhotos, R.string.ForkSentFiles, R.string.ForkSentMusic,
            R.string.ForkSentVoice};

    private final List<TLRPC.Message> found = new ArrayList<>();
    private String query = "";
    private int kind;
    private boolean loading;
    private boolean failed;
    /** Rises with every search, so that a late answer to an earlier one is dropped. */
    private int round;

    @Override
    public boolean onFragmentCreate() {
        search();
        return super.onFragmentCreate();
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkSent);
    }

    private TLRPC.MessagesFilter filter() {
        switch (kind) {
            case 1:
                return new TLRPC.TL_inputMessagesFilterDocument();
            case 2:
                return new TLRPC.TL_inputMessagesFilterMusic();
            case 3:
                return new TLRPC.TL_inputMessagesFilterRoundVoice();
            default:
                return new TLRPC.TL_inputMessagesFilterPhotoVideo();
        }
    }

    private void search() {
        int asked = ++round;
        loading = true;
        failed = false;
        found.clear();
        ForkRequests.SearchSentMedia req = new ForkRequests.SearchSentMedia();
        req.q = query;
        req.filter = filter();
        req.limit = LIMIT;
        int token = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (isFinished || asked != round) {
                return;
            }
            loading = false;
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages messages = (TLRPC.messages_Messages) response;
                getMessagesController().putUsers(messages.users, false);
                getMessagesController().putChats(messages.chats, false);
                found.addAll(messages.messages);
            } else {
                failed = true;
            }
            refresh();
        }));
        getConnectionsManager().bindRequestToGuid(token, classGuid);
    }

    private String chatName(long dialogId) {
        if (dialogId == getUserConfig().getClientUserId()) {
            return getString(R.string.SavedMessages);
        }
        if (DialogObject.isUserDialog(dialogId)) {
            TLRPC.User user = getMessagesController().getUser(dialogId);
            return user != null ? UserObject.getUserName(user) : "";
        }
        TLRPC.Chat chat = getMessagesController().getChat(-dialogId);
        return chat != null ? chat.title : "";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(ID_SEARCH, getString(R.string.ForkSentQuery),
                ForkPreview.cut(query, 30)).accent());
        items.add(UItem.asShadow(null));
        for (int i = 0; i < KINDS.length; i++) {
            items.add(UItem.asRadio(ID_KIND + i, getString(KINDS[i])).setChecked(kind == i));
        }
        items.add(UItem.asShadow(getString(R.string.ForkSentInfo)));
        for (int i = 0; i < found.size(); i++) {
            TLRPC.Message message = found.get(i);
            String when = LocaleController.getInstance().getFormatterYear().format(new Date(message.date * 1000L));
            items.add(UItem.asButton(ID_RESULT + i,
                    ForkPreview.cut(ForkPreview.text(currentAccount, message), ROW_LENGTH)));
            items.add(UItem.asShadow(chatName(DialogObject.getPeerDialogId(message.peer_id)) + " · " + when));
        }
        if (loading) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsLoading)));
        } else if (failed) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsFailed)));
        } else if (found.isEmpty()) {
            items.add(UItem.asShadow(getString(R.string.ForkSentNone)));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_SEARCH) {
            ForkInput.ask(this, getString(R.string.ForkSentQuery), null, ForkInput.TEXT, 100,
                    getString(R.string.OK), text -> {
                        query = text.trim();
                        search();
                        refresh();
                    });
        } else if (item.id >= ID_KIND && item.id < ID_KIND + KINDS.length) {
            kind = item.id - ID_KIND;
            search();
            refresh();
        } else if (item.id >= ID_RESULT && item.id - ID_RESULT < found.size()) {
            TLRPC.Message message = found.get(item.id - ID_RESULT);
            ForkPreview.open(this, DialogObject.getPeerDialogId(message.peer_id), message.id);
        }
    }
}
