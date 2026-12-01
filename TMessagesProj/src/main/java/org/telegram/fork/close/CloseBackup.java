package org.telegram.fork.close;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * A password protected copy of what the owner wrote down about the close people: who they are, the notes, the
 * reminders and the dates. Nothing that was read from them is in it. Restoring only adds: what is already there
 * stays, and a birthday written down on this device is not replaced.
 */
public final class CloseBackup {

    public static final int MIN_PASSWORD = 6;

    private static final byte[] MAGIC = "FORKCLOSE1".getBytes(StandardCharsets.US_ASCII);
    private static final String HEADER = "close 1";
    private static final int SALT = 16;
    private static final int IV = 12;
    private static final int ROUNDS = 200_000;

    /** What a restore added. */
    public static final class Restored {
        public int people;
        public int entries;
        /** People left out because the list is full. */
        public int skipped;
    }

    private CloseBackup() {
    }

    public static String write(CloseBook book) {
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (long person : book.people()) {
            out.append("p\t").append(person).append('\n');
            for (CloseBook.Note note : book.notes(person)) {
                out.append("n\t").append(note.time).append('\t').append(note.mood).append('\t')
                        .append(escape(note.text)).append('\n');
            }
            for (CloseBook.Plan plan : book.plans(person)) {
                out.append("l\t").append(plan.day).append('\t').append(escape(plan.text)).append('\n');
            }
            for (CloseBook.Occasion o : book.occasions(person)) {
                out.append("o\t").append(o.birthday ? 1 : 0).append('\t').append(o.day).append('\t').append(o.month)
                        .append('\t').append(o.year).append('\t').append(escape(o.text)).append('\n');
            }
        }
        return out.toString();
    }

    /** @throws IllegalArgumentException when the text is not such a copy. */
    public static Restored read(CloseBook book, String text) {
        String[] lines = text.split("\n");
        if (lines.length == 0 || !HEADER.equals(lines[0])) {
            throw new IllegalArgumentException("not a copy of the close people");
        }
        Restored restored = new Restored();
        long person = 0;
        for (int i = 1; i < lines.length; i++) {
            String[] part = lines[i].split("\t", -1);
            try {
                if ("p".equals(part[0]) && part.length == 2) {
                    long id = Long.parseLong(part[1]);
                    person = 0;
                    if (book.people().contains(id)) {
                        person = id;
                    } else if (book.add(id)) {
                        person = id;
                        restored.people++;
                    } else {
                        restored.skipped++;
                    }
                } else if (person == 0) {
                    continue;
                } else if ("n".equals(part[0]) && part.length == 4) {
                    if (book.restoreNote(person, Long.parseLong(part[1]), Integer.parseInt(part[2]), unescape(part[3]))) {
                        restored.entries++;
                    }
                } else if ("l".equals(part[0]) && part.length == 3) {
                    int day = Integer.parseInt(part[1]);
                    String what = unescape(part[2]);
                    if (!hasPlan(book.plans(person), day, what) && book.addPlan(person, day, what)) {
                        restored.entries++;
                    }
                } else if ("o".equals(part[0]) && part.length == 6) {
                    boolean birthday = "1".equals(part[1]);
                    int day = Integer.parseInt(part[2]);
                    int month = Integer.parseInt(part[3]);
                    int year = Integer.parseInt(part[4]);
                    String what = unescape(part[5]);
                    if (hasOccasion(book.occasions(person), birthday, day, month, what)) {
                        continue;
                    }
                    if (birthday ? book.setBirthday(person, day, month, year)
                            : book.addOccasion(person, day, month, year, what)) {
                        restored.entries++;
                    }
                }
            } catch (NumberFormatException ignored) {
                // one damaged line does not lose the others
            }
        }
        return restored;
    }

    private static boolean hasPlan(List<CloseBook.Plan> plans, int day, String text) {
        for (CloseBook.Plan plan : plans) {
            if (plan.day == day && plan.text.equals(text)) {
                return true;
            }
        }
        return false;
    }

    /** There is only one birthday, whatever its day. */
    private static boolean hasOccasion(List<CloseBook.Occasion> all, boolean birthday, int day, int month, String text) {
        for (CloseBook.Occasion o : all) {
            if (birthday ? o.birthday : !o.birthday && o.day == day && o.month == month && o.text.equals(text)) {
                return true;
            }
        }
        return false;
    }

    public static byte[] seal(String text, char[] password) throws GeneralSecurityException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT];
        byte[] iv = new byte[IV];
        random.nextBytes(salt);
        random.nextBytes(iv);
        byte[] secret = cipher(Cipher.ENCRYPT_MODE, password, salt, iv)
                .doFinal(text.getBytes(StandardCharsets.UTF_8));
        byte[] out = Arrays.copyOf(MAGIC, MAGIC.length + SALT + IV + secret.length);
        System.arraycopy(salt, 0, out, MAGIC.length, SALT);
        System.arraycopy(iv, 0, out, MAGIC.length + SALT, IV);
        System.arraycopy(secret, 0, out, MAGIC.length + SALT + IV, secret.length);
        return out;
    }

    /**
     * @throws IllegalArgumentException when the data is not such a copy.
     * @throws GeneralSecurityException when the password is wrong or the data was changed.
     */
    public static String open(byte[] data, char[] password) throws GeneralSecurityException {
        int head = MAGIC.length + SALT + IV;
        if (data.length <= head || !Arrays.equals(MAGIC, Arrays.copyOf(data, MAGIC.length))) {
            throw new IllegalArgumentException("not a copy of the close people");
        }
        byte[] salt = Arrays.copyOfRange(data, MAGIC.length, MAGIC.length + SALT);
        byte[] iv = Arrays.copyOfRange(data, MAGIC.length + SALT, head);
        byte[] text = cipher(Cipher.DECRYPT_MODE, password, salt, iv).doFinal(data, head, data.length - head);
        return new String(text, StandardCharsets.UTF_8);
    }

    private static Cipher cipher(int mode, char[] password, byte[] salt, byte[] iv) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ROUNDS, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        spec.clearPassword();
        Arrays.fill(key, (byte) 0);
        return cipher;
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "").replace("\t", "\\t");
    }

    private static String unescape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
