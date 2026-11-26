package org.telegram.fork;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;

/**
 * The order the owner gave to the accounts, by Telegram user id. Until one is given, nothing is stored and the
 * screens keep their usual order. Hidden accounts hold their places while the visible ones are rearranged.
 */
public final class AccountOrder {

    private static final String KEY = "account_order";

    private final KeyValue store;

    public AccountOrder(KeyValue store) {
        this.store = store;
    }

    public List<Long> ids() {
        List<Long> ids = new ArrayList<>();
        String value = store.get(KEY);
        if (value != null) {
            for (String id : value.split(",")) {
                try {
                    ids.add(Long.parseLong(id));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return ids;
    }

    public boolean isSet() {
        return !ids().isEmpty();
    }

    /** Accounts that were never placed come last. */
    public int position(long userId) {
        int position = ids().indexOf(userId);
        return position < 0 ? Integer.MAX_VALUE : position;
    }

    /**
     * @param current every signed-in account in the order in effect now, hidden ones included
     * @param visible the visible ones in their new order
     * @return false, changing nothing, unless {@code visible} names accounts of {@code current}, each once
     */
    public boolean arrange(List<Long> current, List<Long> visible) {
        HashSet<Long> moved = new HashSet<>(visible);
        if (moved.size() != visible.size() || !current.containsAll(moved)) {
            return false;
        }
        Iterator<Long> next = visible.iterator();
        List<Long> result = new ArrayList<>();
        for (long id : current) {
            result.add(moved.contains(id) ? next.next() : id);
        }
        save(result);
        return true;
    }

    public void forget(long userId) {
        List<Long> ids = ids();
        if (ids.remove(userId)) {
            save(ids);
        }
    }

    private void save(List<Long> ids) {
        StringBuilder out = new StringBuilder();
        for (long id : ids) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(id);
        }
        store.put(KEY, out.length() == 0 ? null : out.toString());
    }
}
