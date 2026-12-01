package org.telegram.fork.close;

import static org.telegram.messenger.LocaleController.getString;

import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Reminds about dates of close people that have come near, and once a week sums up who is waiting: dates, long
 * silences and unanswered messages. Everything comes from what is on the device already; nothing is asked here.
 * <p>
 * Called on the UI thread.
 */
public final class CloseReminders {

    /** Nothing is sent before this hour of the morning. */
    private static final int FROM_HOUR = 8;
    /** A silence this long is worth a line in the weekly summary. */
    private static final int SILENT_DAYS = 7;
    private static final int MAX_NAMES = 5;

    private CloseReminders() {
    }

    static void checkAll() {
        for (int account : ForkAccounts.listed()) {
            check(account);
        }
    }

    public static void check(int account) {
        if (!CloseWatch.hasPeople(account) || !ForkAccounts.isListed(account)
                || Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < FROM_HOUR) {
            return;
        }
        CloseBook book = CloseWatch.book(account);
        int today = CloseWatch.today();
        MessagesController controller = MessagesController.getInstance(account);
        for (long personId : book.people()) {
            List<CloseBook.Coming> due = book.reminders(personId, CloseWatch.current(account, personId), today);
            TLRPC.User user = due.isEmpty() ? null : controller.getUser(personId);
            // without the record of the person there is no name yet; a later turn finds it
            if (user == null) {
                continue;
            }
            for (CloseBook.Coming coming : due) {
                book.reminded(personId, coming);
            }
            CloseNotifier.remind(account, user, due);
        }
        // the silences are only known once the chat list is loaded
        if (book.digestDue(today) && !CloseWatch.busy() && controller.dialogs_dict.size() > 0) {
            summary(account, book, today);
        }
    }

    private static void summary(int account, CloseBook book, int today) {
        List<String> dates = new ArrayList<>();
        List<String> silent = new ArrayList<>();
        List<String> waiting = new ArrayList<>();
        for (long personId : book.people()) {
            CloseWatch.State state = CloseWatch.state(account, personId);
            if (state.user == null) {
                continue;
            }
            String name = UserObject.getUserName(state.user);
            for (CloseBook.Coming coming : state.coming) {
                dates.add(name + ": " + CloseText.coming(coming));
            }
            if (state.silentDays >= SILENT_DAYS) {
                silent.add(LocaleController.formatString(R.string.ForkCloseWeekDays, name, state.silentDays));
            }
            if (state.unanswered) {
                waiting.add(name);
            }
        }
        if (dates.isEmpty() && silent.isEmpty() && waiting.isEmpty()) {
            return;
        }
        book.digested(today);
        StringBuilder full = new StringBuilder();
        line(full, R.string.ForkCloseWeekDates, dates, "\n");
        line(full, R.string.ForkCloseWeekSilent, silent, ", ");
        line(full, R.string.ForkCloseWeekWaiting, waiting, ", ");
        String counts = LocaleController.formatString(R.string.ForkCloseWeekCounts,
                dates.size(), silent.size(), waiting.size());
        CloseNotifier.summary(account, full.toString(), counts);
    }

    private static void line(StringBuilder out, int title, List<String> entries, String between) {
        if (entries.isEmpty()) {
            return;
        }
        if (out.length() > 0) {
            out.append('\n');
        }
        out.append(getString(title)).append(": ");
        for (int i = 0; i < entries.size() && i < MAX_NAMES; i++) {
            if (i > 0) {
                out.append(between);
            }
            out.append(entries.get(i));
        }
        if (entries.size() > MAX_NAMES) {
            out.append(" +").append(entries.size() - MAX_NAMES);
        }
    }
}
