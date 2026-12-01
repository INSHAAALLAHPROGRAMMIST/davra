package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseJobService;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/** Notifications about the close people: whether they come, how much they say and which kinds of news they are about. */
public class CloseNotifyActivity extends ForkFragment {

    private static final int ID_ON = 1;
    private static final int ID_STYLE = 10;
    private static final int ID_KIND = 20;
    private static final int ID_PERIOD = 40;
    private static final int ID_REMIND = 50;
    private static final int ID_DIGEST = 60;

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkCloseNotifySettings);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        CloseBook book = CloseWatch.book(currentAccount);
        items.add(UItem.asCheck(ID_ON, getString(R.string.ForkCloseNotify)).setChecked(book.notifies()));
        items.add(UItem.asShadow(getString(R.string.ForkCloseNotifyInfo)));
        if (book.notifies()) {
            news(items, book);
        }
        items.add(UItem.asHeader(getString(R.string.ForkCloseRemind)));
        for (int i = 0; i < CloseBook.REMIND_DAYS.length; i++) {
            int days = CloseBook.REMIND_DAYS[i];
            CharSequence text = days == 0 ? getString(R.string.ForkCloseRemindSameDay)
                    : LocaleController.formatString(R.string.ForkCloseRemindDays, days);
            items.add(UItem.asCheck(ID_REMIND + i, text).setChecked(book.remindsOn(days)));
        }
        items.add(UItem.asShadow(getString(R.string.ForkCloseRemindInfo)));
        items.add(UItem.asCheck(ID_DIGEST, getString(R.string.ForkCloseWeek)).setChecked(book.digests()));
        items.add(UItem.asShadow(getString(R.string.ForkCloseWeekInfo)));
        if (!book.notifies() && !book.remindsDates() && !book.digests()) {
            return;
        }
        items.add(UItem.asHeader(getString(R.string.ForkCloseStyle)));
        for (CloseBook.Style style : CloseBook.Style.values()) {
            items.add(UItem.asRadio(ID_STYLE + style.ordinal(), getString(text(style))).setChecked(book.style() == style));
        }
        items.add(UItem.asShadow(getString(R.string.ForkCloseStyleInfo)));
    }

    private void news(ArrayList<UItem> items, CloseBook book) {
        items.add(UItem.asHeader(getString(R.string.ForkClosePeriod)));
        for (int i = 0; i < CloseBook.PERIODS.length; i++) {
            int minutes = CloseBook.PERIODS[i];
            CharSequence text = minutes < 60 ? LocaleController.formatString(R.string.ForkCloseMinutes, minutes)
                    : LocaleController.formatString(R.string.ForkCloseHours, minutes / 60);
            items.add(UItem.asRadio(ID_PERIOD + i, text).setChecked(book.period() == minutes));
        }
        items.add(UItem.asShadow(getString(R.string.ForkClosePeriodInfo)));
        items.add(UItem.asHeader(getString(R.string.ForkCloseKinds)));
        for (CloseBook.News news : CloseBook.News.values()) {
            items.add(UItem.asCheck(ID_KIND + news.ordinal(), getString(text(news))).setChecked(book.announces(news)));
        }
        items.add(UItem.asShadow(getString(R.string.ForkCloseKindsInfo)));
    }

    private static int text(CloseBook.Style style) {
        switch (style) {
            case FULL:
                return R.string.ForkCloseStyleFull;
            case WHO:
                return R.string.ForkCloseStyleWho;
            default:
                return R.string.ForkCloseStyleQuiet;
        }
    }

    private static int text(CloseBook.News news) {
        switch (news) {
            case PHOTO:
                return R.string.ForkCloseKindPhoto;
            case STORY:
                return R.string.ForkCloseKindStory;
            case NAME:
                return R.string.ForkCloseKindName;
            case ABOUT:
                return R.string.ForkCloseKindAbout;
            case USERNAME:
                return R.string.ForkCloseKindUsername;
            case CHANNEL:
                return R.string.ForkCloseKindChannel;
            default:
                return R.string.ForkCloseKindMusic;
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        CloseBook book = CloseWatch.book(currentAccount);
        CloseBook.Style[] styles = CloseBook.Style.values();
        CloseBook.News[] kinds = CloseBook.News.values();
        if (item.id == ID_ON) {
            book.setNotifies(!book.notifies());
            CloseJobService.schedule();
        } else if (item.id >= ID_PERIOD && item.id < ID_PERIOD + CloseBook.PERIODS.length) {
            book.setPeriod(CloseBook.PERIODS[item.id - ID_PERIOD]);
            CloseJobService.schedule();
        } else if (item.id >= ID_STYLE && item.id < ID_STYLE + styles.length) {
            book.setStyle(styles[item.id - ID_STYLE]);
        } else if (item.id >= ID_KIND && item.id < ID_KIND + kinds.length) {
            CloseBook.News news = kinds[item.id - ID_KIND];
            book.setAnnounces(news, !book.announces(news));
        } else if (item.id >= ID_REMIND && item.id < ID_REMIND + CloseBook.REMIND_DAYS.length) {
            int days = CloseBook.REMIND_DAYS[item.id - ID_REMIND];
            book.setRemindsOn(days, !book.remindsOn(days));
            CloseJobService.schedule();
        } else if (item.id == ID_DIGEST) {
            book.setDigests(!book.digests());
            CloseJobService.schedule();
        }
        refresh();
    }
}
