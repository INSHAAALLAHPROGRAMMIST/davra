package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** A dialog that asks for one line or a few of text. */
final class ForkInput {

    static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
    static final int LINES = TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    static final int PASSWORD = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;

    interface Consumer {
        void accept(String text);
    }

    private ForkInput() {
    }

    /** {@code message} may be null; {@code accept} names the button that goes on. */
    static void ask(BaseFragment fragment, CharSequence title, CharSequence message, int type, int maxLength,
                    CharSequence accept, Consumer consumer) {
        Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        EditText input = new EditText(context);
        input.setInputType(type);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, fragment.getResourceProvider()));
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, fragment.getResourceProvider());
        builder.setTitle(title);
        if (message != null) {
            builder.setMessage(message);
        }
        builder.setView(layout);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        // after this dialog has gone, so that the next one is not closed with it
        builder.setPositiveButton(accept, (dialog, which) -> {
            String text = input.getText().toString();
            AndroidUtilities.runOnUIThread(() -> consumer.accept(text));
        });
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        });
        fragment.showDialog(dialog);
    }
}
