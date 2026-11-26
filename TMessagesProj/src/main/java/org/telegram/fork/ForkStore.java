package org.telegram.fork;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/** {@link KeyValue} over the fork's own preferences file. */
public final class ForkStore implements KeyValue {

    private static volatile ForkStore instance;
    private final SharedPreferences preferences;

    private ForkStore(Context context) {
        preferences = context.getSharedPreferences("fork_config", Context.MODE_PRIVATE);
    }

    public static ForkStore get() {
        ForkStore local = instance;
        if (local == null) {
            synchronized (ForkStore.class) {
                local = instance;
                if (local == null) {
                    instance = local = new ForkStore(ApplicationLoader.applicationContext);
                }
            }
        }
        return local;
    }

    @Override
    public String get(String key) {
        return preferences.getString(key, null);
    }

    @Override
    public void put(String key, String value) {
        SharedPreferences.Editor editor = preferences.edit();
        if (value == null) {
            editor.remove(key);
        } else {
            editor.putString(key, value);
        }
        editor.commit();
    }
}
