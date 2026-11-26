package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.os.Bundle;
import android.view.View;

import org.telegram.fork.PinGate;
import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.List;

/** The close people of the current account and what is new with each of them. */
public class CloseActivity extends ForkFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int ID_ADD = 1;
    /** Row ids are {@code (person index + 1) * 100 + what the row does}. */
    private static final int SEEN = 3;
    private static final int MORE = 4;
    private static final int PROFILE = 10;
    private static final int CHAT = 20;
    private static final int DIARY = 30;

    private final List<Long> shown = new ArrayList<>();

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.newSuggestionsAvailable);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        getNotificationCenter().removeObserver(this, NotificationCenter.newSuggestionsAvailable);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.newSuggestionsAvailable) {
            refresh();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        CloseWatch.refresh(currentAccount, true);
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkClose);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        CloseBook book = CloseWatch.book(currentAccount);
        shown.clear();
        shown.addAll(book.people());
        // those who wait for something get a card each, the others one line below
        List<UItem> quiet = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            CloseWatch.State state = CloseWatch.state(currentAccount, shown.get(i));
            int base = (i + 1) * 100;
            if (state.needsAttention() || state.birthdayIn > 0 || PinGate.isOpen() && book.gloomy(state.id)) {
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
    }

    private static String name(CloseWatch.State state) {
        return state.user != null ? UserObject.getUserName(state.user) : Long.toString(state.id);
    }

    private void person(ArrayList<UItem> items, CloseBook book, int base, CloseWatch.State state) {
        items.add(UItem.asHeader(name(state)));
        int profile = base + PROFILE, chat = base + CHAT, diary = base + DIARY;
        if (state.unread > 0) {
            items.add(UItem.asButton(chat++, LocaleController.formatString(R.string.ForkCloseUnread, state.unread)));
        } else if (state.unanswered) {
            items.add(UItem.asButton(chat++, getString(R.string.ForkCloseUnanswered)));
        }
        for (CloseBook.News news : state.news) {
            items.add(UItem.asButton(profile++, getString(text(news))));
        }
        if (state.birthdayIn == 0) {
            items.add(UItem.asButton(chat++, getString(R.string.ForkCloseBirthdayToday)));
        } else if (state.birthdayIn > 0) {
            items.add(UItem.asButton(profile++, LocaleController.formatString(R.string.ForkCloseBirthday, state.birthdayIn)));
        }
        if (state.silentDays > 0) {
            items.add(UItem.asButton(chat++, LocaleController.formatString(R.string.ForkCloseSilent, state.silentDays)));
        }
        // what the owner wrote down is only shown while the PIN door is open
        if (PinGate.isOpen()) {
            for (CloseBook.Plan plan : book.duePlans(state.id, CloseWatch.today())) {
                items.add(UItem.asButton(diary++, LocaleController.formatString(R.string.ForkDiaryPlanDue, plan.text)));
            }
            if (book.gloomy(state.id)) {
                items.add(UItem.asButton(chat++, getString(R.string.ForkDiaryGloomy)));
            }
        } else if (state.planDue) {
            items.add(UItem.asButton(diary, getString(R.string.ForkDiaryHidden)));
        }
        if (!state.news.isEmpty()) {
            items.add(UItem.asButton(base + SEEN, getString(R.string.ForkCloseSeen)).accent());
        }
        items.add(UItem.asButton(base + MORE, getString(R.string.ForkCloseMore)).accent());
        items.add(UItem.asShadow(null));
    }

    private static int text(CloseBook.News news) {
        switch (news) {
            case PHOTO:
                return R.string.ForkCloseNewPhoto;
            case STORY:
                return R.string.ForkCloseNewStory;
            case ABOUT:
                return R.string.ForkCloseNewAbout;
            case USERNAME:
                return R.string.ForkCloseNewUsername;
            case CHANNEL:
                return R.string.ForkCloseNewChannel;
            default:
                return R.string.ForkCloseNewMusic;
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ADD) {
            presentFragment(new ClosePickActivity());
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
        } else if (what >= DIARY) {
            PinGate.enter(this, () -> presentFragment(new CloseDiaryActivity(personId)));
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
