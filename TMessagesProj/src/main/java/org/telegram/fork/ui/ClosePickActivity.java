package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.fork.close.CloseJobService;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.List;

/** Choosing a close person: recent conversations first, then the other mutual contacts. */
public class ClosePickActivity extends ForkFragment {

    private final List<TLRPC.User> shown = new ArrayList<>();
    private ArrayList<TLRPC.User> found;

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    public boolean onFragmentCreate() {
        CloseWatch.candidates(currentAccount, users -> {
            found = users;
            refresh();
        });
        return super.onFragmentCreate();
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkClosePick);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        shown.clear();
        if (found == null) {
            return;
        }
        List<Long> chosen = CloseWatch.book(currentAccount).people();
        for (TLRPC.User user : found) {
            if (!chosen.contains(user.id)) {
                shown.add(user);
            }
        }
        for (int i = 0; i < shown.size(); i++) {
            items.add(UItem.asButton(i + 1, UserObject.getUserName(shown.get(i))));
        }
        items.add(UItem.asShadow(shown.isEmpty() ? getString(R.string.ForkClosePickEmpty) : null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        int index = item.id - 1;
        if (index < 0 || index >= shown.size()) {
            return;
        }
        if (CloseWatch.book(currentAccount).add(shown.get(index).id)) {
            CloseWatch.refresh(currentAccount, true);
            CloseJobService.schedule();
        }
        finishFragment();
    }
}
