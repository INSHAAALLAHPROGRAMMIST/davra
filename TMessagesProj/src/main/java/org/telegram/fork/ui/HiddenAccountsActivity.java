package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;
import android.widget.Toast;

import org.telegram.fork.AccountBook;
import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.List;

/** The only place where hidden accounts and groups can be seen. Reached through the PIN protected debug menu. */
public class HiddenAccountsActivity extends ForkFragment {

    private static final int ID_GROUP = 1_000;
    private static final int ID_ACCOUNT = 100_000;

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkHidden);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        AccountBook book = ForkAccounts.book();
        List<AccountBook.Group> groups = book.groups();
        if (!groups.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.ForkHideGroups)));
            for (AccountBook.Group group : groups) {
                items.add(UItem.asCheck(ID_GROUP + group.id, group.name()).setChecked(group.hidden()));
            }
            items.add(UItem.asShadow(null));
        }
        items.add(UItem.asHeader(getString(R.string.ForkHideAccounts)));
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            long userId = ForkAccounts.userId(a);
            String name = UserObject.getUserName(UserConfig.getInstance(a).getCurrentUser());
            String group = ForkAccounts.groupName(a);
            if (group != null) {
                name = name + " · " + group;
            }
            items.add(UItem.asCheck(ID_ACCOUNT + a, name).setChecked(book.isHidden(userId)));
        }
        items.add(UItem.asShadow(getString(R.string.ForkHiddenInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        AccountBook book = ForkAccounts.book();
        boolean changed;
        if (item.id >= ID_ACCOUNT) {
            int account = item.id - ID_ACCOUNT;
            long userId = ForkAccounts.userId(account);
            AccountBook.Group group = book.group(book.groupOf(userId));
            if (group != null && group.hidden()) {
                toast(R.string.ForkHiddenByGroup);
                return;
            }
            changed = book.setAccountHidden(userId, !book.isFlaggedHidden(userId), ForkAccounts.signedInUserIds());
        } else if (item.id >= ID_GROUP) {
            AccountBook.Group group = book.group(item.id - ID_GROUP);
            if (group == null) {
                return;
            }
            changed = book.setGroupHidden(group.id, !group.hidden(), ForkAccounts.signedInUserIds());
        } else {
            return;
        }
        if (!changed) {
            toast(R.string.ForkKeepOneVisible);
            return;
        }
        refresh();
        ForkAccounts.onVisibilityChanged();
    }

    private void toast(int text) {
        if (getParentActivity() != null) {
            Toast.makeText(getParentActivity(), getString(text), Toast.LENGTH_SHORT).show();
        }
    }
}
