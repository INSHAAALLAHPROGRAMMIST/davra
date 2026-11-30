package org.telegram.fork;

import android.os.Build;

import androidx.core.content.pm.ShortcutManagerCompat;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Groups and hiding applied to account slots. Screens that offer accounts ask {@link #isListed(int)} or
 * {@link #listed()}; anything that would announce an account asks {@link #isHidden(int)}.
 */
public final class ForkAccounts {

    private static volatile AccountBook book;

    private ForkAccounts() {
    }

    public static AccountBook book() {
        AccountBook local = book;
        if (local == null) {
            synchronized (ForkAccounts.class) {
                local = book;
                if (local == null) {
                    book = local = new AccountBook(ForkStore.get());
                }
            }
        }
        return local;
    }

    public static long userId(int account) {
        return UserConfig.getInstance(account).getClientUserId();
    }

    public static boolean isHidden(int account) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) {
            return false;
        }
        long userId = userId(account);
        return userId != 0 && book().isHidden(userId);
    }

    /** Signed in and not hidden. */
    public static boolean isListed(int account) {
        return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                && UserConfig.getInstance(account).isClientActivated() && !isHidden(account);
    }

    /** Visible signed-in accounts, by group and then by sign-in time. */
    public static ArrayList<Integer> listed() {
        ArrayList<Integer> accounts = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (isListed(a)) {
                accounts.add(a);
            }
        }
        sort(accounts);
        return accounts;
    }

    public static AccountOrder order() {
        return new AccountOrder(ForkStore.get());
    }

    /** By the owner's own order once there is one; until then by group. Ties go by sign-in time. */
    public static void sort(List<Integer> accounts) {
        AccountOrder order = order();
        boolean own = order.isSet();
        Collections.sort(accounts, (a, b) -> {
            int first = own ? Integer.compare(order.position(userId(a)), order.position(userId(b)))
                    : Integer.compare(book().sortKey(userId(a)), book().sortKey(userId(b)));
            return first != 0 ? first
                    : Integer.compare(UserConfig.getInstance(a).loginTime, UserConfig.getInstance(b).loginTime);
        });
    }

    /** Stores a new order of the visible accounts, given as slots. */
    public static void arrange(List<Integer> visible) {
        ArrayList<Integer> all = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                all.add(a);
            }
        }
        sort(all);
        List<Long> current = new ArrayList<>();
        for (int account : all) {
            current.add(userId(account));
        }
        List<Long> moved = new ArrayList<>();
        for (int account : visible) {
            moved.add(userId(account));
        }
        order().arrange(current, moved);
    }

    /** @return the group name of the account, or null. */
    public static String groupName(int account) {
        AccountBook.Group group = book().group(book().groupOf(userId(account)));
        return group == null ? null : group.name();
    }

    public static int listedCount() {
        return listed().size();
    }

    /** @return the first visible account, or -1. */
    public static int firstListed() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (isListed(a)) {
                return a;
            }
        }
        return -1;
    }

    /** User ids of all signed-in accounts, hidden ones included. */
    public static List<Long> signedInUserIds() {
        List<Long> ids = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                ids.add(userId(a));
            }
        }
        return ids;
    }

    /** At start-up, before any screen exists: a hidden account must not be the selected one. */
    public static void ensureSelectedVisible() {
        if (isHidden(UserConfig.selectedAccount)) {
            int account = firstListed();
            if (account >= 0) {
                UserConfig.selectedAccount = account;
                UserConfig.getInstance(0).saveConfig(false);
            }
        }
    }

    /** Applies a change of the hidden set to everything that may already show a now hidden account. */
    public static void onVisibilityChanged() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            if (isHidden(a)) {
                NotificationsController.getInstance(a).hideNotifications();
                NotificationsController.getInstance(a).showNotifications();
                NotificationsController.getInstance(a).deleteAllNotificationChannels();
                org.telegram.fork.close.CloseNotifier.cancelAll(a);
            } else {
                NotificationsController.getInstance(a).showNotifications();
            }
            // removes the Android account entry of hidden accounts and restores it for visible ones
            org.telegram.messenger.ContactsController.getInstance(a).checkAppAccount();
        }
        org.telegram.fork.close.CloseJobService.schedule();
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (playing != null && isHidden(playing.currentAccount)) {
            MediaController.getInstance().cleanupPlayer(true, true);
        }
        if (isHidden(UserConfig.selectedAccount)) {
            int account = firstListed();
            if (account >= 0 && LaunchActivity.instance != null) {
                LaunchActivity.instance.switchToAccount(account, true);
            } else {
                ensureSelectedVisible();
            }
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                ShortcutManagerCompat.removeAllDynamicShortcuts(ApplicationLoader.applicationContext);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            MediaDataController.getInstance(UserConfig.selectedAccount).buildShortcuts();
        }
        NotificationsController.getInstance(UserConfig.selectedAccount).updateBadge();
        NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
    }
}
