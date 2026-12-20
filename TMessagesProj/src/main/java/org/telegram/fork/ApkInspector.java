package org.telegram.fork;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.pm.Signature;
import android.os.Build;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads an APK file without installing it, on the phone only. Depends on the Android framework alone, so that the
 * small test application in .github/fork/apktest can run it on an emulator.
 */
public final class ApkInspector {

    public static final class Info {
        public String label;
        public String packageName;
        public String versionName;
        public long versionCode;
        /** SHA-256 of each signing certificate, as colon-separated hex. */
        public final List<String> certificates = new ArrayList<>();
        public final List<String> permissions = new ArrayList<>();
        /** The permissions that services and receivers are declared with. */
        public final List<String> guards = new ArrayList<>();
    }

    private ApkInspector() {
    }

    /** @return null if the file cannot be read as an application. Slow for large files: call off the main thread. */
    public static Info inspect(Context context, File file) {
        try {
            PackageManager manager = context.getPackageManager();
            String path = file.getAbsolutePath();
            // components that are switched off at first still count: an application can switch them on later
            int parts = PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS
                    | PackageManager.GET_DISABLED_COMPONENTS;
            PackageInfo info = manager.getPackageArchiveInfo(path, parts);
            if (info == null || info.applicationInfo == null) {
                return null;
            }
            Info result = new Info();
            ApplicationInfo application = info.applicationInfo;
            application.sourceDir = path;
            application.publicSourceDir = path;
            result.packageName = info.packageName;
            result.versionName = info.versionName;
            result.versionCode = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            try {
                result.label = String.valueOf(application.loadLabel(manager));
            } catch (Exception e) {
                result.label = info.packageName;
            }
            if (info.requestedPermissions != null) {
                result.permissions.addAll(Arrays.asList(info.requestedPermissions));
            }
            if (info.services != null) {
                for (ServiceInfo service : info.services) {
                    if (service.permission != null) {
                        result.guards.add(service.permission);
                    }
                }
            }
            if (info.receivers != null) {
                for (ActivityInfo receiver : info.receivers) {
                    if (receiver.permission != null) {
                        result.guards.add(receiver.permission);
                    }
                }
            }
            readCertificates(manager, path, result.certificates);
            return result;
        } catch (Throwable e) {
            // a hostile file must not take the application down
            return null;
        }
    }

    /** Asked separately: a failure here leaves the rest of the answer. */
    @SuppressWarnings("deprecation")
    private static void readCertificates(PackageManager manager, String path, List<String> result) {
        try {
            Signature[] signatures = null;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo info = manager.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES);
                if (info != null && info.signingInfo != null) {
                    signatures = info.signingInfo.getApkContentsSigners();
                }
            }
            if (signatures == null) {
                // some releases of Android leave signingInfo empty for a file that is not installed
                PackageInfo info = manager.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES);
                signatures = info != null ? info.signatures : null;
            }
            if (signatures == null) {
                return;
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signature : signatures) {
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest(signature.toByteArray())) {
                    if (hex.length() > 0) {
                        hex.append(':');
                    }
                    hex.append(String.format("%02X", b & 0xff));
                }
                result.add(hex.toString());
            }
        } catch (Throwable ignore) {
            result.clear();
        }
    }
}
