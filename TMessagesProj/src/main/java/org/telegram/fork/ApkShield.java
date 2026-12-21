package org.telegram.fork;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.DialogInterface;
import android.view.View;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import java.io.File;
import java.util.EnumSet;

/** The window that stands between an APK file in a chat and the system installer. */
public final class ApkShield {

    private static final int NAME_LIMIT = 80;

    private ApkShield() {
    }

    public static boolean isOn() {
        return new ApkGuard(ForkStore.get()).isOn();
    }

    public static void setOn(boolean on) {
        new ApkGuard(ForkStore.get()).setOn(on);
    }

    /**
     * @param fileName     the name the file is opened under, often an internal one of the cache
     * @param originalName the name the sender gave, when the caller knows it and has no message
     * @param message      the message the file belongs to, or null when the caller does not know it
     * @param proceed opens the file as if there were no shield; run only after the user insists
     * @return true if the shield took over and the caller must not open the file
     */
    public static boolean intercept(File file, String fileName, String originalName, String mimeType,
                                    MessageObject message, Activity activity, Theme.ResourcesProvider resourcesProvider, Runnable proceed) {
        if (file == null || activity == null || !isOn()) {
            return false;
        }
        TLRPC.Document document = message != null ? message.getDocument() : null;
        String[] types = {mimeType, document != null ? document.mime_type : null};
        if ((originalName == null || originalName.isEmpty()) && document != null) {
            originalName = FileLoader.getDocumentFileName(document);
        }
        String[] names = {originalName, fileName, file.getName()};
        if (!ApkGuard.isApk(types, names)) {
            return false;
        }

        String shownName = ApkGuard.displayName(NAME_LIMIT, originalName, fileName, file.getName());
        String from = describeSender(message);
        AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER, resourcesProvider);
        boolean[] cancelled = {false};
        progress.setOnCancelListener(dialog -> cancelled[0] = true);
        progress.showDelayed(150);

        // reading a large file and its signature takes seconds
        new Thread(() -> {
            ApkInspector.Info info = ApkInspector.inspect(activity.getApplicationContext(), file);
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    progress.dismiss();
                } catch (Exception e) {
                    FileLog.e(e);
                }
                if (!cancelled[0] && !activity.isFinishing() && !activity.isDestroyed()) {
                    show(activity, resourcesProvider, shownName, from, info, proceed);
                }
            });
        }).start();
        return true;
    }

    private static void show(Activity activity, Theme.ResourcesProvider resourcesProvider, String fileName,
                             String from, ApkInspector.Info info, Runnable proceed) {
        StringBuilder text = new StringBuilder();
        if (info == null) {
            text.append(getString(R.string.ForkApkUnreadable));
        } else {
            EnumSet<ApkGuard.Risk> risks = ApkGuard.risks(info.permissions, info.guards);
            text.append(getString(headline(risks)));
            for (ApkGuard.Risk risk : risks) {
                text.append("\n• ").append(getString(line(risk)));
            }
        }
        text.append("\n\n").append(from);
        text.append("\n\n").append(formatString(R.string.ForkApkFile, fileName));
        if (info != null) {
            text.append('\n').append(formatString(R.string.ForkApkLabel, ApkGuard.clean(info.label, NAME_LIMIT)));
            text.append('\n').append(formatString(R.string.ForkApkPackage, ApkGuard.clean(info.packageName, 200)));
            text.append('\n').append(formatString(R.string.ForkApkVersion,
                    ApkGuard.clean(info.versionName, NAME_LIMIT), String.valueOf(info.versionCode)));
            for (String certificate : info.certificates) {
                text.append('\n').append(formatString(R.string.ForkApkCertificate, certificate));
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity, resourcesProvider);
        builder.setTitle(getString(R.string.ForkApk));
        builder.setMessage(text);
        builder.setPositiveButton(getString(R.string.ForkApkRefuse), null);
        builder.setNegativeButton(getString(R.string.ForkApkInsist),
                (dialog, which) -> confirm(activity, resourcesProvider, proceed));
        AlertDialog dialog = builder.create();
        dialog.show();
        quiet(dialog, resourcesProvider);
    }

    private static void confirm(Activity activity, Theme.ResourcesProvider resourcesProvider, Runnable proceed) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, resourcesProvider);
        builder.setTitle(getString(R.string.ForkApkSureTitle));
        builder.setMessage(getString(R.string.ForkApkSure));
        builder.setPositiveButton(getString(R.string.ForkApkRefuse), null);
        builder.setNegativeButton(getString(R.string.ForkApkInstall), (dialog, which) -> {
            try {
                proceed.run();
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
        AlertDialog dialog = builder.create();
        dialog.show();
        quiet(dialog, resourcesProvider);
    }

    /** The risky button is grey, so that refusing stands out. */
    private static void quiet(AlertDialog dialog, Theme.ResourcesProvider resourcesProvider) {
        View button = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (button instanceof TextView) {
            ((TextView) button).setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        }
    }

    private static int headline(EnumSet<ApkGuard.Risk> risks) {
        if (risks.contains(ApkGuard.Risk.SMS)) {
            return R.string.ForkApkHeadSms;
        }
        if (risks.contains(ApkGuard.Risk.ACCESSIBILITY)) {
            return R.string.ForkApkHeadAccessibility;
        }
        if (risks.contains(ApkGuard.Risk.NOTIFICATIONS)) {
            return R.string.ForkApkHeadNotifications;
        }
        return risks.isEmpty() ? R.string.ForkApkHeadNone : R.string.ForkApkHeadOther;
    }

    private static int line(ApkGuard.Risk risk) {
        switch (risk) {
            case SMS:
                return R.string.ForkApkRiskSms;
            case ACCESSIBILITY:
                return R.string.ForkApkRiskAccessibility;
            case NOTIFICATIONS:
                return R.string.ForkApkRiskNotifications;
            case ADMIN:
                return R.string.ForkApkRiskAdmin;
            case OVERLAY:
                return R.string.ForkApkRiskOverlay;
            case INSTALL:
                return R.string.ForkApkRiskInstall;
            case CALLS:
                return R.string.ForkApkRiskCalls;
            default:
                return R.string.ForkApkRiskContacts;
        }
    }

    private static String describeSender(MessageObject message) {
        if (message == null || message.messageOwner == null) {
            return getString(R.string.ForkApkFromUnknown);
        }
        MessagesController controller = MessagesController.getInstance(message.currentAccount);
        long senderId = message.getFromChatId();
        long dialogId = message.getDialogId();
        TLRPC.User user = senderId > 0 ? controller.getUser(senderId) : null;
        TLRPC.Chat chat = DialogObject.isChatDialog(dialogId) ? controller.getChat(-dialogId) : null;
        boolean channel = chat != null && ChatObject.isChannel(chat) && !chat.megagroup;
        int members = chat != null ? chat.participants_count : 0;
        if (chat != null && chat.megagroup && members <= 0) {
            // the count of a supergroup is often not loaded; it is treated as a crowd
            members = Integer.MAX_VALUE;
        }
        boolean forwarded = message.messageOwner.fwd_from != null;
        ApkGuard.Sender sender = ApkGuard.sender(message.isOut(), forwarded,
                user != null && user.contact, channel, members);

        String name = ApkGuard.clean(user != null ? UserObject.getUserName(user) : null, NAME_LIMIT);
        String chatName = ApkGuard.clean(chat != null ? chat.title : null, NAME_LIMIT);
        String text;
        switch (sender) {
            case OWN:
                return getString(R.string.ForkApkFromSelf);
            case KNOWN:
                text = formatString(R.string.ForkApkFromContact, name);
                break;
            case STRANGER:
                text = name.isEmpty() ? getString(R.string.ForkApkFromUnknown) : formatString(R.string.ForkApkFromStranger, name);
                break;
            case CROWD:
                text = formatString(R.string.ForkApkFromCrowd, chatName.isEmpty() ? name : chatName);
                break;
            default:
                return getString(R.string.ForkApkFromForward);
        }
        return forwarded ? text + " " + getString(R.string.ForkApkForwarded) : text;
    }
}
