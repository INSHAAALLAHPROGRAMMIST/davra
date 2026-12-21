import org.telegram.fork.AccountBook;
import org.telegram.fork.AccountOrder;
import org.telegram.fork.ApkGuard;
import org.telegram.fork.CleanPolicy;
import org.telegram.fork.KeyValue;
import org.telegram.fork.PinVault;
import org.telegram.fork.UzbekLetters;
import org.telegram.fork.close.CloseBackup;
import org.telegram.fork.close.CloseBook;

import org.telegram.fork.tools.AlbumPaging;
import org.telegram.fork.tools.ExportText;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Checks the fork's Android-free logic with a plain JDK. */
public class ForkLogicTest {

    private static final class Memory implements KeyValue {
        final Map<String, String> map = new HashMap<>();

        @Override
        public String get(String key) {
            return map.get(key);
        }

        @Override
        public void put(String key, String value) {
            if (value == null) {
                map.remove(key);
            } else {
                map.put(key, value);
            }
        }
    }

    private static int checks;

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    public static void main(String[] args) {
        pin();
        accounts();
        uzbekLetters();
        closeNews();
        closeDiary();
        closeDates();
        closeBackup();
        albumPaging();
        exportText();
        accountOrder();
        cleanContent();
        apkShield();
        System.out.println("fork logic: " + checks + " checks passed");
    }

    private static void pin() {
        Memory store = new Memory();
        long[] now = {1_000_000L};
        PinVault vault = new PinVault(store, () -> now[0]);
        check(!vault.hasPin(), "no PIN at first");
        check(!PinVault.isAcceptable("123"), "too short");
        check(!PinVault.isAcceptable("123456789"), "too long");
        check(!PinVault.isAcceptable("12a4"), "digits only");
        vault.setPin("4821");
        check(vault.hasPin(), "PIN stored");
        check(!store.map.values().contains("4821"), "PIN is not stored in clear text");
        check(vault.check("4821") == PinVault.Result.OK, "right PIN");
        for (int i = 0; i < 4; i++) {
            check(vault.check("0000") == PinVault.Result.WRONG, "wrong PIN " + i);
        }
        check(vault.lockedForMs() == 0, "four misses do not lock");
        check(vault.check("0000") == PinVault.Result.WRONG, "fifth miss");
        check(vault.lockedForMs() == 30_000L, "fifth miss locks for 30 s");
        check(vault.check("4821") == PinVault.Result.LOCKED, "locked even for the right PIN");
        check(new PinVault(store, () -> now[0]).lockedForMs() == 30_000L, "the lock survives a restart");
        now[0] += 30_000L;
        check(vault.check("0000") == PinVault.Result.WRONG, "sixth miss");
        check(vault.lockedForMs() == 60_000L, "the delay doubles");
        now[0] -= 10L * 24 * 60 * 60 * 1000;
        check(vault.lockedForMs() == 60 * 60_000L, "a clock set back waits at most an hour");
        now[0] += 20L * 24 * 60 * 60 * 1000;
        check(vault.check("4821") == PinVault.Result.OK, "right PIN after waiting");
        check(vault.check("0000") == PinVault.Result.WRONG && vault.lockedForMs() == 0, "success resets the count");
        vault.clear();
        check(!vault.hasPin() && vault.check("4821") == PinVault.Result.WRONG, "cleared");
    }

    private static void accounts() {
        Memory store = new Memory();
        AccountBook book = new AccountBook(store);
        List<Long> signedIn = Arrays.asList(10L, 20L, 30L);
        check(book.createGroup("   ") == null, "empty name refused");
        AccountBook.Group work = book.createGroup("  Ish \t akkauntlari\n");
        check(work.name().equals("Ish akkauntlari"), "name cleaned");
        AccountBook.Group home = book.createGroup("Uy");
        check(home.id != work.id, "ids differ");
        check(book.assign(10L, work.id, signedIn) && book.assign(20L, work.id, signedIn), "assigned");
        check(!book.assign(30L, 999, signedIn), "unknown group refused");
        check(book.sortKey(10L) < book.sortKey(30L), "ungrouped accounts come last");

        check(book.setGroupHidden(work.id, true, signedIn), "group hidden");
        check(book.isHidden(10L) && book.isHidden(20L) && !book.isHidden(30L), "members hidden");
        check(!book.setAccountHidden(30L, true, signedIn), "the last visible account stays");
        check(!book.isHidden(30L), "refusal changes nothing");
        check(!book.assign(30L, work.id, signedIn), "moving the last visible one into a hidden group is refused");
        check(book.groupOf(30L) == 0, "refused move changes nothing");

        AccountBook reloaded = new AccountBook(store);
        check(reloaded.isHidden(10L) && reloaded.group(work.id).hidden(), "hidden state persists");
        check(reloaded.group(work.id).name().equals("Ish akkauntlari"), "name persists");
        check(reloaded.createGroup("Yangi").id > home.id, "ids are not reused");

        reloaded.deleteGroup(work.id);
        check(reloaded.isHidden(10L) && reloaded.isHidden(20L), "deleting a hidden group reveals nothing");
        check(reloaded.groupOf(10L) == 0, "members are ungrouped");
        reloaded.forget(10L);
        check(!reloaded.isHidden(10L), "a signed-out account leaves no trace");
        check(!new AccountBook(store).isHidden(10L), "forgetting persists");
    }

    private static void letters(String from, String to) {
        String got = UzbekLetters.convert(from);
        check(got.equals(to), from + " gave " + got + ", expected " + to);
    }

    private static void uzbekLetters() {
        letters("O‘zbekcha so‘z", "Özbekça söz");
        letters("Oʻchirish, o'qing, g’alaba", "Öçiriş, öqing, ğalaba");
        letters("SHAHAR CHOY G‘OYA", "ŞAHAR ÇOY ĞOYA");
        letters("Bo‘sh bog‘ tog' ", "Böş boğ toğ ");
        letters("Is’hoq ma’lumot e'lon", "Is’hoq ma’lumot e'lon");
        letters("‘Video’ va 'Foto' ochildi", "‘Video’ va 'Foto' oçildi");
        letters("%1$sga %1$sh yuborish", "%1$sga %1$sh yuboriş");
        letters("<b>chat</b> https://telegram.org/faq_sharh @chat_bot", "<b>çat</b> https://telegram.org/faq_sharh @chat_bot");
        letters("[shartlar](https://x.uz/shart) shu.com/ch", "[şartlar](https://x.uz/shart) shu.com/ch");
        letters("un1 xabarni o‘chirdi", "un1 xabarni öçirdi");
        letters("Chromeda ChatGPT Apple Watch", "Chromeda ChatGPT Apple Watch");
        Map<String, String> pack = new HashMap<>();
        pack.put("Title", "Chiqish");
        pack.put("formatterDay", "sh ch");
        UzbekLetters.apply("ru", pack);
        check(pack.get("Title").equals("Chiqish"), "other languages are left alone");
        UzbekLetters.apply("uz-beta", pack);
        check(pack.get("Title").equals("Çiqiş") && pack.get("formatterDay").equals("sh ch"), "patterns are left alone");
    }

    private static CloseBook.Current shows(int photo, int story, String about, long music) {
        CloseBook.Current current = new CloseBook.Current();
        current.photoDate = photo;
        current.storyMaxId = story;
        current.about = about;
        current.musicId = music;
        return current;
    }

    private static CloseBook.Current named(String name, int date) {
        CloseBook.Current current = new CloseBook.Current();
        current.name = name;
        current.nameDate = date;
        return current;
    }

    private static void closeNews() {
        Memory store = new Memory();
        CloseBook book = new CloseBook(store, 10L);
        for (long i = 1; i <= CloseBook.MAX_PEOPLE; i++) {
            check(book.add(i), "added " + i);
        }
        check(!book.add(99L) && !book.add(1L), "the limit holds, none twice");
        check(book.news(99L, shows(1, 1, "x", 1)).isEmpty(), "strangers have no news");

        check(book.news(1L, shows(100, 5, "birinchi bio", 7)).isEmpty(), "the first look is the baseline");
        check(book.news(1L, shows(100, 5, "birinchi bio", 7)).isEmpty(), "nothing changed");
        CloseBook.Current changed = shows(200, 6, "ikkinchi bio", 8);
        check(book.news(1L, changed).equals(EnumSet.of(CloseBook.News.PHOTO, CloseBook.News.STORY,
                CloseBook.News.ABOUT, CloseBook.News.MUSIC)), "new things are reported");
        check(book.news(1L, changed).size() == 4, "news stays until marked as seen");
        book.markSeen(1L, changed);
        check(book.news(1L, changed).isEmpty(), "seen");
        check(book.news(1L, shows(0, 0, "", 0)).isEmpty(), "removing is never reported");
        check(book.news(1L, shows(100, 5, "birinchi bio", 7)).isEmpty(), "an older value coming back is not news");
        check(!store.map.values().toString().contains("bio"), "no earlier text is stored");

        CloseBook.Current later = shows(300, 9, "uchinchi bio", 8);
        later.storyDate = 250;
        List<CloseBook.Item> items = book.items(1L, later, 1000);
        check(items.size() == 3, "photo, story and bio, got " + items.size());
        check(items.get(0).news == CloseBook.News.PHOTO && items.get(0).time == 300, "a photo has its own date");
        check(items.get(1).news == CloseBook.News.STORY && items.get(1).time == 250, "so has a story");
        check(items.get(2).news == CloseBook.News.ABOUT && items.get(2).time == 1000, "a bio: when it was noticed");
        check(items.get(0).untold && items.get(2).untold, "not announced yet");
        check(book.items(1L, later, 2000).get(2).time == 1000, "the moment stays");
        book.tell(1L, later);
        check(!book.items(1L, later, 2000).get(2).untold, "announced once");
        later.about = "to'rtinchi bio";
        List<CloseBook.Item> again = book.items(1L, later, 3000);
        check(again.get(2).untold && again.get(2).time == 3000, "a newer value is news again");
        check(!again.get(0).untold, "the photo was already announced");
        check(!store.map.values().toString().contains("bio"), "moments and announcements keep no text");
        book.markSeen(1L, later);
        check(book.items(1L, later, 4000).isEmpty(), "seen news have no moments");

        check(book.notifies() && book.style() == CloseBook.Style.FULL, "notifications are on and full at first");
        book.setNotifies(false);
        book.setStyle(CloseBook.Style.WHO);
        check(!new CloseBook(store, 10L).notifies() && new CloseBook(store, 10L).style() == CloseBook.Style.WHO, "chosen");
        book.setNotifies(true);
        book.setStyle(CloseBook.Style.QUIET);
        check(book.style() == CloseBook.Style.QUIET, "chosen again");
        book.setStyle(CloseBook.Style.FULL);
        check(book.announces(CloseBook.News.NAME) && book.announces(CloseBook.News.MUSIC), "all kinds at first");
        book.setAnnounces(CloseBook.News.MUSIC, false);
        book.setAnnounces(CloseBook.News.ABOUT, false);
        book.setAnnounces(CloseBook.News.ABOUT, false);
        check(!new CloseBook(store, 10L).announces(CloseBook.News.MUSIC) && !book.announces(CloseBook.News.ABOUT), "muted");
        check(book.announces(CloseBook.News.NAME), "the others stay");
        book.setAnnounces(CloseBook.News.ABOUT, true);
        check(book.announces(CloseBook.News.ABOUT) && !book.announces(CloseBook.News.MUSIC), "one back");
        book.setAnnounces(CloseBook.News.MUSIC, true);

        check(book.period() == 10, "ten minutes at first");
        book.setPeriod(1);
        check(new CloseBook(store, 11L).period() == 1, "one choice for all accounts");
        book.setPeriod(7);
        check(book.period() == 10, "only the offered choices");
        check(CloseBook.pace(1, 3) == 60_000L, "few people: as chosen");
        check(CloseBook.pace(1, 50) == 300_000L, "many people stretch it");
        check(CloseBook.pace(30, 50) == 1_800_000L, "a long one stays");

        check(book.news(3L, named(null, 0)).isEmpty(), "baseline without a name");
        check(book.news(3L, named("Ali Valiyev", 0)).isEmpty(), "the first name read is no news");
        CloseBook.Current renamed = named("Alisher Valiyev", 700);
        check(book.news(3L, renamed).equals(EnumSet.of(CloseBook.News.NAME)), "a new name is news");
        check(book.items(3L, renamed, 5000).get(0).time == 700, "with the server's date");
        check(!store.map.values().toString().contains("Ali"), "no name is stored");
        book.markSeen(3L, renamed);
        check(book.news(3L, named("Ali Valiyev", 0)).isEmpty(), "an earlier name is no news");
        check(book.news(3L, named(null, 0)).isEmpty(), "saved as a contact");
        check(book.news(3L, named("Boshqa Ism", 0)).isEmpty(), "known afresh after that");

        book.news(2L, shows(0, 0, null, 0));
        check(book.news(2L, shows(0, 0, "yangi", 0)).equals(EnumSet.of(CloseBook.News.ABOUT)), "added later is news");

        check(new CloseBook(store, 11L).people().isEmpty(), "lists are per account");
        check(CloseBook.unanswered(true, 1000, 1000 + 12 * 3600), "unanswered after half a day");
        check(!CloseBook.unanswered(false, 1000, 999_999) && !CloseBook.unanswered(true, 1000, 2000), "else not");
        check(CloseBook.silentDays(1000, 1000 + 6 * 86400) == 6 && CloseBook.silentDays(1000, 1000 + 86400) == 0, "silence");
        check(CloseBook.daysUntilBirthday(26, 11, 2026, 11, 26) == 0, "birthday today");
        check(CloseBook.daysUntilBirthday(2, 1, 2026, 12, 30) == 3, "birthday over the new year");
        check(CloseBook.daysUntilBirthday(0, 0, 2026, 1, 1) == -1, "no birthday");
    }

    private static void closeDiary() {
        Memory store = new Memory();
        CloseBook book = new CloseBook(store, 10L);
        book.add(1L);
        check(!book.addNote(1L, 5, CloseBook.MOOD_NONE, "  "), "an empty note is refused");
        check(book.addNote(1L, 5, CloseBook.MOOD_BAD, "a|b\\c\nd"), "note added");
        check(book.addNote(1L, 5, CloseBook.MOOD_BAD, ""), "same second");
        check(book.notes(1L).size() == 2 && book.notes(1L).get(1).text.equals("a|b\\c\nd"), "text survives");
        check(book.notes(1L).get(0).time != book.notes(1L).get(1).time, "times are unique");
        check(!book.gloomy(1L), "two bad ones are not three");
        book.addNote(1L, 20, CloseBook.MOOD_NONE, "faqat qayd");
        book.addNote(1L, 30, CloseBook.MOOD_BAD, "");
        check(book.gloomy(1L), "three bad moods, a bare note does not count");
        check(book.moods(1L, 10)[CloseBook.MOOD_BAD] == 1, "counted since a time");
        book.addNote(1L, 40, CloseBook.MOOD_GOOD, "");
        check(!book.gloomy(1L), "a good mood ends it");
        book.removeNote(1L, 40);
        check(book.gloomy(1L), "removed");

        book.addPlan(1L, 20261201, "imtihon");
        book.addPlan(1L, 20261120, "safar");
        check(book.plans(1L).get(0).text.equals("safar"), "plans are ordered by day");
        check(book.duePlans(1L, 20261126).size() == 1, "only the day that has come");
        book.removePlan(1L, book.duePlans(1L, 20261126).get(0).id);
        check(book.plans(1L).size() == 1, "plan removed");

        book.clearDiaries();
        check(book.notes(1L).isEmpty() && book.plans(1L).isEmpty() && book.people().size() == 1, "diary cleared");
        book.addNote(1L, 50, CloseBook.MOOD_GOOD, "");
        book.news(1L, shows(1, 1, "x", 1));
        book.remove(1L);
        check(store.map.isEmpty(), "removing a person leaves nothing behind");
    }

    private static void closeDates() {
        Memory store = new Memory();
        CloseBook book = new CloseBook(store, 10L);
        book.add(1L);
        check(CloseBook.isDate(29, 2, 0) && CloseBook.isDate(29, 2, 2024) && !CloseBook.isDate(29, 2, 2023), "leap day");
        check(!CloseBook.isDate(31, 4, 0) && !CloseBook.isDate(0, 1, 0) && !CloseBook.isDate(1, 13, 0), "no such day");
        check(!CloseBook.isDate(1, 1, 1800), "no such year");
        check(!book.setBirthday(2L, 1, 1, 0), "only for the people in the list");
        check(!book.addOccasion(1L, 1, 1, 0, "  "), "a date needs a name");

        CloseBook.Current shows = new CloseBook.Current();
        shows.birthDay = 5;
        shows.birthMonth = 12;
        List<CloseBook.Coming> coming = book.coming(1L, shows, 20261202, 7);
        check(coming.size() == 1 && coming.get(0).days == 3 && coming.get(0).date == 20261205, "their own birthday");
        check(coming.get(0).years == 0, "no year, no age");

        check(book.setBirthday(1L, 4, 12, 1990), "written down");
        check(book.setBirthday(1L, 3, 12, 1996), "replaced");
        check(book.addOccasion(1L, 2, 12, 2020, "to|y\tkuni"), "another date");
        check(book.occasions(1L).size() == 2 && book.occasions(1L).get(0).birthday, "the birthday comes first");
        coming = book.coming(1L, shows, 20261202, 7);
        check(coming.size() == 2, "the written one stands in place of the shown one, got " + coming.size());
        check(!coming.get(0).birthday && coming.get(0).days == 0 && coming.get(0).years == 6, "today, six years");
        check(coming.get(0).text.equals("to|y\tkuni"), "text survives");
        check(coming.get(1).birthday && coming.get(1).days == 1 && coming.get(1).years == 30, "tomorrow, thirty");
        check(book.coming(1L, null, 20261228, 7).isEmpty(), "far away");
        check(book.coming(1L, null, 20261130, 7).get(0).days == 2, "known without reading the person");

        // reminders: 7, 3, 1 days before and on the day, each once
        Memory other = new Memory();
        CloseBook reminding = new CloseBook(other, 10L);
        reminding.add(1L);
        reminding.setBirthday(1L, 5, 1, 0);
        check(reminding.reminders(1L, null, 20261225).isEmpty(), "eleven days: too early");
        List<CloseBook.Coming> due = reminding.reminders(1L, null, 20261229);
        check(due.size() == 1 && due.get(0).days == 7 && due.get(0).date == 20270105, "a week before, over new year");
        reminding.reminded(1L, due.get(0));
        check(reminding.reminders(1L, null, 20261229).isEmpty(), "told once");
        check(reminding.reminders(1L, null, 20261231).isEmpty(), "five days: still the same stage");
        due = reminding.reminders(1L, null, 20270103);
        check(due.size() == 1 && due.get(0).days == 2, "the three day stage, reached a day late");
        reminding.reminded(1L, due.get(0));
        due = reminding.reminders(1L, null, 20270105);
        check(due.size() == 1 && due.get(0).days == 0, "the day itself");
        reminding.reminded(1L, due.get(0));
        check(reminding.reminders(1L, null, 20270105).isEmpty(), "and no more");
        check(reminding.reminders(1L, null, 20271229).size() == 1, "next year again");

        reminding.setRemindsOn(7, false);
        check(!reminding.remindsOn(7) && reminding.remindsOn(3), "one stage off");
        check(reminding.reminders(1L, null, 20271229).isEmpty() && reminding.reminders(1L, null, 20280102).size() == 1,
                "it starts three days before");
        for (int days : CloseBook.REMIND_DAYS) {
            reminding.setRemindsOn(days, false);
        }
        check(!reminding.remindsDates() && reminding.reminders(1L, null, 20280105).isEmpty(), "all off");

        check(reminding.digestDue(20261202), "the first summary");
        reminding.digested(20261202);
        check(!reminding.digestDue(20261208) && reminding.digestDue(20261209), "a week later");
        reminding.setDigests(false);
        check(!reminding.digestDue(20261230), "switched off");

        book.removeOccasion(1L, book.occasions(1L).get(0).id);
        check(book.occasions(1L).size() == 1 && book.coming(1L, shows, 20261202, 7).size() == 2, "the shown one is back");
        book.clearDiaries();
        check(book.occasions(1L).isEmpty(), "a PIN reset takes the dates too");
        book.setBirthday(1L, 1, 1, 0);
        book.reminded(1L, book.coming(1L, null, 20261231, 7).get(0));
        book.remove(1L);
        check(store.map.isEmpty(), "nothing is left behind");
        reminding.clearAll();
        check(other.map.isEmpty(), "signing out removes the settings too");
    }

    private static void closeBackup() {
        CloseBook from = new CloseBook(new Memory(), 10L);
        from.add(1L);
        from.add(2L);
        from.addNote(1L, 100, CloseBook.MOOD_GOOD, "bir\tikki\nuch \\ to'rt|besh");
        from.addNote(1L, 200, CloseBook.MOOD_NONE, "oxirgi");
        from.addPlan(1L, 20261210, "qo'ng'iroq");
        from.setBirthday(1L, 4, 5, 1990);
        from.addOccasion(1L, 8, 3, 0, "bayram");
        String text = CloseBackup.write(from);

        CloseBook to = new CloseBook(new Memory(), 11L);
        to.add(2L);
        to.add(1L);
        to.addNote(1L, 150, CloseBook.MOOD_BAD, "shu yerdagi");
        to.setBirthday(1L, 1, 1, 0);
        CloseBackup.Restored restored = CloseBackup.read(to, text);
        check(restored.people == 0 && restored.skipped == 0 && restored.entries == 4, "added, got " + restored.entries);
        check(to.notes(1L).size() == 3 && to.notes(1L).get(0).time == 200 && to.notes(1L).get(2).time == 100,
                "notes merge, newest first");
        check(to.notes(1L).get(2).text.equals("bir\tikki\nuch \\ to'rt|besh"), "text survives the copy");
        check(to.occasions(1L).get(0).day == 1, "the birthday written here stays");
        check(CloseBackup.read(to, text).entries == 0, "twice adds nothing");

        CloseBook empty = new CloseBook(new Memory(), 12L);
        check(CloseBackup.read(empty, text).people == 2 && empty.occasions(1L).size() == 2, "into an empty list");
        CloseBook full = new CloseBook(new Memory(), 13L);
        for (long i = 100; i < 100 + CloseBook.MAX_PEOPLE; i++) {
            full.add(i);
        }
        check(CloseBackup.read(full, text).skipped == 2, "no room");
        boolean refused = false;
        try {
            CloseBackup.read(empty, "boshqa narsa");
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check(refused, "a strange text is refused");

        try {
            byte[] sealed = CloseBackup.seal(text, "maxfiy-123".toCharArray());
            check(!new String(sealed, "ISO-8859-1").contains("bayram"), "nothing readable inside");
            check(CloseBackup.open(sealed, "maxfiy-123".toCharArray()).equals(text), "opened");
            boolean wrong = false;
            try {
                CloseBackup.open(sealed, "boshqasi".toCharArray());
            } catch (java.security.GeneralSecurityException e) {
                wrong = true;
            }
            check(wrong, "a wrong password");
            sealed[sealed.length - 1] ^= 1;
            boolean changed = false;
            try {
                CloseBackup.open(sealed, "maxfiy-123".toCharArray());
            } catch (java.security.GeneralSecurityException e) {
                changed = true;
            }
            check(changed, "a changed file");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void albumPaging() {
        AlbumPaging paging = new AlbumPaging(Arrays.asList(-1L, -2L));
        check(paging.next().equals(Arrays.asList(-1L, -2L)), "all are asked first");
        check(paging.frontier() == Integer.MAX_VALUE, "nothing may be shown yet");
        paging.page(-1L, 500, 50, false);
        check(paging.frontier() == Integer.MAX_VALUE, "one is still unknown");
        paging.page(-2L, 300, 30, false);
        check(paging.frontier() == 500, "older than this must wait");
        check(paging.next().equals(Arrays.asList(-1L)) && paging.offsetId(-1L) == 50, "the one holding back");
        paging.page(-1L, 100, 10, false);
        check(paging.frontier() == 300 && paging.next().equals(Arrays.asList(-2L)), "the other now");
        paging.page(-2L, 0, 0, true);
        check(paging.frontier() == 100, "only the first still has more");
        paging.page(-1L, 50, 5, true);
        check(paging.frontier() == 0 && paging.next().isEmpty(), "everything is read");
    }

    private static void exportText() {
        check(ExportText.csv("a", "b,c", "d\"e", "f\ng").equals("a,\"b,c\",\"d\"\"e\",\"f\ng\""), "csv");
        check(ExportText.csv("=1+1", "+998901234567", "@x").equals("'=1+1,+998901234567,'@x"), "no formulas");
        check(ExportText.fileName("Ali / Vali: *?", 7L).equals("Ali _ Vali_ __ 7"), "name, got "
                + ExportText.fileName("Ali / Vali: *?", 7L));
        check(ExportText.fileName("", -100L).equals("chat -100"), "no name");
        check(ExportText.fileName("..", 1L).equals("chat 1"), "no dots only");
        check(ExportText.waitSeconds("TAKEOUT_INIT_DELAY_86400") == 86400, "delay");
        check(ExportText.waitSeconds("FLOOD_WAIT_3") == 0 && ExportText.waitSeconds(null) == 0, "other errors");
        check(!ExportText.keeps(true, 0, false) && !ExportText.keeps(false, 60, false)
                && !ExportText.keeps(false, 0, true), "protected and self destructing ones are left out");
        check(ExportText.keeps(false, 0, false), "an ordinary one");
    }

    private static void accountOrder() {
        Memory store = new Memory();
        AccountOrder order = new AccountOrder(store);
        check(!order.isSet() && order.position(1L) == Integer.MAX_VALUE, "no order at first");
        // 20 is hidden: it holds its place
        check(order.arrange(Arrays.asList(10L, 20L, 30L, 40L), Arrays.asList(40L, 10L, 30L)), "arranged");
        check(order.ids().equals(Arrays.asList(40L, 20L, 10L, 30L)), "hidden stays second, got " + order.ids());
        check(new AccountOrder(store).position(10L) == 2, "persists");
        check(!order.arrange(Arrays.asList(10L, 20L), Arrays.asList(10L, 10L)), "no account twice");
        check(!order.arrange(Arrays.asList(10L, 20L), Arrays.asList(99L)), "no stranger");
        check(order.position(40L) == 0, "refusals change nothing");
        order.forget(40L);
        check(order.ids().equals(Arrays.asList(20L, 10L, 30L)), "forgotten");
        order.forget(20L);
        order.forget(10L);
        order.forget(30L);
        check(store.map.isEmpty() && !order.isSet(), "nothing left behind");
    }

    private static void cleanContent() {
        Memory store = new Memory();
        CleanPolicy policy = new CleanPolicy(store);
        check(!policy.isOn(), "off at first");
        policy.setOn(true);
        check(new CleanPolicy(store).isOn(), "stays on");
        policy.setOn(false);
        check(!policy.isOn() && store.map.isEmpty(), "off again");
        check(!CleanPolicy.covers(true, false, true, 1000), "own messages never");
        check(!CleanPolicy.covers(false, true, false, 0), "a contact in a private chat");
        check(CleanPolicy.covers(false, false, false, 0), "a stranger");
        check(!CleanPolicy.covers(false, true, false, CleanPolicy.LARGE_GROUP), "a contact in a small group");
        check(CleanPolicy.covers(false, true, false, CleanPolicy.LARGE_GROUP + 1), "a crowd");
        check(CleanPolicy.covers(false, true, true, 0), "a channel");
    }

    private static void apkShield() {
        Memory store = new Memory();
        ApkGuard guard = new ApkGuard(store);
        check(guard.isOn(), "on at first");
        guard.setOn(false);
        check(!new ApkGuard(store).isOn(), "stays off: files open as before");
        guard.setOn(true);
        check(guard.isOn() && store.map.isEmpty(), "on again");

        check(apk(ApkGuard.MIME, "photo"), "by type");
        check(apk(null, "Sud chaqiruvi.APK"), "by name, any case");
        check(apk("image/jpeg", "rasm.jpg.apk"), "double extension");
        check(apk(null, "taklifnoma.apk "), "trailing space");
        check(apk(null, "taklifnoma.a\u200Bpk"), "invisible character inside");
        check(!apk("application/pdf", "hujjat.pdf"), "a document");
        check(!apk(null, "apk"), "no extension");
        check(!apk(null, null), "nothing known");

        check(ApkGuard.sender(false, false, false, false, 0) == ApkGuard.Sender.STRANGER, "stranger");
        check(ApkGuard.sender(false, false, true, false, 0) == ApkGuard.Sender.KNOWN, "contact");
        check(ApkGuard.sender(false, false, true, true, 0) == ApkGuard.Sender.CROWD, "channel");
        check(ApkGuard.sender(false, false, true, false, CleanPolicy.LARGE_GROUP + 1) == ApkGuard.Sender.CROWD, "large group");
        check(ApkGuard.sender(false, false, true, false, CleanPolicy.LARGE_GROUP) == ApkGuard.Sender.KNOWN, "small group");
        check(ApkGuard.sender(true, false, false, false, 0) == ApkGuard.Sender.OWN, "own file");
        check(ApkGuard.sender(true, true, false, false, 0) == ApkGuard.Sender.UNKNOWN, "forwarded to Saved Messages");

        List<String> none = Arrays.asList();
        check(ApkGuard.risks(Arrays.asList("android.permission.INTERNET"), none).isEmpty(), "harmless");
        check(ApkGuard.risks(Arrays.asList("android.permission.RECEIVE_SMS"), none)
                .equals(EnumSet.of(ApkGuard.Risk.SMS)), "SMS");
        check(ApkGuard.risks(none, Arrays.asList("android.permission.BIND_ACCESSIBILITY_SERVICE",
                        "android.permission.BIND_DEVICE_ADMIN", "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"))
                .equals(EnumSet.of(ApkGuard.Risk.ACCESSIBILITY, ApkGuard.Risk.ADMIN, ApkGuard.Risk.NOTIFICATIONS)), "services");
        check(ApkGuard.risks(Arrays.asList("android.permission.SYSTEM_ALERT_WINDOW", "android.permission.CALL_PHONE",
                        "android.permission.READ_CONTACTS", "android.permission.REQUEST_INSTALL_PACKAGES", "uz.x.READ_SMS"), none)
                .equals(EnumSet.of(ApkGuard.Risk.OVERLAY, ApkGuard.Risk.CALLS, ApkGuard.Risk.CONTACTS, ApkGuard.Risk.INSTALL)), "others");

        check(ApkGuard.clean("a\u202Egpj.apk", 80).equals("agpj.apk"), "no right-to-left override");
        check(ApkGuard.clean("a\nb", 80).equals("a b"), "one line");
        check(ApkGuard.clean(null, 80).equals(""), "no name");
        String cut = ApkGuard.clean("aaaaaaaaaaaaaaaaaaaaaaaaa.apk", 12);
        check(cut.length() == 12 && cut.endsWith(".apk"), "a long name keeps its extension");

        check(ApkGuard.displayName(80, "TozaTel-sinov-SMS.apk", "2_5280691161202211151.apk")
                .equals("TozaTel-sinov-SMS.apk"), "the name in the chat, not the one in the cache");
        check(ApkGuard.displayName(80, null, "2_1.apk").equals("2_1.apk"), "no name in the chat");
        check(ApkGuard.displayName(80, "\u202E\u200B  ", "2_1.apk").equals("2_1.apk"), "a name of invisible characters");
        check(ApkGuard.clean("rasm.jpg          \u00A0\u3164\u2800      .apk", 80).equals("rasm.jpg .apk"), "a run of blanks");
        check(ApkGuard.clean("a\u0301\u0301\u0301\u0301\u0301.apk", 80).equals("a\u0301\u0301.apk"), "stacked marks");
        String many = ApkGuard.clean("hujjat.pdf.mp4.jpg." + new String(new char[200]).replace('\0', 'x') + ".apk", 80);
        check(many.length() == 80 && many.startsWith("hujjat.pdf.mp4.jpg.") && many.endsWith(".apk"), "many extensions");
        String emoji = ApkGuard.clean("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00.apk", 8);
        for (int i = 0; i < emoji.length(); i++) {
            int c = emoji.codePointAt(i);
            check(c < 0xD800 || c > 0xDFFF, "no half characters");
            i += Character.charCount(c) - 1;
        }
    }

    private static boolean apk(String type, String name) {
        return ApkGuard.isApk(new String[]{type}, new String[]{name});
    }
}
