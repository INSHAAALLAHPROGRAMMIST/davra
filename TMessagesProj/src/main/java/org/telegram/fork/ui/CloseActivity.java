package org.telegram.fork.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.fork.PinGate;
import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseText;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.ProfileActivity;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The close people of the current account and what is new with each of them. Nothing is listed until the PIN door
 * is open. Shown as a screen of its own or as a page of the bottom tabs.
 */
public class CloseActivity extends ForkFragment implements NotificationCenter.NotificationCenterDelegate,
        ForegroundDetector.Listener, MainTabsActivity.TabFragmentDelegate {

    private static final int ID_ADD = 1;
    private static final int ID_UNLOCK = 2;
    private static final int ID_NOTIFY = 3;
    private static final int ID_CHECK = 4;
    private static final int ID_MEMORIES = 5;
    private static final int ID_ALBUM = 6;
    private static final int ID_BACKUP = 7;
    /** Row ids are {@code (person index + 1) * 100 + what the row does}. */
    private static final int SEEN = 3;
    private static final int MORE = 4;
    private static final int CHAT = 20;
    private static final int DIARY = 30;
    private static final int DATE = 80;
    /** Row ids leave room for this many dates of one person. */
    private static final int MAX_DATE_ROWS = 20;

    private final boolean inTabs;
    private final List<Long> shown = new ArrayList<>();
    private final Map<String, CloseNewsCell> newsCells = new HashMap<>();

    public CloseActivity() {
        this(false);
    }

    public CloseActivity(boolean inTabs) {
        this.inTabs = inTabs;
    }

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.newSuggestionsAvailable);
        ForegroundDetector.getInstance().addListener(this);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        getNotificationCenter().removeObserver(this, NotificationCenter.newSuggestionsAvailable);
        ForegroundDetector.getInstance().removeListener(this);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.newSuggestionsAvailable) {
            refresh();
        }
    }

    @Override
    public void onBecameForeground() {
        refresh();
    }

    @Override
    public void onBecameBackground() {
        // after the PIN door has shut, so that the list does not stay on a screen that is not resumed again
        AndroidUtilities.runOnUIThread(this::refresh);
    }

    @Override
    public void onResume() {
        super.onResume();
        CloseWatch.refresh(currentAccount, true);
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && !backward && !inTabs && !PinGate.isOpen()) {
            unlock();
        }
    }

    private void unlock() {
        PinGate.enter(this, () -> {
            CloseWatch.refresh(currentAccount, true);
            refresh();
        });
    }

    @Override
    public View createView(Context context) {
        // the old cells belong to the old context and colours
        newsCells.clear();
        View view = super.createView(context);
        if (inTabs) {
            simpleActionBar.setBackButtonDrawable(null);
            ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
                onInsetsInternal(v, insets);
                return WindowInsetsCompat.CONSUMED;
            });
        }
        return view;
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        leaveRoomForTabs();
    }

    @Override
    public WindowInsetsCompat onInsetsInternal(@NonNull View view, @NonNull WindowInsetsCompat windowInsets) {
        WindowInsetsCompat result = super.onInsetsInternal(view, windowInsets);
        leaveRoomForTabs();
        return result;
    }

    private void leaveRoomForTabs() {
        if (inTabs && listView != null) {
            BaseFragmentSimpleGlass.setListViewParams(listView, mSystemInsets.top, mSystemInsets.bottom,
                    ActionBar.getCurrentActionBarHeight(), dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
        }
    }

    @Override
    public boolean drawEdgeNavigationBar() {
        return !inTabs && super.drawEdgeNavigationBar();
    }

    @Override
    public boolean canParentTabsSlide(android.view.MotionEvent ev, boolean forward) {
        return true;
    }

    @Override
    public void onParentTabAppear() {
        // the PIN door may have shut since the page was last on screen
        refresh();
        CloseWatch.refresh(currentAccount, true);
    }

    @Override
    public void onParentScrollToTop() {
        if (listView != null) {
            listView.smoothScrollToPosition(0);
        }
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkClose);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        shown.clear();
        if (!PinGate.isOpen()) {
            items.add(UItem.asShadow(getString(R.string.ForkCloseLocked)));
            items.add(UItem.asButton(ID_UNLOCK, getString(R.string.ForkCloseUnlock)).accent());
            items.add(UItem.asShadow(null));
            return;
        }
        CloseBook book = CloseWatch.book(currentAccount);
        shown.addAll(book.people());
        if (!shown.isEmpty()) {
            long at = CloseWatch.lastLook(currentAccount);
            items.add(UItem.asButton(ID_CHECK, getString(R.string.ForkCloseCheckNow), at == 0 ? ""
                    : LocaleController.formatString(R.string.ForkCloseCheckedAt,
                    LocaleController.getInstance().getFormatterDay().format(new Date(at)))).accent());
            items.add(UItem.asShadow(null));
        }
        // those who wait for something get a card each, the others one line below
        List<UItem> quiet = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            CloseWatch.State state = CloseWatch.state(currentAccount, shown.get(i));
            int base = (i + 1) * 100;
            if (state.needsAttention() || !state.coming.isEmpty() || book.gloomy(state.id)) {
                person(items, book, base, state);
            } else {
                CharSequence note = state.refused ? getString(R.string.ForkCloseNotAllowed)
                        : state.silentDays > 0 ? LocaleController.formatString(R.string.ForkCloseSilentShort, state.silentDays) : "";
                quiet.add(UItem.asButton(base + MORE, name(state), note));
            }
        }
        if (!quiet.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.ForkCloseQuiet)));
            items.addAll(quiet);
            items.add(UItem.asShadow(null));
        }
        if (shown.size() < CloseBook.MAX_PEOPLE) {
            items.add(UItem.asButton(ID_ADD, LocaleController.formatString(R.string.ForkCloseAdd,
                    shown.size(), CloseBook.MAX_PEOPLE)).accent());
        }
        items.add(UItem.asShadow(getString(R.string.ForkCloseInfo)));
        items.add(UItem.asButton(ID_MEMORIES, getString(R.string.ForkMemories)));
        items.add(UItem.asButton(ID_ALBUM, getString(R.string.ForkAlbum)));
        items.add(UItem.asShadow(null));
        if (!shown.isEmpty()) {
            items.add(UItem.asButton(ID_NOTIFY, getString(R.string.ForkCloseNotifySettings),
                    getString(book.notifies() ? R.string.ForkCloseOn : R.string.ForkCloseOff)));
        }
        // also with an empty list: that is when a copy is restored
        items.add(UItem.asButton(ID_BACKUP, getString(R.string.ForkCloseBackup)));
        items.add(UItem.asShadow(null));
    }

    private static String name(CloseWatch.State state) {
        return state.user != null ? UserObject.getUserName(state.user) : Long.toString(state.id);
    }

    private void person(ArrayList<UItem> items, CloseBook book, int base, CloseWatch.State state) {
        items.add(UItem.asHeader(name(state)));
        int chat = base + CHAT, diary = base + DIARY;
        if (state.unread > 0) {
            items.add(UItem.asButton(chat++, LocaleController.formatString(R.string.ForkCloseUnread, state.unread)));
        } else if (state.unanswered) {
            items.add(UItem.asButton(chat++, getString(R.string.ForkCloseUnanswered)));
        }
        for (CloseBook.Item news : state.news) {
            items.add(UItem.asCustom(newsCell(state, news), LayoutHelper.WRAP_CONTENT));
        }
        for (int i = 0; i < state.coming.size() && i < MAX_DATE_ROWS; i++) {
            items.add(UItem.asButton(base + DATE + i, CloseText.coming(state.coming.get(i))));
        }
        if (state.silentDays > 0) {
            items.add(UItem.asButton(chat++, LocaleController.formatString(R.string.ForkCloseSilent, state.silentDays)));
        }
        for (CloseBook.Plan plan : book.duePlans(state.id, CloseWatch.today())) {
            items.add(UItem.asButton(diary++, LocaleController.formatString(R.string.ForkDiaryPlanDue, plan.text)));
        }
        if (book.gloomy(state.id)) {
            items.add(UItem.asButton(chat++, getString(R.string.ForkDiaryGloomy)));
        }
        if (!state.news.isEmpty()) {
            items.add(UItem.asButton(base + SEEN, getString(R.string.ForkCloseSeen)).accent());
        }
        items.add(UItem.asButton(base + MORE, getString(R.string.ForkCloseMore)).accent());
        items.add(UItem.asShadow(null));
    }

    /** News only exist once the person has been read, so {@code state.shown} is there. */
    private CloseNewsCell newsCell(CloseWatch.State state, CloseBook.Item news) {
        String key = state.id + "." + news.news;
        CloseNewsCell cell = newsCells.get(key);
        if (cell == null) {
            newsCells.put(key, cell = new CloseNewsCell(getContext(), getResourceProvider()));
        }
        cell.bind(currentAccount, news, state.shown, state.user);
        long personId = state.id;
        CloseWatch.Shown what = state.shown;
        cell.setOnClickListener(v -> open(personId, news.news, what));
        return cell;
    }

    private void open(long personId, CloseBook.News news, CloseWatch.Shown what) {
        if (news == CloseBook.News.STORY && what.story != null && what.story.media != null) {
            getOrCreateStoryViewer().open(getContext(), what.story, null);
            return;
        }
        Bundle args = new Bundle();
        if (news == CloseBook.News.CHANNEL) {
            args.putLong("chat_id", what.current.channelId);
            presentFragment(new ChatActivity(args));
        } else {
            args.putLong("user_id", personId);
            presentFragment(new ProfileActivity(args));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_UNLOCK) {
            unlock();
            return;
        }
        if (!PinGate.isOpen()) {
            refresh();
            return;
        }
        if (item.id == ID_ADD) {
            presentFragment(new ClosePickActivity());
            return;
        }
        if (item.id == ID_CHECK) {
            int asked = CloseWatch.refresh(currentAccount, true);
            Toast.makeText(getParentActivity(),
                    getString(asked > 0 ? R.string.ForkCloseChecking : R.string.ForkCloseJustChecked),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (item.id == ID_NOTIFY) {
            presentFragment(new CloseNotifyActivity());
            return;
        }
        if (item.id == ID_MEMORIES) {
            presentFragment(new MemoriesActivity(getUserConfig().getClientUserId()));
            return;
        }
        if (item.id == ID_ALBUM) {
            presentFragment(new AlbumActivity());
            return;
        }
        if (item.id == ID_BACKUP) {
            presentFragment(new CloseBackupActivity());
            return;
        }
        int index = item.id / 100 - 1;
        if (index < 0 || index >= shown.size()) {
            return;
        }
        long personId = shown.get(index);
        int what = item.id % 100;
        if (what == SEEN) {
            CloseWatch.markSeen(currentAccount, personId);
            refresh();
        } else if (what == MORE) {
            presentFragment(new ClosePersonActivity(personId));
        } else if (what >= DATE) {
            List<CloseBook.Coming> coming = CloseWatch.state(currentAccount, personId).coming;
            if (what - DATE < coming.size()) {
                CloseGreeting.show(this, personId, coming.get(what - DATE));
            }
        } else if (what >= DIARY) {
            presentFragment(new CloseDiaryActivity(personId));
        } else {
            Bundle args = new Bundle();
            args.putLong("user_id", personId);
            if (what >= CHAT) {
                presentFragment(new ChatActivity(args));
            } else {
                presentFragment(new ProfileActivity(args));
            }
        }
    }
}
