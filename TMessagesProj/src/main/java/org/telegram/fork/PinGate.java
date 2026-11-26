package org.telegram.fork;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.Components.LayoutHelper;

/**
 * The door to the PIN protected screens. A correct PIN opens it until the app goes to the background;
 * protected screens close themselves when they come back to a closed door.
 */
public final class PinGate {

    private static volatile boolean open;
    private static boolean watching;

    private PinGate() {
    }

    public static boolean isOpen() {
        return open;
    }

    public static PinVault vault() {
        return new PinVault(ForkStore.get(), System::currentTimeMillis);
    }

    /** Asks for the PIN (creating one the first time) and runs {@code then} when it is right. */
    public static void enter(BaseFragment fragment, Runnable then) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (vault().hasPin()) {
            ask(fragment, then);
        } else {
            create(fragment, then);
        }
    }

    private static void unlock(Runnable then) {
        if (!watching && ForegroundDetector.getInstance() != null) {
            watching = true;
            ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
                @Override
                public void onBecameForeground() {
                }

                @Override
                public void onBecameBackground() {
                    open = false;
                }
            });
        }
        open = true;
        then.run();
    }

    private static void ask(BaseFragment fragment, Runnable then) {
        PinVault vault = vault();
        if (vault.lockedForMs() > 0) {
            showLocked(fragment, vault.lockedForMs(), then);
            return;
        }
        prompt(fragment, R.string.ForkPinEnter, pin -> {
            PinVault.Result result = vault.check(pin);
            if (result == PinVault.Result.OK) {
                unlock(then);
            } else if (vault.lockedForMs() > 0) {
                showLocked(fragment, vault.lockedForMs(), then);
            } else {
                toast(fragment.getParentActivity(), R.string.ForkPinWrong);
                ask(fragment, then);
            }
        }, () -> confirmReset(fragment, then));
    }

    private static void create(BaseFragment fragment, Runnable then) {
        prompt(fragment, R.string.ForkPinCreate, first -> {
            if (!PinVault.isAcceptable(first)) {
                toast(fragment.getParentActivity(), R.string.ForkPinRules);
                create(fragment, then);
                return;
            }
            prompt(fragment, R.string.ForkPinRepeat, second -> {
                if (!first.equals(second)) {
                    toast(fragment.getParentActivity(), R.string.ForkPinMismatch);
                    create(fragment, then);
                    return;
                }
                vault().setPin(first);
                unlock(then);
            }, null);
        }, null);
    }

    private static void showLocked(BaseFragment fragment, long leftMs, Runnable then) {
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.ForkPinTitle));
        long seconds = (leftMs + 999) / 1000;
        builder.setMessage(LocaleController.formatString(R.string.ForkPinLocked, (int) seconds));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
        builder.setNeutralButton(LocaleController.getString(R.string.ForkPinForgot), (d, w) -> confirmReset(fragment, then));
        fragment.showDialog(builder.create());
    }

    private static void confirmReset(BaseFragment fragment, Runnable then) {
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.ForkPinForgot));
        builder.setMessage(LocaleController.getString(R.string.ForkPinResetInfo));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.ForkPinReset), (d, w) -> {
            // never reveals anything: hidden accounts leave this device together with the old PIN
            ForkReset.signOutHiddenAndClearPin();
            toast(fragment.getParentActivity(), R.string.ForkPinResetDone);
        });
        fragment.showDialog(builder.create());
    }

    private interface PinConsumer {
        void accept(String pin);
    }

    private static void prompt(BaseFragment fragment, int title, PinConsumer consumer, Runnable forgot) {
        Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(PinVault.MAX_LENGTH)});
        input.setGravity(Gravity.CENTER);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, fragment.getResourceProvider()));
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, fragment.getResourceProvider());
        builder.setTitle(LocaleController.getString(title));
        builder.setView(layout);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.OK),
                (d, w) -> AndroidUtilities.runOnUIThread(() -> consumer.accept(input.getText().toString())));
        if (forgot != null) {
            builder.setNeutralButton(LocaleController.getString(R.string.ForkPinForgot),
                    (d, w) -> AndroidUtilities.runOnUIThread(forgot));
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        });
        fragment.showDialog(dialog);
    }

    private static void toast(Context context, int text) {
        if (context != null) {
            Toast.makeText(context, LocaleController.getString(text), Toast.LENGTH_SHORT).show();
        }
    }
}
