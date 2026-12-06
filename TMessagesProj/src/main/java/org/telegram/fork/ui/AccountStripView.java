package org.telegram.fork.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * The accounts as one compact row of pictures, as tall as a row of the settings list: the pictures start where the icons
 * of the other rows do, the pencil that opens editing stands at the end of the same row. Every account, the current one
 * included, keeps its place, so that accounts with the same picture can be told apart by where they are.
 */
public class AccountStripView extends ViewGroup {

    /** In dp: about a row of the settings list. */
    public static final int HEIGHT = 64;

    private final ImageView pencil;
    private final List<Face> faces = new ArrayList<>();
    private final List<Boolean> gapBefore = new ArrayList<>();

    public AccountStripView(Context context, Runnable edit) {
        super(context);
        pencil = new ImageView(context);
        pencil.setScaleType(ImageView.ScaleType.CENTER);
        pencil.setImageResource(R.drawable.msg_edit);
        pencil.setContentDescription(getString(R.string.ForkAccountsEdit));
        pencil.setOnClickListener(v -> edit.run());
        addView(pencil);
    }

    public void bind(int currentAccount, List<Integer> accounts) {
        pencil.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN));
        pencil.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 1));
        while (faces.size() < accounts.size()) {
            Face face = new Face(getContext());
            faces.add(face);
            addView(face);
        }
        while (faces.size() > accounts.size()) {
            removeView(faces.remove(faces.size() - 1));
        }
        gapBefore.clear();
        String previous = null;
        for (int i = 0; i < accounts.size(); i++) {
            int account = accounts.get(i);
            String group = ForkAccounts.groupName(account);
            gapBefore.add(i > 0 && (group == null ? previous != null : !group.equals(previous)));
            previous = group;
            faces.get(i).bind(account, account == currentAccount, i + 1);
        }
        requestLayout();
        invalidate();
    }

    private int gaps() {
        int count = 0;
        for (boolean gap : gapBefore) {
            if (gap) {
                count++;
            }
        }
        return count;
    }

    /** The pictures take the room left of the pencil. */
    private int cell(int width) {
        int room = width - dp(12) - dp(52) - gaps() * dp(10);
        return Math.min(dp(50), room / Math.max(1, faces.size()));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int cell = cell(width);
        pencil.measure(MeasureSpec.makeMeasureSpec(dp(44), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(44), MeasureSpec.EXACTLY));
        for (Face face : faces) {
            face.measure(MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(HEIGHT), MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, dp(HEIGHT));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        pencil.layout(width - dp(8) - dp(44), (height - dp(44)) / 2, width - dp(8), (height + dp(44)) / 2);
        int cell = cell(width);
        int x = dp(12);
        for (int i = 0; i < faces.size(); i++) {
            if (gapBefore.get(i)) {
                x += dp(10);
            }
            faces.get(i).layout(x, 0, x + cell, height);
            x += cell;
        }
    }

    /** One account: its picture, a ring when it is the current one, and its unread count. */
    private static final class Face extends View {

        private final ImageReceiver picture = new ImageReceiver(this);
        private final AvatarDrawable placeholder = new AvatarDrawable();
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint count = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean current;
        private String unread;

        Face(Context context) {
            super(context);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2));
            count.setTextSize(dp(11));
            count.setTypeface(AndroidUtilities.bold());
            count.setTextAlign(Paint.Align.CENTER);
        }

        void bind(int account, boolean current, int number) {
            this.current = current;
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            placeholder.setInfo(account, user);
            picture.setCurrentAccount(account);
            picture.setForUserOrChat(user, placeholder);
            int messages = current ? 0 : MessagesStorage.getInstance(account).getMainUnreadCount();
            unread = messages <= 0 ? null : messages > 999 ? "999+" : LocaleController.formatNumber(messages, ',');
            setContentDescription(number + ". " + UserObject.getUserName(user));
            setOnClickListener(v -> {
                if (!current && LaunchActivity.instance != null) {
                    LaunchActivity.instance.switchToAccount(account, true);
                }
            });
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            picture.onAttachedToWindow();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            picture.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int size = Math.min(dp(40), getWidth() - dp(8));
            float x = (getWidth() - size) / 2f, y = (getHeight() - size) / 2f;
            picture.setRoundRadius(size / 2);
            picture.setImageCoords(x, y, size, size);
            picture.draw(canvas);
            if (current) {
                ring.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, size / 2f + dp(3), ring);
            }
            if (unread != null) {
                float half = Math.max(dp(8), count.measureText(unread) / 2f + dp(4));
                float cx = Math.min(getWidth() - half, x + size - dp(4)), cy = y + size - dp(4);
                rect.set(cx - half, cy - dp(8), cx + half, cy + dp(8));
                badge.setColor(Theme.getColor(Theme.key_chats_unreadCounter));
                canvas.drawRoundRect(rect, dp(8), dp(8), badge);
                count.setColor(Theme.getColor(Theme.key_chats_unreadCounterText));
                canvas.drawText(unread, cx, cy + dp(4), count);
            }
        }
    }
}
