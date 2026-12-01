package org.telegram.fork.tools;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pages through the photos of several chats as one list ordered by date. Each chat is read newest first, a page at a
 * time; a photo may be shown only once no chat can still bring a newer one.
 */
public final class AlbumPaging {

    private static final class Source {
        boolean asked;
        boolean done;
        /** The oldest message read so far. */
        int date;
        int id;
    }

    private final Map<Long, Source> sources = new LinkedHashMap<>();

    public AlbumPaging(Collection<Long> chats) {
        for (long chat : chats) {
            sources.put(chat, new Source());
        }
    }

    /** A page of a chat has come; {@code last} when it has no older photos. */
    public void page(long chat, int oldestDate, int oldestId, boolean last) {
        Source source = sources.get(chat);
        if (source == null) {
            return;
        }
        source.asked = true;
        source.done = last;
        if (oldestId > 0) {
            source.date = oldestDate;
            source.id = oldestId;
        }
    }

    /** Photos older than this must wait for more pages; 0 when everything is read. */
    public int frontier() {
        int frontier = 0;
        for (Source source : sources.values()) {
            if (!source.asked) {
                return Integer.MAX_VALUE;
            }
            if (!source.done) {
                frontier = Math.max(frontier, source.date);
            }
        }
        return frontier;
    }

    /** The chats whose next page lets more be shown. */
    public List<Long> next() {
        List<Long> next = new ArrayList<>();
        int frontier = frontier();
        for (Map.Entry<Long, Source> entry : sources.entrySet()) {
            Source source = entry.getValue();
            if (!source.asked || !source.done && source.date == frontier) {
                next.add(entry.getKey());
            }
        }
        return next;
    }

    public int offsetId(long chat) {
        Source source = sources.get(chat);
        return source != null ? source.id : 0;
    }
}
