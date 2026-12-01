package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What was written on this day in earlier years: in the chat with one close person, or in Saved Messages together
 * with the owner's own stories. Asked from the server when the screen opens, kept only while it is open.
 */
public class MemoriesActivity extends ForkFragment {

    private static final int YEARS = 10;
    private static final int PER_YEAR = 30;
    private static final int STORY_PAGE = 100;
    private static final int STORY_PAGES = 20;
    private static final int ROW_LENGTH = 80;

    private static final class Memory {
        int time;
        String text;
        TLRPC.Message message;
        TL_stories.StoryItem story;
    }

    private final long dialogId;
    /** By year, the latest first. */
    private final Map<Integer, List<Memory>> years = new TreeMap<>((a, b) -> Integer.compare(b, a));
    private final List<Memory> rows = new ArrayList<>();
    private Calendar today;
    private boolean loading;
    private boolean failed;

    public MemoriesActivity(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public boolean onFragmentCreate() {
        today = Calendar.getInstance();
        loading = true;
        askYear(1);
        return super.onFragmentCreate();
    }

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkMemories);
    }

    private boolean self() {
        return dialogId == getUserConfig().getClientUserId();
    }

    /** The start of today's date so many years ago, or null in a year without that day (29 February). */
    private Calendar day(int ago) {
        Calendar day = Calendar.getInstance();
        day.clear();
        day.set(today.get(Calendar.YEAR) - ago, today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
        return day.get(Calendar.DAY_OF_MONTH) == today.get(Calendar.DAY_OF_MONTH) ? day : null;
    }

    private void askYear(int ago) {
        if (ago > YEARS) {
            if (self()) {
                askStories(0, 1);
            } else {
                done();
            }
            return;
        }
        Calendar day = day(ago);
        if (day == null) {
            askYear(ago + 1);
            return;
        }
        int year = day.get(Calendar.YEAR);
        TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = self() ? new TLRPC.TL_inputPeerSelf() : getMessagesController().getInputPeer(dialogId);
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterEmpty();
        req.min_date = (int) (day.getTimeInMillis() / 1000) - 1;
        day.add(Calendar.DAY_OF_MONTH, 1);
        req.max_date = (int) (day.getTimeInMillis() / 1000);
        req.limit = PER_YEAR;
        send(req, response -> {
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages found = (TLRPC.messages_Messages) response;
                getMessagesController().putUsers(found.users, false);
                getMessagesController().putChats(found.chats, false);
                for (TLRPC.Message message : found.messages) {
                    String text = ForkPreview.text(currentAccount, message);
                    // the search may answer with a neighbour of the day asked for
                    if (!text.isEmpty() && message.date > req.min_date && message.date < req.max_date) {
                        Memory memory = new Memory();
                        memory.time = message.date;
                        memory.text = text;
                        memory.message = message;
                        add(year, memory);
                    }
                }
                refresh();
            }
            askYear(ago + 1);
        });
    }

    /** The owner's own stories, newest first, page by page. */
    private void askStories(int offset, int page) {
        TL_stories.TL_stories_getStoriesArchive req = new TL_stories.TL_stories_getStoriesArchive();
        req.peer = new TLRPC.TL_inputPeerSelf();
        req.offset_id = offset;
        req.limit = STORY_PAGE;
        send(req, response -> {
            if (!(response instanceof TL_stories.TL_stories_stories)) {
                done();
                return;
            }
            List<TL_stories.StoryItem> stories = ((TL_stories.TL_stories_stories) response).stories;
            int last = 0;
            Calendar date = Calendar.getInstance();
            for (TL_stories.StoryItem story : stories) {
                last = story.id;
                date.setTimeInMillis(story.date * 1000L);
                int year = date.get(Calendar.YEAR);
                if (year < today.get(Calendar.YEAR) && date.get(Calendar.MONTH) == today.get(Calendar.MONTH)
                        && date.get(Calendar.DAY_OF_MONTH) == today.get(Calendar.DAY_OF_MONTH)) {
                    story.dialogId = dialogId;
                    Memory memory = new Memory();
                    memory.time = story.date;
                    memory.text = story.caption != null && !story.caption.isEmpty()
                            ? getString(R.string.ForkMemoriesStory) + " · " + story.caption
                            : getString(R.string.ForkMemoriesStory);
                    memory.story = story;
                    add(year, memory);
                }
            }
            if (stories.isEmpty() || last == offset || page >= STORY_PAGES) {
                done();
            } else {
                refresh();
                askStories(last, page + 1);
            }
        });
    }

    private interface Answer {
        void run(TLObject response);
    }

    private void send(TLObject request, Answer answer) {
        int token = getConnectionsManager().sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (isFinished) {
                return;
            }
            if (error != null) {
                failed = true;
            }
            answer.run(response);
        }));
        getConnectionsManager().bindRequestToGuid(token, classGuid);
    }

    private void add(int year, Memory memory) {
        List<Memory> list = years.get(year);
        if (list == null) {
            years.put(year, list = new ArrayList<>());
        }
        list.add(memory);
    }

    private void done() {
        loading = false;
        refresh();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        TLRPC.User user = self() ? null : getMessagesController().getUser(dialogId);
        items.add(UItem.asShadow(user != null ? UserObject.getUserName(user)
                : getString(R.string.ForkMemoriesSelf)));
        rows.clear();
        for (Map.Entry<Integer, List<Memory>> entry : years.entrySet()) {
            items.add(UItem.asHeader(LocaleController.formatString(R.string.ForkMemoriesYear,
                    today.get(Calendar.YEAR) - entry.getKey(), entry.getKey())));
            for (Memory memory : entry.getValue()) {
                items.add(UItem.asButton(rows.size() + 1, ForkPreview.cut(memory.text, ROW_LENGTH),
                        LocaleController.getInstance().getFormatterDay().format(new Date(memory.time * 1000L))));
                rows.add(memory);
            }
            items.add(UItem.asShadow(null));
        }
        if (loading) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsLoading)));
        } else if (failed) {
            items.add(UItem.asShadow(getString(R.string.ForkToolsFailed)));
        } else if (years.isEmpty()) {
            items.add(UItem.asShadow(getString(R.string.ForkMemoriesNone)));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        int index = item.id - 1;
        if (index < 0 || index >= rows.size()) {
            return;
        }
        Memory memory = rows.get(index);
        if (memory.story != null) {
            getOrCreateStoryViewer().open(getContext(), memory.story, null);
        } else {
            ForkPreview.open(this, dialogId, memory.message.id);
        }
    }
}
