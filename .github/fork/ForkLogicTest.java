import org.telegram.fork.AccountBook;
import org.telegram.fork.AccountOrder;
import org.telegram.fork.CleanPolicy;
import org.telegram.fork.KeyValue;
import org.telegram.fork.PinVault;
import org.telegram.fork.UzbekLetters;
import org.telegram.fork.close.CloseBook;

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
        accountOrder();
        cleanContent();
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

}
