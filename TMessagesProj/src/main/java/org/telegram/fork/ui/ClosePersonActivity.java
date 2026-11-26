package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.os.Bundle;
import android.view.View;

import org.telegram.fork.PinGate;
import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseWatch;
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

/** One close person: chat, profile, their own notification sound, the diary and removal. */
public class ClosePersonActivity extends ForkFragment {

    private static final int ID_CHAT = 1;
    private static final int ID_PROFILE = 2;
    private static final int ID_SOUND = 3;
    private static final int ID_DIARY = 4;
    private static final int ID_REMOVE = 5;

    private final long personId;

    public ClosePersonActivity(long personId) {
        this.personId = personId;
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
        items.add(UItem.asButton(ID_DIARY, getString(R.string.ForkDiary)).accent());
        items.add(UItem.asShadow(null));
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
            PinGate.enter(this, () -> presentFragment(new CloseDiaryActivity(personId)));
        } else if (item.id == ID_REMOVE) {
            CloseBook book = CloseWatch.book(currentAccount);
            // removing also erases the diary, so a written one is protected like the diary itself
            if (book.notes(personId).isEmpty() && book.plans(personId).isEmpty()) {
                confirmRemove();
            } else {
                PinGate.enter(this, this::confirmRemove);
            }
        }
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
            CloseWatch.book(currentAccount).remove(personId);
            getNotificationCenter().postNotificationName(org.telegram.messenger.NotificationCenter.newSuggestionsAvailable);
            finishFragment();
        });
        showDialog(builder.create());
    }
}
