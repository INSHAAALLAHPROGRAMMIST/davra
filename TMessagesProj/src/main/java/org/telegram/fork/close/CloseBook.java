package org.telegram.fork.close;

import org.telegram.fork.KeyValue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

/**
 * The few people one account wants to stay close to, what is new in what they show, and the owner's own diary
 * about them.
 * <p>
 * Only news is detected: something that appears. Nothing is reported when something disappears, and a value that
 * was seen before is not news when it comes back (as when the newest one is removed). Earlier values are never
 * stored, only fingerprints that are enough to recognise them, and the moment an unseen value was first noticed.
 */
public final class CloseBook {

    /** Wide enough for a large family and its friends, and still a list of people, not of targets. */
    public static final int MAX_PEOPLE = 50;
    public static final int MAX_TEXT = 200;
    private static final int MAX_NOTES = 500;
    private static final int MAX_PLANS = 50;
    private static final int MAX_PRINTS = 40;

    private static final long UNANSWERED_AFTER = 12 * 60 * 60;
    private static final int SILENT_AFTER_DAYS = 5;

    public static final int MOOD_NONE = -1;
    public static final int MOOD_GOOD = 0;
    public static final int MOOD_SO_SO = 1;
    public static final int MOOD_BAD = 2;

    public enum News { PHOTO, STORY, NAME, ABOUT, USERNAME, CHANNEL, MUSIC }

    /** The news that are told apart by a value rather than by a growing number. */
    private static final News[] VALUES = {News.NAME, News.ABOUT, News.USERNAME, News.CHANNEL, News.MUSIC};

    /** What a notification says: everything, only who has news, or only that there is news. */
    public enum Style { FULL, WHO, QUIET }

    /** What a person shows right now. Held in memory only. */
    public static final class Current {
        public int photoDate;
        public int storyMaxId;
        /** The date of the newest story, 0 when unknown. */
        public int storyDate;
        /**
         * The name the person gave themselves, null when it cannot be known: for a saved contact the server answers
         * with the name the owner saved.
         */
        public String name;
        /** When the name last changed, as far as the server says; else 0. */
        public int nameDate;
        public String about;
        public String username;
        public long channelId;
        public long musicId;
        public int birthDay;
        public int birthMonth;
    }

    /** One piece of news with the moment to show for it, in seconds. */
    public static final class Item {
        public final News news;
        public final long time;
        /** Not yet announced by a notification. */
        public final boolean untold;

        private Item(News news, long time, boolean untold) {
            this.news = news;
            this.time = time;
            this.untold = untold;
        }
    }

    public static final class Note {
        public final long time;
        public final int mood;
        public final String text;

        private Note(long time, int mood, String text) {
            this.time = time;
            this.mood = mood;
            this.text = text;
        }
    }

    /** Something to be reminded of from {@code day} (written as yyyymmdd) on. */
    public static final class Plan {
        public final int id;
        public final int day;
        public final String text;

        private Plan(int id, int day, String text) {
            this.id = id;
            this.day = day;
            this.text = text;
        }
    }

    private final KeyValue store;
    private final String prefix;

    public CloseBook(KeyValue store, long ownerId) {
        this.store = store;
        this.prefix = "close." + ownerId + ".";
    }

    private String key(long personId, String what) {
        return prefix + personId + "." + what;
    }

    public List<Long> people() {
        List<Long> people = new ArrayList<>();
        for (String id : split(store.get(prefix + "people"), ",")) {
            try {
                people.add(Long.parseLong(id));
            } catch (NumberFormatException ignored) {
            }
        }
        return people;
    }

    /** @return false when the list is full or the person is already in it. */
    public boolean add(long personId) {
        List<Long> people = people();
        if (personId <= 0 || people.size() >= MAX_PEOPLE || people.contains(personId)) {
            return false;
        }
        people.add(personId);
        savePeople(people);
        return true;
    }

    /** Removes the person together with everything stored about them. */
    public void remove(long personId) {
        List<Long> people = people();
        if (!people.remove(personId)) {
            return;
        }
        savePeople(people);
        store.put(key(personId, "base"), null);
        for (News news : News.values()) {
            store.put(key(personId, "seen." + news), null);
            store.put(key(personId, "noticed." + news), null);
            store.put(key(personId, "told." + news), null);
        }
        clearDiary(personId);
    }

    public void clearAll() {
        for (long person : people()) {
            remove(person);
        }
        store.put(prefix + "people", null);
        store.put(prefix + "notify", null);
        store.put(prefix + "style", null);
        store.put(prefix + "muted", null);
    }

    /** The choices for how often to look, in minutes. */
    public static final int[] PERIODS = {1, 2, 5, 10, 30, 60, 180};
    private static final int USUAL_PERIOD = 10;
    /** At most one question to the server in this long on average, however many people there are. */
    private static final long PER_PERSON_MS = 6000L;

    /** The chosen minutes between two looks at a person; one choice for the whole device. */
    public int period() {
        int chosen = parse(store.get("close.period"));
        for (int period : PERIODS) {
            if (period == chosen) {
                return chosen;
            }
        }
        return USUAL_PERIOD;
    }

    public void setPeriod(int minutes) {
        store.put("close.period", Integer.toString(minutes));
    }

    /**
     * The real time between two looks: the chosen one, stretched when so many people are watched (over all accounts)
     * that the server would be asked too often, as it limits and watches apps that ask a lot.
     */
    public static long pace(int minutes, int people) {
        return Math.max(minutes * 60_000L, people * PER_PERSON_MS);
    }

    /** Notifications about news, on until switched off. */
    public boolean notifies() {
        return !"0".equals(store.get(prefix + "notify"));
    }

    public void setNotifies(boolean on) {
        store.put(prefix + "notify", on ? null : "0");
    }

    /** Full until another one is chosen. */
    public Style style() {
        String chosen = store.get(prefix + "style");
        for (Style style : Style.values()) {
            if (style.name().equals(chosen)) {
                return style;
            }
        }
        return Style.FULL;
    }

    public void setStyle(Style style) {
        store.put(prefix + "style", style == Style.FULL ? null : style.name());
    }

    /** Whether news of this kind are worth a notification; all are until switched off. The screen shows them all. */
    public boolean announces(News news) {
        return !Arrays.asList(split(store.get(prefix + "muted"), ",")).contains(news.name());
    }

    public void setAnnounces(News news, boolean on) {
        List<String> muted = new ArrayList<>(Arrays.asList(split(store.get(prefix + "muted"), ",")));
        muted.remove(news.name());
        if (!on) {
            muted.add(news.name());
        }
        store.put(prefix + "muted", muted.isEmpty() ? null : join(muted, ","));
    }

    public void clearDiaries() {
        for (long person : people()) {
            clearDiary(person);
        }
    }

    private void clearDiary(long personId) {
        store.put(key(personId, "notes"), null);
        store.put(key(personId, "plans"), null);
    }

    private void savePeople(List<Long> people) {
        StringBuilder out = new StringBuilder();
        for (long person : people) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(person);
        }
        store.put(prefix + "people", out.length() == 0 ? null : out.toString());
    }

    /** What is new since the owner last marked this person as seen. The first look only remembers the state. */
    public EnumSet<News> news(long personId, Current current) {
        EnumSet<News> found = EnumSet.noneOf(News.class);
        if (current == null || !people().contains(personId)) {
            return found;
        }
        if (store.get(key(personId, "base")) == null) {
            markSeen(personId, current);
            return found;
        }
        // dates and story ids only grow, so an older one coming back is not new
        if (current.photoDate > number(personId, News.PHOTO)) {
            found.add(News.PHOTO);
        }
        if (current.storyMaxId > number(personId, News.STORY)) {
            found.add(News.STORY);
        }
        for (News news : VALUES) {
            String value = value(news, current);
            if (news == News.NAME) {
                if (value == null) {
                    // saved as a contact: what is known of the own name is dropped, to start afresh later
                    if (store.get(key(personId, "seen." + news)) != null) {
                        store.put(key(personId, "seen." + news), null);
                    }
                    continue;
                }
                if (prints(personId, news).isEmpty()) {
                    // everybody has a name, so the first one read is no news
                    rememberValue(personId, news, value);
                    continue;
                }
            }
            if (value != null && !prints(personId, news).contains(print(personId, news, value))) {
                found.add(news);
            }
        }
        return found;
    }

    /**
     * The news of a person with their moments. A photo and a story carry the date the server gives; for the rest it
     * is the moment this device first saw the new value.
     */
    public List<Item> items(long personId, Current current, long now) {
        List<Item> items = new ArrayList<>();
        for (News news : news(personId, current)) {
            String stamp = stamp(personId, news, current);
            String[] noticed = split(store.get(key(personId, "noticed." + news)), ":");
            long time = noticed.length == 2 && noticed[0].equals(stamp) ? parse(noticed[1]) : 0;
            if (time == 0) {
                int given = news == News.PHOTO ? current.photoDate : news == News.STORY ? current.storyDate
                        : news == News.NAME ? current.nameDate : 0;
                time = given > 0 ? given : now;
                store.put(key(personId, "noticed." + news), stamp + ":" + time);
            }
            items.add(new Item(news, time, !stamp.equals(store.get(key(personId, "told." + news)))));
        }
        return items;
    }

    /** Remembers that the present news were announced, so that no notification repeats them. */
    public void tell(long personId, Current current) {
        for (News news : news(personId, current)) {
            store.put(key(personId, "told." + news), stamp(personId, news, current));
        }
    }

    /** Tells one new value from another without keeping it. */
    private String stamp(long personId, News news, Current current) {
        switch (news) {
            case PHOTO:
                return Integer.toString(current.photoDate);
            case STORY:
                return Integer.toString(current.storyMaxId);
            default:
                return print(personId, news, value(news, current));
        }
    }

    public void markSeen(long personId, Current current) {
        if (current == null || !people().contains(personId)) {
            return;
        }
        for (News news : News.values()) {
            store.put(key(personId, "noticed." + news), null);
        }
        remember(personId, News.PHOTO, current.photoDate);
        remember(personId, News.STORY, current.storyMaxId);
        for (News news : VALUES) {
            String value = value(news, current);
            if (value != null) {
                rememberValue(personId, news, value);
            }
        }
        store.put(key(personId, "base"), "1");
    }

    private void rememberValue(long personId, News news, String value) {
        List<String> prints = prints(personId, news);
        String print = print(personId, news, value);
        prints.remove(print);
        prints.add(print);
        while (prints.size() > MAX_PRINTS) {
            prints.remove(0);
        }
        store.put(key(personId, "seen." + news), join(prints, ","));
    }

    private static String value(News news, Current current) {
        switch (news) {
            case NAME:
                return empty(current.name) ? null : current.name;
            case ABOUT:
                return empty(current.about) ? null : current.about;
            case USERNAME:
                return empty(current.username) ? null : current.username;
            case CHANNEL:
                return current.channelId == 0 ? null : Long.toString(current.channelId);
            case MUSIC:
                return current.musicId == 0 ? null : Long.toString(current.musicId);
            default:
                return null;
        }
    }

    private int number(long personId, News news) {
        return parse(store.get(key(personId, "seen." + news)));
    }

    private void remember(long personId, News news, int value) {
        if (value > number(personId, news)) {
            store.put(key(personId, "seen." + news), Integer.toString(value));
        }
    }

    private List<String> prints(long personId, News news) {
        return new ArrayList<>(Arrays.asList(split(store.get(key(personId, "seen." + news)), ",")));
    }

    private String print(long personId, News news, String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((prefix + personId + "." + news + "." + value).getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                out.append(Integer.toHexString((digest[i] & 0xff) | 0x100).substring(1));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Newest first. */
    public List<Note> notes(long personId) {
        List<Note> notes = new ArrayList<>();
        for (String line : split(store.get(key(personId, "notes")), "\n")) {
            String[] part = line.split("\\|", 3);
            if (part.length == 3) {
                try {
                    notes.add(new Note(Long.parseLong(part[0]), Integer.parseInt(part[1]), unescape(part[2])));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return notes;
    }

    /** @return false when there is neither a mood nor a text. */
    public boolean addNote(long personId, long time, int mood, String text) {
        String clean = clean(text);
        if (!people().contains(personId) || mood == MOOD_NONE && clean.isEmpty()) {
            return false;
        }
        List<Note> notes = notes(personId);
        // the time names the note, so it has to be unique
        for (int i = 0; i < notes.size(); i++) {
            if (notes.get(i).time == time) {
                time++;
                i = -1;
            }
        }
        notes.add(0, new Note(time, mood, clean));
        while (notes.size() > MAX_NOTES) {
            notes.remove(notes.size() - 1);
        }
        saveNotes(personId, notes);
        return true;
    }

    public void removeNote(long personId, long time) {
        List<Note> notes = notes(personId);
        for (int i = notes.size() - 1; i >= 0; i--) {
            if (notes.get(i).time == time) {
                notes.remove(i);
            }
        }
        saveNotes(personId, notes);
    }

    private void saveNotes(long personId, List<Note> notes) {
        StringBuilder out = new StringBuilder();
        for (Note note : notes) {
            out.append(note.time).append('|').append(note.mood).append('|').append(escape(note.text)).append('\n');
        }
        store.put(key(personId, "notes"), out.length() == 0 ? null : out.toString());
    }

    /** The last three moods the owner wrote down were all bad. */
    public boolean gloomy(long personId) {
        int bad = 0;
        for (Note note : notes(personId)) {
            if (note.mood == MOOD_NONE) {
                continue;
            }
            if (note.mood != MOOD_BAD) {
                return false;
            }
            if (++bad == 3) {
                return true;
            }
        }
        return false;
    }

    /** How often each mood was written down since {@code since}: good, so-so, bad. */
    public int[] moods(long personId, long since) {
        int[] count = new int[3];
        for (Note note : notes(personId)) {
            if (note.time >= since && note.mood >= MOOD_GOOD && note.mood <= MOOD_BAD) {
                count[note.mood]++;
            }
        }
        return count;
    }

    public List<Plan> plans(long personId) {
        List<Plan> plans = new ArrayList<>();
        for (String line : split(store.get(key(personId, "plans")), "\n")) {
            String[] part = line.split("\\|", 3);
            if (part.length == 3) {
                try {
                    plans.add(new Plan(Integer.parseInt(part[0]), Integer.parseInt(part[1]), unescape(part[2])));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return plans;
    }

    public boolean addPlan(long personId, int day, String text) {
        String clean = clean(text);
        List<Plan> plans = plans(personId);
        if (!people().contains(personId) || clean.isEmpty() || plans.size() >= MAX_PLANS) {
            return false;
        }
        int id = 1;
        for (Plan plan : plans) {
            id = Math.max(id, plan.id + 1);
        }
        int at = 0;
        while (at < plans.size() && plans.get(at).day <= day) {
            at++;
        }
        plans.add(at, new Plan(id, day, clean));
        savePlans(personId, plans);
        return true;
    }

    public void removePlan(long personId, int planId) {
        List<Plan> plans = plans(personId);
        for (int i = plans.size() - 1; i >= 0; i--) {
            if (plans.get(i).id == planId) {
                plans.remove(i);
            }
        }
        savePlans(personId, plans);
    }

    private void savePlans(long personId, List<Plan> plans) {
        StringBuilder out = new StringBuilder();
        for (Plan plan : plans) {
            out.append(plan.id).append('|').append(plan.day).append('|').append(escape(plan.text)).append('\n');
        }
        store.put(key(personId, "plans"), out.length() == 0 ? null : out.toString());
    }

    /** Plans whose day has come and which the owner has not removed yet. */
    public List<Plan> duePlans(long personId, int today) {
        List<Plan> due = new ArrayList<>();
        for (Plan plan : plans(personId)) {
            if (plan.day <= today) {
                due.add(plan);
            }
        }
        return due;
    }

    /** They wrote last and have waited half a day. Times in seconds. */
    public static boolean unanswered(boolean lastIsIncoming, long lastTime, long now) {
        return lastIsIncoming && lastTime > 0 && now - lastTime >= UNANSWERED_AFTER;
    }

    /** @return the days without any message, or 0 while that is not worth mentioning. */
    public static int silentDays(long lastTime, long now) {
        long days = lastTime <= 0 ? 0 : (now - lastTime) / (24 * 60 * 60);
        return days >= SILENT_AFTER_DAYS ? (int) days : 0;
    }

    /** Months count from 1. @return the days until the next birthday (0 today), or -1 without a birthday. */
    public static int daysUntilBirthday(int day, int month, int year, int todayMonth, int todayDay) {
        if (day < 1 || day > 31 || month < 1 || month > 12) {
            return -1;
        }
        GregorianCalendar today = date(year, todayMonth, todayDay);
        GregorianCalendar next = date(year, month, day);
        if (next.before(today)) {
            next = date(year + 1, month, day);
        }
        return (int) ((next.getTimeInMillis() - today.getTimeInMillis()) / (24L * 60 * 60 * 1000));
    }

    private static GregorianCalendar date(int year, int month, int day) {
        GregorianCalendar date = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        date.clear();
        // lenient: 29 February falls on 1 March in other years
        date.set(year, month - 1, day);
        date.getTimeInMillis();
        return date;
    }

    private static String clean(String text) {
        String clean = text == null ? "" : text.trim();
        return clean.length() > MAX_TEXT ? clean.substring(0, MAX_TEXT) : clean;
    }

    private static boolean empty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static int parse(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String[] split(String value, String by) {
        return value == null || value.isEmpty() ? new String[0] : value.split(by);
    }

    private static String join(List<String> parts, String with) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) {
                out.append(with);
            }
            out.append(part);
        }
        return out.toString();
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "");
    }

    private static String unescape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
