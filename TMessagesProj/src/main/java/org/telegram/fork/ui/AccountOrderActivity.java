package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.LoginActivity;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;

/** Order, add and sign out accounts. Hidden ones never appear here. */
public class AccountOrderActivity extends ForkFragment {

    private static final int ID_ADD = 1;
    private static final int ID_ACCOUNT = 100;

    private int orderSection = -1;
    private final Runnable renumber = this::renumber;

    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        listView.listenReorder(this::reordered);
        listView.allowReorder(true);
        return view;
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(renumber);
        super.onFragmentDestroy();
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkAccountsEdit);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        ArrayList<Integer> accounts = ForkAccounts.listed();
        orderSection = adapter.reorderSectionStart();
        for (int i = 0; i < accounts.size(); i++) {
            int account = accounts.get(i);
            items.add(SettingsActivity.AccountCell.Factory.numbered(ID_ACCOUNT + account, account, i + 1));
        }
        adapter.reorderSectionEnd();
        items.add(UItem.asShadow(getString(R.string.ForkAccountsOrderHint)));
        if (freeSlot() >= 0) {
            items.add(UItem.asButton(ID_ADD, getString(R.string.AddAccount)).accent());
            items.add(UItem.asShadow(null));
        }
    }

    private static int freeSlot() {
        for (int a = UserConfig.MAX_ACCOUNT_COUNT - 1; a >= 0; a--) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                return a;
            }
        }
        return -1;
    }

    private void reordered(int section, ArrayList<UItem> items) {
        if (section != orderSection) {
            return;
        }
        ArrayList<Integer> accounts = new ArrayList<>();
        for (UItem item : items) {
            if (item.id >= ID_ACCOUNT) {
                accounts.add(item.id - ID_ACCOUNT);
            }
        }
        ForkAccounts.arrange(accounts);
        AndroidUtilities.cancelRunOnUIThread(renumber);
        AndroidUtilities.runOnUIThread(renumber, 700);
    }

    /** Writes the new numbers once the finger has let go. */
    private void renumber() {
        if (listView == null) {
            return;
        }
        if (listView.isReordering()) {
            AndroidUtilities.runOnUIThread(renumber, 700);
        } else {
            refresh();
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ADD) {
            int slot = freeSlot();
            if (slot >= 0) {
                presentFragment(new LoginActivity(slot));
            }
        } else if (item.id >= ID_ACCOUNT) {
            confirmSignOut(item.id - ID_ACCOUNT);
        }
    }

    private void confirmSignOut(int account) {
        if (getParentActivity() == null || !UserConfig.getInstance(account).isClientActivated()) {
            return;
        }
        long userId = ForkAccounts.userId(account);
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkAccountRemove));
        builder.setMessage(LocaleController.formatString(R.string.ForkAccountRemoveInfo,
                UserObject.getUserName(UserConfig.getInstance(account).getCurrentUser())));
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.LogOut), (dialog, which) -> {
            // the slot may have changed hands while the question was open
            if (ForkAccounts.userId(account) == userId) {
                MessagesController.getInstance(account).performLogout(1);
                AndroidUtilities.runOnUIThread(renumber, 500);
            }
        });
        showDialog(builder.create());
    }
}
