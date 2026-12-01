package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.os.Bundle;
import android.widget.Toast;

import org.telegram.fork.PinGate;
import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseText;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * What can be done about a date that comes round: write now, or write a message that the server sends on the morning
 * of that day. The owner writes every word; one message to one person.
 */
final class CloseGreeting {

    private static final int HOUR = 9;
    private static final int MAX_LENGTH = 1000;
    /** The server schedules at most a year ahead; what is listed is a week away at most. */
    private static final int SOONEST = 60;

    private CloseGreeting() {
    }

    static void show(BaseFragment fragment, long personId, CloseBook.Coming coming) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        int account = fragment.getCurrentAccount();
        TLRPC.User user = MessagesController.getInstance(account).getUser(personId);
        int when = morning(coming.date);
        ArrayList<CharSequence> choices = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        choices.add(getString(R.string.ForkCloseChat));
        actions.add(() -> {
            Bundle args = new Bundle();
            args.putLong("user_id", personId);
            fragment.presentFragment(new ChatActivity(args));
        });
        // where a message costs stars, nothing is scheduled behind the owner's back
        if (user != null && user.send_paid_messages_stars == 0
                && when > ConnectionsManager.getInstance(account).getCurrentTime() + SOONEST) {
            choices.add(LocaleController.formatString(R.string.ForkCloseSchedule, time(when)));
            actions.add(() -> write(fragment, personId, UserObject.getUserName(user), when));
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(CloseText.coming(coming));
        builder.setItems(choices.toArray(new CharSequence[0]), (dialog, which) -> actions.get(which).run());
        fragment.showDialog(builder.create());
    }

    private static void write(BaseFragment fragment, long personId, String name, int when) {
        ForkInput.ask(fragment, name, LocaleController.formatString(R.string.ForkCloseScheduleInfo, time(when)),
                ForkInput.LINES, MAX_LENGTH, getString(R.string.ForkCloseScheduleButton), text -> {
                    String message = text.trim();
                    int account = fragment.getCurrentAccount();
                    // the door may have shut while the message was being written
                    if (message.isEmpty() || !PinGate.isOpen()
                            || when <= ConnectionsManager.getInstance(account).getCurrentTime() + SOONEST) {
                        return;
                    }
                    SendMessagesHelper.getInstance(account).sendMessage(SendMessagesHelper.SendMessageParams.of(
                            message, personId, null, null, null, false, null, null, null, true, when, 0, null, false));
                    if (fragment.getParentActivity() != null) {
                        Toast.makeText(fragment.getParentActivity(),
                                LocaleController.formatString(R.string.ForkCloseScheduled, time(when)),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    /** Nine in the morning of a day written as yyyymmdd, in seconds. */
    private static int morning(int date) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(date / 10000, date / 100 % 100 - 1, date % 100, HOUR, 0);
        return (int) (calendar.getTimeInMillis() / 1000);
    }

    private static String time(int seconds) {
        return LocaleController.formatDateTime(seconds, true);
    }
}
