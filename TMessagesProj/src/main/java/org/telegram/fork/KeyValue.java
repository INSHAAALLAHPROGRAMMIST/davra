package org.telegram.fork;

/** The little storage the fork's logic needs, so that the logic itself runs without Android. */
public interface KeyValue {
    /** @return the stored value, or null. */
    String get(String key);

    /** Stores the value durably before returning; null removes the key. */
    void put(String key, String value);
}
