package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.ForegroundDetector;

/**
 * Android closes the running task when the launcher alias it was started through is disabled. A chosen icon is
 * therefore only remembered, and put in place once the app has been left.
 */
public class LauncherIconController {
    private static final String PENDING = "fork_pending_icon";
    private static boolean watching;
    private static final Runnable applyPending = () -> {
        LauncherIcon icon = pending();
        if (icon == null || ForegroundDetector.getInstance().isForeground()) {
            return;
        }
        apply(icon);
        MessagesController.getGlobalMainSettings().edit().remove(PENDING).apply();
    };

    public static void tryFixLauncherIconIfNeeded() {
        if (pending() != null) {
            // chosen before the process ended: still waits until the app is left
            watch();
            return;
        }
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isApplied(icon)) {
                return;
            }
        }

        apply(LauncherIcon.DEFAULT);
    }

    /** True for the chosen icon, whether or not it is in place yet. */
    public static boolean isEnabled(LauncherIcon icon) {
        LauncherIcon pending = pending();
        return pending != null ? icon == pending : isApplied(icon);
    }

    public static void setIcon(LauncherIcon icon) {
        if (isApplied(icon)) {
            MessagesController.getGlobalMainSettings().edit().remove(PENDING).apply();
            return;
        }
        MessagesController.getGlobalMainSettings().edit().putString(PENDING, icon.key).apply();
        watch();
    }

    private static LauncherIcon pending() {
        String key = MessagesController.getGlobalMainSettings().getString(PENDING, null);
        if (key != null) {
            for (LauncherIcon icon : LauncherIcon.values()) {
                if (icon.key.equals(key)) {
                    return icon;
                }
            }
        }
        return null;
    }

    private static boolean isApplied(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    private static void watch() {
        if (watching || ForegroundDetector.getInstance() == null) {
            return;
        }
        watching = true;
        ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
            @Override
            public void onBecameForeground() {
                AndroidUtilities.cancelRunOnUIThread(applyPending);
            }

            @Override
            public void onBecameBackground() {
                // the pause skips the moment between two activities, as on a screen rotation
                AndroidUtilities.cancelRunOnUIThread(applyPending);
                AndroidUtilities.runOnUIThread(applyPending, 1000);
            }
        });
    }

    private static void apply(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        // the new one first, so that the home screen never sees the app without a launcher entry
        pm.setComponentEnabledSetting(icon.getComponentName(ctx), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (LauncherIcon i : LauncherIcon.values()) {
            if (i != icon) {
                pm.setComponentEnabledSetting(i.getComponentName(ctx), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        }
    }

    public enum LauncherIcon {
        // The order here is the order in Chat Settings. DEFAULT must match the alias enabled in the manifest.
        DENGIZ("DengizIcon", R.drawable.fork_icon_01_bg, R.drawable.fork_icon_01_fg, R.string.ForkIcon01),
        YALPIZ("YalpizIcon", R.drawable.fork_icon_02_bg, R.drawable.fork_icon_02_fg, R.string.ForkIcon02),
        TUN("TunIcon", R.drawable.fork_icon_03_bg, R.drawable.fork_icon_03_fg, R.string.ForkIcon03),
        DRON("DronIcon", R.drawable.fork_icon_04_bg, R.drawable.fork_icon_04_fg, R.string.ForkIcon04),
        ORIGAMI("OrigamiIcon", R.drawable.fork_icon_05_bg, R.drawable.fork_icon_05_fg, R.string.ForkIcon05),
        PARVOZ("ParvozIcon", R.drawable.fork_icon_06_bg, R.drawable.fork_icon_06_fg, R.string.ForkIcon06),
        DEFAULT("DefaultIcon", R.drawable.fork_icon_07_bg, R.drawable.fork_icon_07_fg, R.string.ForkIcon07),
        POCHTA("PochtaIcon", R.drawable.fork_icon_08_bg, R.drawable.fork_icon_08_fg, R.string.ForkIcon08),
        QOGOZ("QogozIcon", R.drawable.fork_icon_09_bg, R.drawable.fork_icon_09_fg, R.string.ForkIcon09),
        XABAR("XabarIcon", R.drawable.fork_icon_10_bg, R.drawable.fork_icon_10_fg, R.string.ForkIcon10);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }
    }
}
