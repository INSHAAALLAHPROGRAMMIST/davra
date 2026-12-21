package org.telegram.fork;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;

/** The rules of the "APK shield": what is an installable file, whom it came from and what it asks for. */
public final class ApkGuard {

    public static final String MIME = "application/vnd.android.package-archive";

    private static final String KEY = "apk_shield";
    private static final int MARK_LIMIT = 2;

    private final KeyValue store;

    public ApkGuard(KeyValue store) {
        this.store = store;
    }

    /** On unless switched off. */
    public boolean isOn() {
        return !"off".equals(store.get(KEY));
    }

    public void setOn(boolean on) {
        store.put(KEY, on ? null : "off");
    }

    /**
     * Whether the file has to pass the shield before it is handed to the system. Both the types and the names are
     * looked at: the sender chooses the type, and a device may not know the extension.
     */
    public static boolean isApk(String[] types, String[] names) {
        for (String type : types) {
            if (MIME.equalsIgnoreCase(type)) {
                return true;
            }
        }
        for (String name : names) {
            if (name != null && clean(name, Integer.MAX_VALUE).toLowerCase(Locale.ROOT).endsWith(".apk")) {
                return true;
            }
        }
        return false;
    }

    /** Where the file came from, as far as this phone can tell. */
    public enum Sender {
        /** Sent by the user and not forwarded from anyone. */
        OWN,
        /** A contact, in a private chat or a small group. A taken-over account looks the same. */
        KNOWN,
        STRANGER,
        /** A channel or a large group. */
        CROWD,
        UNKNOWN
    }

    public static Sender sender(boolean outgoing, boolean forwarded, boolean fromContact, boolean channel, int members) {
        if (outgoing) {
            // a forwarded file is somebody else's, even in Saved Messages
            return forwarded ? Sender.UNKNOWN : Sender.OWN;
        }
        if (channel || members > CleanPolicy.LARGE_GROUP) {
            return Sender.CROWD;
        }
        return fromContact ? Sender.KNOWN : Sender.STRANGER;
    }

    /** What an application could do once installed, the most dangerous first. */
    public enum Risk {
        SMS,
        ACCESSIBILITY,
        NOTIFICATIONS,
        ADMIN,
        OVERLAY,
        INSTALL,
        CALLS,
        CONTACTS
    }

    /**
     * @param permissions the permissions the application asks for
     * @param guards      the permissions its services and receivers are declared with: accessibility, device
     *                    administrator and notification access arrive this way
     */
    public static EnumSet<Risk> risks(Collection<String> permissions, Collection<String> guards) {
        EnumSet<Risk> risks = EnumSet.noneOf(Risk.class);
        for (String permission : permissions) {
            add(risks, permission);
        }
        for (String permission : guards) {
            add(risks, permission);
        }
        return risks;
    }

    private static void add(EnumSet<Risk> risks, String permission) {
        if (permission == null || !permission.startsWith("android.permission.")) {
            return;
        }
        switch (permission.substring("android.permission.".length())) {
            case "READ_SMS":
            case "RECEIVE_SMS":
            case "RECEIVE_MMS":
            case "RECEIVE_WAP_PUSH":
            case "SEND_SMS":
                risks.add(Risk.SMS);
                break;
            case "BIND_ACCESSIBILITY_SERVICE":
                risks.add(Risk.ACCESSIBILITY);
                break;
            case "BIND_NOTIFICATION_LISTENER_SERVICE":
                risks.add(Risk.NOTIFICATIONS);
                break;
            case "BIND_DEVICE_ADMIN":
                risks.add(Risk.ADMIN);
                break;
            case "SYSTEM_ALERT_WINDOW":
                risks.add(Risk.OVERLAY);
                break;
            case "REQUEST_INSTALL_PACKAGES":
                risks.add(Risk.INSTALL);
                break;
            case "CALL_PHONE":
            case "ANSWER_PHONE_CALLS":
            case "PROCESS_OUTGOING_CALLS":
            case "READ_CALL_LOG":
            case "WRITE_CALL_LOG":
            case "READ_PHONE_STATE":
            case "READ_PHONE_NUMBERS":
                risks.add(Risk.CALLS);
                break;
            case "READ_CONTACTS":
            case "WRITE_CONTACTS":
                risks.add(Risk.CONTACTS);
                break;
            default:
                break;
        }
    }

    /**
     * A name from an untrusted file as it may be shown: without the invisible characters that reorder or hide text
     * (a right-to-left override makes "gpj.apk" read as "kpa.jpg"), on one line and not longer than the limit.
     */
    public static String clean(String text, int limit) {
        if (text == null) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        int marks = 0;
        boolean blank = false;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            if (type == Character.FORMAT || type == Character.PRIVATE_USE || type == Character.UNASSIGNED) {
                continue;
            }
            // marks stacked on one letter spill over the neighbouring lines
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK) {
                if (++marks > MARK_LIMIT) {
                    continue;
                }
            } else {
                marks = 0;
            }
            // a long run of blanks would push the real extension out of sight
            if (Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c) || isBlankLetter(c)) {
                if (blank) {
                    continue;
                }
                blank = true;
                c = ' ';
            } else {
                blank = false;
            }
            result.appendCodePoint(c);
        }
        String value = result.toString().trim();
        if (value.length() <= limit) {
            return value;
        }
        // the end is kept: it holds the extension
        int head = limit / 2;
        int tail = value.length() - (limit - head - 1);
        // a character of two halves is not cut in the middle
        if (head > 0 && Character.isHighSurrogate(value.charAt(head - 1))) {
            head--;
        }
        if (tail < value.length() && Character.isLowSurrogate(value.charAt(tail))) {
            tail++;
        }
        return value.substring(0, head) + "…" + value.substring(tail);
    }

    /** Characters that are letters or symbols to Unicode and empty space on the screen. */
    private static boolean isBlankLetter(int c) {
        return c == 0x115F || c == 0x1160 || c == 0x3164 || c == 0xFFA0 || c == 0x2800;
    }

    /** The first of the names that has something to show, cleaned; the most trustworthy comes first. */
    public static String displayName(int limit, String... names) {
        for (String name : names) {
            String shown = clean(name, limit);
            if (!shown.isEmpty()) {
                return shown;
            }
        }
        return "";
    }
}
