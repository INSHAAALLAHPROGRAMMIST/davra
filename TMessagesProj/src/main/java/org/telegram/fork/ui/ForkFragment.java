package org.telegram.fork.ui;

import android.content.Context;
import android.view.View;

import org.telegram.fork.PinGate;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalFragment;

/** A fork settings screen. Protected ones close themselves once the PIN door is shut. */
public abstract class ForkFragment extends UniversalFragment {

    protected boolean requiresPin() {
        return false;
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        fragmentView = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return fragmentView;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (requiresPin() && !PinGate.isOpen()) {
            finishFragment();
            return;
        }
        refresh();
    }

    protected void refresh() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
