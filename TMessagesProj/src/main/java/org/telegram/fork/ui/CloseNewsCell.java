package org.telegram.fork.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.fork.close.CloseBook;
import org.telegram.fork.close.CloseText;
import org.telegram.fork.close.CloseWatch;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/** One piece of news: the picture when there is one, what is new, the new thing itself and the moment. */
class CloseNewsCell extends LinearLayout {

    private final BackupImageView image;
    private final TextView title;
    private final TextView value;
    private final TextView time;

    CloseNewsCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        setOrientation(HORIZONTAL);
        setPadding(dp(21), dp(10), dp(21), dp(10));
        setBackground(Theme.getSelectorDrawable(false));

        image = new BackupImageView(context);
        image.setRoundRadius(dp(10));
        addView(image, LayoutHelper.createLinear(56, 56, Gravity.TOP, 0, 0, 14, 0));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        title = text(context, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        value = text(context, 15, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        value.setMaxLines(6);
        value.setEllipsize(TextUtils.TruncateAt.END);
        time = text(context, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        column.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        column.addView(value, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 3, 0, 0));
        column.addView(time, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 3, 0, 0));
        addView(column, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
    }

    private static TextView text(Context context, int size, int color) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color);
        return view;
    }

    void bind(int account, CloseBook.Item item, CloseWatch.Shown shown, TLRPC.User user) {
        title.setText(CloseText.title(item.news));
        String written = CloseText.value(account, item.news, shown);
        value.setText(written);
        value.setVisibility(written.isEmpty() ? GONE : VISIBLE);
        time.setText(CloseText.moment(item, shown.current));
        CloseText.Picture picture = CloseText.picture(item.news, shown, user, 160);
        image.setVisibility(picture == null ? GONE : VISIBLE);
        if (picture != null) {
            image.getImageReceiver().setCurrentAccount(account);
            image.setImage(picture.location, "56_56", (Drawable) null, picture.parent);
        }
    }
}
