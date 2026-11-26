package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.DatePickerDialog;
import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** The owner's own notes about one close person. Behind the PIN. */
public class CloseDiaryActivity extends ForkFragment {

    private static final int ID_ADD_NOTE = 1;
    private static final int ID_ADD_PLAN = 2;
    private static final int ID_PLAN = 1_000;
    private static final int ID_NOTE = 10_000;

    private static final String[] MOODS = {"🙂", "😐", "😔"};
    private static final long MONTH = 30L * 24 * 60 * 60;

    private final long personId;
    private final List<CloseBook.Note> notes = new ArrayList<>();

    public CloseDiaryActivity(long personId) {
        this.personId = personId;
    }

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkDiary);
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        CloseBook book = CloseWatch.book(currentAccount);
        items.add(UItem.asButton(ID_ADD_NOTE, getString(R.string.ForkDiaryAddNote)).accent());
        items.add(UItem.asButton(ID_ADD_PLAN, getString(R.string.ForkDiaryAddPlan)).accent());
        int[] moods = book.moods(personId, now() - MONTH);
        String month = LocaleController.formatString(R.string.ForkDiaryMonth, moods[0], moods[1], moods[2]);
        if (book.gloomy(personId)) {
            month = month + "\n" + getString(R.string.ForkDiaryGloomy);
        }
        items.add(UItem.asShadow(month));

        List<CloseBook.Plan> plans = book.plans(personId);
        if (!plans.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.ForkDiaryPlans)));
            for (CloseBook.Plan plan : plans) {
                String day = String.format(Locale.US, "%02d.%02d", plan.day % 100, plan.day / 100 % 100);
                items.add(UItem.asButton(ID_PLAN + plan.id, plan.text, day));
            }
            items.add(UItem.asShadow(null));
        }

        notes.clear();
        notes.addAll(book.notes(personId));
        if (!notes.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.ForkDiaryNotes)));
            Calendar calendar = Calendar.getInstance();
            for (int i = 0; i < notes.size(); i++) {
                CloseBook.Note note = notes.get(i);
                calendar.setTimeInMillis(note.time * 1000);
                String day = String.format(Locale.US, "%02d.%02d",
                        calendar.get(Calendar.DAY_OF_MONTH), calendar.get(Calendar.MONTH) + 1);
                String mood = note.mood >= 0 && note.mood < MOODS.length ? MOODS[note.mood] + " " : "";
                items.add(UItem.asButton(ID_NOTE + i, mood + note.text, day));
            }
        }
        items.add(UItem.asShadow(getString(R.string.ForkDiaryInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ADD_NOTE) {
            chooseMood();
        } else if (item.id == ID_ADD_PLAN) {
            chooseDay();
        } else if (item.id >= ID_NOTE) {
            int index = item.id - ID_NOTE;
            if (index < notes.size()) {
                CloseBook.Note note = notes.get(index);
                confirmDelete(note.text, () -> CloseWatch.book(currentAccount).removeNote(personId, note.time));
            }
        } else if (item.id >= ID_PLAN) {
            int planId = item.id - ID_PLAN;
            confirmDelete(String.valueOf(item.text), () -> CloseWatch.book(currentAccount).removePlan(personId, planId));
        }
    }

    private void chooseMood() {
        if (getParentActivity() == null) {
            return;
        }
        CharSequence[] choices = {MOODS[0], MOODS[1], MOODS[2], getString(R.string.ForkDiaryNoMood)};
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkDiaryMood));
        builder.setItems(choices, (dialog, which) -> {
            int mood = which < MOODS.length ? which : CloseBook.MOOD_NONE;
            askText(R.string.ForkDiaryNote, text -> CloseWatch.book(currentAccount).addNote(personId, now(), mood, text));
        });
        showDialog(builder.create());
    }

    private void chooseDay() {
        if (getParentActivity() == null) {
            return;
        }
        Calendar today = Calendar.getInstance();
        new DatePickerDialog(getParentActivity(), (picker, year, month, day) -> {
            int date = year * 10000 + (month + 1) * 100 + day;
            askText(R.string.ForkDiaryPlanText, text -> CloseWatch.book(currentAccount).addPlan(personId, date, text));
        }, today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH)).show();
    }

    private interface TextConsumer {
        void accept(String text);
    }

    private void askText(int title, TextConsumer consumer) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CloseBook.MAX_TEXT)});
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider()));
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(getString(title));
        builder.setView(layout);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.OK), (dialog, which) -> {
            consumer.accept(input.getText().toString());
            refresh();
        });
        showDialog(builder.create());
    }

    private void confirmDelete(String text, Runnable delete) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.ForkDiaryDelete));
        builder.setMessage(text);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            delete.run();
            refresh();
        });
        showDialog(builder.create());
    }
}
