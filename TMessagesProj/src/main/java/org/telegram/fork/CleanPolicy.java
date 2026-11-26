package org.telegram.fork;

/** Which stickers and GIFs are covered until tapped while "clean content" is on. */
public final class CleanPolicy {

    /** A group with more members than this counts as a crowd, where acquaintance says little. */
    public static final int LARGE_GROUP = 50;

    private static final String KEY = "clean_content";

    private final KeyValue store;

    public CleanPolicy(KeyValue store) {
        this.store = store;
    }

    public boolean isOn() {
        return "1".equals(store.get(KEY));
    }

    public void setOn(boolean on) {
        store.put(KEY, on ? "1" : null);
    }

    /**
     * Own messages are never covered. Anything from a channel or a large group is, and elsewhere what comes from
     * someone who is not a contact.
     */
    public static boolean covers(boolean outgoing, boolean fromContact, boolean channel, int members) {
        return !outgoing && (channel || members > LARGE_GROUP || !fromContact);
    }
}
