package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.fork.ForkStore;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.List;

/** Which groups the album shows. Channels are not offered: the album is for the groups the owner takes part in. */
public class AlbumPickActivity extends ForkFragment {

    private final List<Long> offered = new ArrayList<>();

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkAlbumPick);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        List<Long> chosen = AlbumActivity.chosen(getUserConfig().getClientUserId());
        offered.clear();
        // a chosen one stays offered, so that it can be taken away even when its chat is gone
        offered.addAll(chosen);
        for (TLRPC.Dialog dialog : new ArrayList<>(getMessagesController().getAllDialogs())) {
            if (!DialogObject.isChatDialog(dialog.id) || offered.contains(dialog.id)) {
                continue;
            }
            TLRPC.Chat chat = getMessagesController().getChat(-dialog.id);
            if (chat != null && !ChatObject.isChannelAndNotMegaGroup(chat) && !ChatObject.isNotInChat(chat)) {
                offered.add(dialog.id);
            }
        }
        for (int i = 0; i < offered.size(); i++) {
            long dialogId = offered.get(i);
            TLRPC.Chat chat = getMessagesController().getChat(-dialogId);
            items.add(UItem.asCheck(i + 1, chat != null ? chat.title : Long.toString(dialogId))
                    .setChecked(chosen.contains(dialogId)));
        }
        items.add(UItem.asShadow(getString(R.string.ForkAlbumInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        int index = item.id - 1;
        if (index < 0 || index >= offered.size()) {
            return;
        }
        long userId = getUserConfig().getClientUserId();
        List<Long> chosen = AlbumActivity.chosen(userId);
        long dialogId = offered.get(index);
        if (!chosen.remove(dialogId)) {
            if (chosen.size() >= AlbumActivity.MAX_GROUPS) {
                return;
            }
            chosen.add(dialogId);
        }
        StringBuilder stored = new StringBuilder();
        for (long id : chosen) {
            if (stored.length() > 0) {
                stored.append(',');
            }
            stored.append(id);
        }
        ForkStore.get().put(AlbumActivity.key(userId), stored.length() == 0 ? null : stored.toString());
        refresh();
    }
}
