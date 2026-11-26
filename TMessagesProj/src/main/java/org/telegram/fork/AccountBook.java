package org.telegram.fork;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Account groups and hidden flags. Everything is keyed by the Telegram user id, never by the account slot:
 * a slot is reused by whoever signs in next.
 * <p>
 * An account is hidden when it is flagged itself or when its group is. At least one signed-in account always
 * stays visible: changes that would hide the last one are refused.
 */
public final class AccountBook {

    public static final class Group {
        public final int id;
        private String name;
        private boolean hidden;

        private Group(int id, String name, boolean hidden) {
            this.id = id;
            this.name = name;
            this.hidden = hidden;
        }

        public String name() {
            return name;
        }

        public boolean hidden() {
            return hidden;
        }
    }

    private static final class Entry {
        int group;
        boolean hidden;

        boolean isDefault() {
            return group == 0 && !hidden;
        }
    }

    private static final String KEY = "account_book";
    private static final int MAX_NAME_LENGTH = 40;

    private final KeyValue store;
    private final Map<Integer, Group> groups = new LinkedHashMap<>();
    private final Map<Long, Entry> accounts = new LinkedHashMap<>();
    private int nextGroupId = 1;

    public AccountBook(KeyValue store) {
        this.store = store;
        load(store.get(KEY));
    }

    // ---------- reading ----------

    public synchronized List<Group> groups() {
        return new ArrayList<>(groups.values());
    }

    public synchronized Group group(int id) {
        return groups.get(id);
    }

    /** @return the group id of the account, 0 when it has none. */
    public synchronized int groupOf(long userId) {
        Entry entry = accounts.get(userId);
        return entry == null ? 0 : entry.group;
    }

    /** Whether the account itself is flagged, regardless of its group. */
    public synchronized boolean isFlaggedHidden(long userId) {
        Entry entry = accounts.get(userId);
        return entry != null && entry.hidden;
    }

    public synchronized boolean isHidden(long userId) {
        Entry entry = accounts.get(userId);
        if (entry == null) {
            return false;
        }
        Group group = groups.get(entry.group);
        return entry.hidden || group != null && group.hidden;
    }

    /** Position of the account's group in the group list; accounts without a group come last. */
    public synchronized int sortKey(long userId) {
        int id = groupOf(userId);
        int index = 0;
        for (Integer groupId : groups.keySet()) {
            if (groupId == id) {
                return index;
            }
            index++;
        }
        return Integer.MAX_VALUE;
    }

    // ---------- groups ----------

    /** @return the new group, or null for an empty name. */
    public synchronized Group createGroup(String name) {
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            return null;
        }
        Group group = new Group(nextGroupId++, clean, false);
        groups.put(group.id, group);
        save();
        return group;
    }

    public synchronized boolean renameGroup(int id, String name) {
        Group group = groups.get(id);
        String clean = cleanName(name);
        if (group == null || clean.isEmpty()) {
            return false;
        }
        group.name = clean;
        save();
        return true;
    }

    /** Removes the group. Its accounts stay, and the ones hidden through the group stay hidden. */
    public synchronized void deleteGroup(int id) {
        Group group = groups.remove(id);
        if (group == null) {
            return;
        }
        for (Entry entry : accounts.values()) {
            if (entry.group == id) {
                entry.group = 0;
                entry.hidden |= group.hidden;
            }
        }
        prune();
        save();
    }

    /** Moves the account into a group (0 for none). Refused if that would leave nothing visible. */
    public synchronized boolean assign(long userId, int groupId, Collection<Long> signedIn) {
        if (groupId != 0 && !groups.containsKey(groupId)) {
            return false;
        }
        Entry entry = entry(userId);
        int previous = entry.group;
        entry.group = groupId;
        if (!anyVisible(signedIn)) {
            entry.group = previous;
            prune();
            return false;
        }
        prune();
        save();
        return true;
    }

    // ---------- hiding ----------

    public synchronized boolean setAccountHidden(long userId, boolean hidden, Collection<Long> signedIn) {
        Entry entry = entry(userId);
        boolean previous = entry.hidden;
        entry.hidden = hidden;
        if (hidden && !anyVisible(signedIn)) {
            entry.hidden = previous;
            prune();
            return false;
        }
        prune();
        save();
        return true;
    }

    public synchronized boolean setGroupHidden(int groupId, boolean hidden, Collection<Long> signedIn) {
        Group group = groups.get(groupId);
        if (group == null) {
            return false;
        }
        boolean previous = group.hidden;
        group.hidden = hidden;
        if (hidden && !anyVisible(signedIn)) {
            group.hidden = previous;
            return false;
        }
        save();
        return true;
    }

    /** Called when an account signs out: nothing about it is kept. */
    public synchronized void forget(long userId) {
        if (accounts.remove(userId) != null) {
            save();
        }
    }

    private boolean anyVisible(Collection<Long> signedIn) {
        for (Long userId : signedIn) {
            if (!isHidden(userId)) {
                return true;
            }
        }
        return signedIn.isEmpty();
    }

    private Entry entry(long userId) {
        Entry entry = accounts.get(userId);
        if (entry == null) {
            entry = new Entry();
            accounts.put(userId, entry);
        }
        return entry;
    }

    private void prune() {
        for (Long userId : new ArrayList<>(accounts.keySet())) {
            if (accounts.get(userId).isDefault()) {
                accounts.remove(userId);
            }
        }
    }

    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.replaceAll("\\s+", " ").trim();
        return clean.length() > MAX_NAME_LENGTH ? clean.substring(0, MAX_NAME_LENGTH).trim() : clean;
    }

    // ---------- persistence: one tab separated line per record ----------

    private void save() {
        StringBuilder out = new StringBuilder();
        out.append("N\t").append(nextGroupId).append('\n');
        for (Group group : groups.values()) {
            // the name is the last field and cleanName() leaves no tabs or line breaks in it
            out.append("G\t").append(group.id).append('\t').append(group.hidden ? 1 : 0).append('\t').append(group.name).append('\n');
        }
        for (Map.Entry<Long, Entry> account : accounts.entrySet()) {
            Entry entry = account.getValue();
            out.append("A\t").append(account.getKey()).append('\t').append(entry.group).append('\t').append(entry.hidden ? 1 : 0).append('\n');
        }
        store.put(KEY, out.toString());
    }

    private void load(String text) {
        if (text == null) {
            return;
        }
        for (String line : text.split("\n")) {
            String[] f = line.split("\t", 4);
            try {
                if (f[0].equals("N") && f.length >= 2) {
                    nextGroupId = Math.max(nextGroupId, Integer.parseInt(f[1]));
                } else if (f[0].equals("G") && f.length == 4) {
                    int id = Integer.parseInt(f[1]);
                    groups.put(id, new Group(id, f[3], f[2].equals("1")));
                    nextGroupId = Math.max(nextGroupId, id + 1);
                } else if (f[0].equals("A") && f.length == 4) {
                    Entry entry = new Entry();
                    entry.group = Integer.parseInt(f[2]);
                    entry.hidden = f[3].equals("1");
                    accounts.put(Long.parseLong(f[1]), entry);
                }
            } catch (NumberFormatException ignored) {
                // a damaged line is skipped, the rest still loads
            }
        }
        for (Entry entry : accounts.values()) {
            if (!groups.containsKey(entry.group)) {
                entry.group = 0;
            }
        }
    }

    /** Signed-in ids that are visible, in the order given. */
    public synchronized List<Long> visibleOf(Collection<Long> signedIn) {
        List<Long> out = new ArrayList<>();
        for (Long userId : signedIn) {
            if (!isHidden(userId)) {
                out.add(userId);
            }
        }
        return Collections.unmodifiableList(out);
    }
}
