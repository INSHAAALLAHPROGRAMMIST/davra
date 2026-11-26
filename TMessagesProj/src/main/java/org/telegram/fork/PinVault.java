package org.telegram.fork;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The fork's PIN: only a salted PBKDF2 hash is stored, and wrong guesses make the next try wait longer.
 * It keeps a person holding the unlocked phone out of the screens; it is no defence against someone who can
 * read or edit the app's private storage.
 */
public final class PinVault {

    public interface Clock {
        long now();
    }

    public enum Result {
        OK, WRONG, LOCKED
    }

    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 8;
    static final int FREE_ATTEMPTS = 5;
    static final long FIRST_DELAY_MS = 30_000L;
    static final long MAX_DELAY_MS = 60 * 60_000L;
    private static final int ITERATIONS = 60_000;

    private static final String KEY_SALT = "pin_salt";
    private static final String KEY_HASH = "pin_hash";
    private static final String KEY_FAILURES = "pin_failures";
    private static final String KEY_LOCKED_UNTIL = "pin_locked_until";

    private final KeyValue store;
    private final Clock clock;

    public PinVault(KeyValue store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public static boolean isAcceptable(String pin) {
        if (pin == null || pin.length() < MIN_LENGTH || pin.length() > MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < pin.length(); i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public boolean hasPin() {
        return store.get(KEY_HASH) != null && store.get(KEY_SALT) != null;
    }

    public void setPin(String pin) {
        if (!isAcceptable(pin)) {
            throw new IllegalArgumentException("PIN must be " + MIN_LENGTH + " to " + MAX_LENGTH + " digits");
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        store.put(KEY_SALT, toHex(salt));
        store.put(KEY_HASH, toHex(hash(pin, salt)));
        resetFailures();
    }

    /** How long the next attempt still has to wait, 0 if it may happen now. */
    public long lockedForMs() {
        long left = readLong(KEY_LOCKED_UNTIL) - clock.now();
        // a clock moved backwards must not lock the screen for longer than the longest delay
        return Math.max(0, Math.min(left, MAX_DELAY_MS));
    }

    public Result check(String pin) {
        if (!hasPin()) {
            return Result.WRONG;
        }
        if (lockedForMs() > 0) {
            return Result.LOCKED;
        }
        byte[] expected = fromHex(store.get(KEY_HASH));
        byte[] actual = hash(pin == null ? "" : pin, fromHex(store.get(KEY_SALT)));
        if (MessageDigest.isEqual(expected, actual)) {
            resetFailures();
            return Result.OK;
        }
        long failures = readLong(KEY_FAILURES) + 1;
        store.put(KEY_FAILURES, Long.toString(failures));
        if (failures >= FREE_ATTEMPTS) {
            int doublings = (int) Math.min(failures - FREE_ATTEMPTS, 20);
            long delay = Math.min(FIRST_DELAY_MS << doublings, MAX_DELAY_MS);
            store.put(KEY_LOCKED_UNTIL, Long.toString(clock.now() + delay));
        }
        return Result.WRONG;
    }

    public void clear() {
        store.put(KEY_HASH, null);
        store.put(KEY_SALT, null);
        resetFailures();
    }

    private void resetFailures() {
        store.put(KEY_FAILURES, null);
        store.put(KEY_LOCKED_UNTIL, null);
    }

    private long readLong(String key) {
        String value = store.get(key);
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static byte[] hash(String pin, byte[] salt) {
        // PBEKeySpec rejects an empty password
        PBEKeySpec spec = new PBEKeySpec((pin.isEmpty() ? " " : pin).toCharArray(), salt, ITERATIONS, 160);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return out.toString();
    }

    private static byte[] fromHex(String text) {
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
