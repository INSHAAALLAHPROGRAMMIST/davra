package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.fork.AccountBook;
import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.List;

/** Create, name and delete account groups and move accounts between them. Hidden ones never appear here. */
public class AccountGroupsActivity extends ForkFragment {

    private static final int ID_NEW_GROUP = 1;
    private static final int ID_GROUP = 1_000;
    private static final int ID_ACCOUNT = 100_000;

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkGroups);
    }

    private static List<AccountBook.Group> visibleGroups() {
        List<AccountBook.Group> groups = new ArrayList<>();
        for (AccountBook.Group group : ForkAccounts.book().groups()) {
            if (!group.hidden()) {
                groups.add(group);
            }
        }
        return groups;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        ArrayList<Integer> accounts = ForkAccounts.listed();
        items.add(UItem.asHeader(getString(R.string.ForkGroups)));
        for (AccountBook.Group group : visibleGroups()) {
            int count = 0;
            for (int account : accounts) {
                if (ForkAccounts.book().groupOf(ForkAccounts.userId(account)) == group.id) {
                    count++;
                }
            }
            items.add(UItem.asButton(ID_GROUP + group.id, group.name(), Integer.toString(count)));
        }
        items.add(UItem.asButton(ID_NEW_GROUP, getString(R.string.ForkGroupNew)).accent());
        items.add(UItem.asShadow(getString(R.string.ForkGroupsInfo)));

        items.add(UItem.asHeader(getString(R.string.SettingsAccounts)));
        for (int account : accounts) {
            String group = ForkAccounts.groupName(account);
            items.add(UItem.asButton(ID_ACCOUNT + account,
                    UserObject.getUserName(UserConfig.getInstance(account).getCurrentUser()),
                    group != null ? group : getString(R.string.ForkGroupNone)));
        }
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_NEW_GROUP) {
            askName("", name -> ForkAccounts.book().createGroup(name));
        } else if (item.id >= ID_ACCOUNT) {
            chooseGroup(item.id - ID_ACCOUNT);
        } else if (item.id >= ID_GROUP) {
            editGroup(item.id - ID_GROUP);
        }
    }

    private void chooseGroup(int account) {
        List<AccountBook.Group> groups = visibleGroups();
        CharSequence[] names = new CharSequence[groups.size() + 1];
        names[0] = getString(R.string.ForkGroupNone);
        for (int i = 0; i < groups.size(); i++) {
            names[i + 1] = groups.get(i).name();
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkGroupMove));
        builder.setItems(names, (dialog, which) -> {
            int groupId = which == 0 ? 0 : groups.get(which - 1).id;
            if (!ForkAccounts.book().assign(ForkAccounts.userId(account), groupId, ForkAccounts.signedInUserIds())) {
                Toast.makeText(getParentActivity(), getString(R.string.ForkKeepOneVisible), Toast.LENGTH_SHORT).show();
            }
            refresh();
        });
        showDialog(builder.create());
    }

    private void editGroup(int groupId) {
        AccountBook.Group group = ForkAccounts.book().group(groupId);
        if (group == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(group.name());
        builder.setItems(new CharSequence[]{getString(R.string.ForkGroupRename), getString(R.string.ForkGroupDelete)}, (dialog, which) -> {
            if (which == 0) {
                askName(group.name(), name -> ForkAccounts.book().renameGroup(groupId, name));
            } else {
                ForkAccounts.book().deleteGroup(groupId);
                refresh();
            }
        });
        showDialog(builder.create());
    }

    private interface NameConsumer {
        void accept(String name);
    }

    private void askName(String current, NameConsumer consumer) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setText(current);
        input.setSelection(input.length());
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider()));
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(getString(R.string.ForkGroupName));
        builder.setView(layout);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.OK), (dialog, which) -> {
            consumer.accept(input.getText().toString());
            refresh();
        });
        showDialog(builder.create());
    }
}
