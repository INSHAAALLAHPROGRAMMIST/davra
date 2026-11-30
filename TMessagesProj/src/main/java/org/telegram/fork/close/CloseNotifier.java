package org.telegram.fork.close;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.telegram.fork.ForkAccounts;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Announces news of close people: who, what, when and, for a photo or a story, the picture; or, as chosen, only
 * who has news, or only that there is news. Each new value is announced once. With an app passcode the notification
 * names nobody.
 * <p>
 * Called on the UI thread.
 */
public final class CloseNotifier {

    /** The action of the intent that opens the close people screen. */
    public static final String ACTION_OPEN = "uz.fork.action.OPEN_CLOSE";

    private static final String CHANNEL = "fork_close";
    private static final int GENERAL_ID = 0;
    private static final int PICTURE_SIDE = 640;
    private static final long PICTURE_STEP_MS = 700L;
    private static final int PICTURE_STEPS = 20;

    /** Until when a picture is still being waited for. */
    private static long waitingUntil;

    private CloseNotifier() {
    }

    static boolean busy() {
        return SystemClock.elapsedRealtime() < waitingUntil;
    }

    static void announce(int account, TLRPC.User user, CloseWatch.Shown shown) {
        CloseBook book = CloseWatch.book(account);
        long now = ConnectionsManager.getInstance(account).getCurrentTime();
        boolean untold = false;
        List<CloseBook.Item> wanted = new ArrayList<>();
        for (CloseBook.Item item : book.items(user.id, shown.current, now)) {
            if (item.untold) {
                untold = true;
                if (book.announces(item.news)) {
                    wanted.add(item);
                }
            }
        }
        if (!untold) {
            return;
        }
        // also what is not wanted now: switching its kind on later does not bring up old news
        book.tell(user.id, shown.current);
        if (wanted.isEmpty() || !book.notifies() || ForkAccounts.isHidden(account)) {
            return;
        }
        // with an app passcode the names stay behind it too
        CloseBook.Style style = SharedConfig.passcodeHash.length() > 0 ? CloseBook.Style.QUIET : book.style();
        if (style == CloseBook.Style.QUIET) {
            post(account, user.id, null, null, null);
            return;
        }
        if (style == CloseBook.Style.WHO) {
            post(account, user.id, UserObject.getUserName(user), getString(R.string.ForkCloseHasNews), null);
            return;
        }
        StringBuilder text = new StringBuilder();
        CloseText.Picture picture = null;
        for (CloseBook.Item item : wanted) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(CloseText.title(item.news));
            String value = CloseText.value(account, item.news, shown);
            if (!value.isEmpty()) {
                text.append(": ").append(value);
            }
            text.append(" · ").append(CloseText.moment(item, shown.current));
            // the story comes after the photo and wins: it is the fresher of the two
            CloseText.Picture found = CloseText.picture(item.news, shown, user, PICTURE_SIDE);
            if (found != null) {
                picture = found;
            }
        }
        String name = UserObject.getUserName(user);
        if (picture == null) {
            post(account, user.id, name, text.toString(), null);
        } else {
            File file = FileLoader.getInstance(account).getPathToAttach(picture.size, true);
            FileLoader.getInstance(account).loadFile(picture.location, picture.parent, "jpg", FileLoader.PRIORITY_NORMAL, 1);
            waitForPicture(account, user.id, name, text.toString(), file, 0);
        }
    }

    private static void waitForPicture(int account, long personId, String name, String text, File file, int step) {
        waitingUntil = SystemClock.elapsedRealtime() + 2 * PICTURE_STEP_MS;
        Bitmap bitmap = file.exists() ? decode(file) : null;
        if (bitmap != null || step >= PICTURE_STEPS) {
            // without the picture when it does not come
            post(account, personId, name, text, bitmap);
            return;
        }
        AndroidUtilities.runOnUIThread(() -> waitForPicture(account, personId, name, text, file, step + 1), PICTURE_STEP_MS);
    }

    private static Bitmap decode(File file) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > PICTURE_SIDE * 2) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    /** With a null name the notification stays general. */
    private static void post(int account, long personId, String name, String text, Bitmap picture) {
        // the person may have been removed, or the account hidden, while the picture was on its way
        if (!CloseWatch.book(account).people().contains(personId) || ForkAccounts.isHidden(account)) {
            return;
        }
        Context context = ApplicationLoader.applicationContext;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.ForkClose),
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent intent = new Intent(context, LaunchActivity.class);
        intent.setAction(ACTION_OPEN);
        intent.putExtra("currentAccount", account);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        // the general ones share one place, so that they do not tell how many people have news
        int id = name == null ? GENERAL_ID : id(personId);
        PendingIntent open = PendingIntent.getActivity(context, id, intent, flags);

        Notification general = builder(context, open)
                .setContentTitle(getString(R.string.ForkClose))
                .setContentText(getString(R.string.ForkCloseNotificationGeneric))
                .build();
        Notification notification = general;
        if (name != null) {
            NotificationCompat.Builder builder = builder(context, open)
                    .setContentTitle(name)
                    .setContentText(text)
                    // the lock screen only says that there is news
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(general);
            if (picture != null) {
                builder.setLargeIcon(picture)
                        .setStyle(new NotificationCompat.BigPictureStyle().bigPicture(picture).setSummaryText(text));
            } else {
                builder.setStyle(new NotificationCompat.BigTextStyle().bigText(text));
            }
            notification = builder.build();
        }
        try {
            NotificationManagerCompat.from(context).notify(tag(account), id, notification);
        } catch (SecurityException e) {
            // notifications are not allowed for the app
            FileLog.e(e);
        }
    }

    private static NotificationCompat.Builder builder(Context context, PendingIntent open) {
        return new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentIntent(open)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setAutoCancel(true);
    }

    private static String tag(int account) {
        return "close" + account;
    }

    private static int id(long personId) {
        return (int) (personId ^ (personId >>> 32));
    }

    /** Takes away the notification about a person, and the general one. */
    public static void cancel(int account, long personId) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(ApplicationLoader.applicationContext);
        manager.cancel(tag(account), id(personId));
        manager.cancel(tag(account), GENERAL_ID);
    }

    public static void cancelAll(int account) {
        NotificationManagerCompat.from(ApplicationLoader.applicationContext).cancel(tag(account), GENERAL_ID);
        for (long personId : CloseWatch.book(account).people()) {
            cancel(account, personId);
        }
    }
}
