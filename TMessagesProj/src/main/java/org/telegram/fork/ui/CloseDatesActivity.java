package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.DatePickerDialog;
import android.view.View;

import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseJobService;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** The birthday and the other yearly dates the owner writes down about one close person. Behind the PIN. */
public class CloseDatesActivity extends ForkFragment {

    private static final int ID_BIRTHDAY = 1;
    private static final int ID_ADD = 2;
    private static final int ID_DATE = 100;

    private final long personId;

    public CloseDatesActivity(long personId) {
        this.personId = personId;
    }

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkCloseDates);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        CloseBook book = CloseWatch.book(currentAccount);
        List<CloseBook.Occasion> occasions = book.occasions(personId);
        boolean own = !occasions.isEmpty() && occasions.get(0).birthday;
        items.add(UItem.asButton(ID_BIRTHDAY,
                getString(own ? R.string.ForkCloseBirthdayChange : R.string.ForkCloseBirthdayAdd)).accent());
        items.add(UItem.asButton(ID_ADD, getString(R.string.ForkCloseDateAdd)).accent());
        CloseBook.Current shows = CloseWatch.current(currentAccount, personId);
        items.add(UItem.asShadow(!own && shows != null && shows.birthDay > 0 ? LocaleController.formatString(
                R.string.ForkCloseBirthdayShown, day(shows.birthDay, shows.birthMonth, shows.birthYear)) : null));
        if (!occasions.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.ForkCloseDates)));
            for (CloseBook.Occasion o : occasions) {
                items.add(UItem.asButton(ID_DATE + o.id, name(o), day(o.day, o.month, o.year)));
            }
        }
        items.add(UItem.asShadow(getString(R.string.ForkCloseDatesInfo)));
    }

    private static String name(CloseBook.Occasion o) {
        return o.birthday ? getString(R.string.ForkCloseBirthdayName) : o.text;
    }

    private static String day(int day, int month, int year) {
        return year > 0 ? String.format(Locale.US, "%02d.%02d.%d", day, month, year)
                : String.format(Locale.US, "%02d.%02d", day, month);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_BIRTHDAY) {
            pick((day, month, year) -> {
                CloseWatch.book(currentAccount).setBirthday(personId, day, month, year);
                changed();
            });
        } else if (item.id == ID_ADD) {
            ForkInput.ask(this, getString(R.string.ForkCloseDateName), null, ForkInput.TEXT, CloseBook.MAX_TEXT,
                    getString(R.string.OK), text -> {
                        if (!text.trim().isEmpty()) {
                            pick((day, month, year) -> {
                                CloseWatch.book(currentAccount).addOccasion(personId, day, month, year, text);
                                changed();
                            });
                        }
                    });
        } else if (item.id >= ID_DATE) {
            confirmDelete(item.id - ID_DATE, String.valueOf(item.text));
        }
    }

    private interface DateConsumer {
        void accept(int day, int month, int year);
    }

    /** The day from a calendar, then whether its year says something. */
    private void pick(DateConsumer consumer) {
        if (getParentActivity() == null) {
            return;
        }
        Calendar today = Calendar.getInstance();
        new DatePickerDialog(getParentActivity(), (picker, year, month, day) -> {
            if (getParentActivity() == null) {
                return;
            }
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
            builder.setTitle(day(day, month + 1, year));
            builder.setMessage(getString(R.string.ForkCloseDateYear));
            builder.setPositiveButton(getString(R.string.ForkCloseDateKeepYear),
                    (dialog, which) -> consumer.accept(day, month + 1, year));
            builder.setNegativeButton(getString(R.string.ForkCloseDateNoYear),
                    (dialog, which) -> consumer.accept(day, month + 1, 0));
            showDialog(builder.create());
        }, today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void changed() {
        CloseJobService.schedule();
        getNotificationCenter().postNotificationName(NotificationCenter.newSuggestionsAvailable);
        refresh();
    }

    private void confirmDelete(int id, String text) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkDiaryDelete));
        builder.setMessage(text);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            CloseWatch.book(currentAccount).removeOccasion(personId, id);
            changed();
        });
        showDialog(builder.create());
    }
}
