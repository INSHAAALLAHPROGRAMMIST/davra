package org.telegram.fork;

/** Build-time choices of this app. Everything of its own lives in this package. */
public final class ForkConfig {

    /**
     * Gift offers and help links are not shown on the settings and profile pages. Premium behaves as in the official
     * app; it sits with Stars and Business behind one settings row. Receiving gifts and paid messages keeps working.
     */
    public static final boolean HIDE_UNUSED = true;

    /** Accounts that can be signed in at once. jni/tgnet/Defines.h must allow at least as many. */
    public static final int MAX_ACCOUNTS = 7;

    private ForkConfig() {
    }
}
