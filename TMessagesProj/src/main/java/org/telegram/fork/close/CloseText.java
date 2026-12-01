package org.telegram.fork.close;

import static org.telegram.messenger.LocaleController.getString;

import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;

/** How one piece of news reads and which picture goes with it, for the screen and for the notification. */
public final class CloseText {

    /** A small picture of a new photo or story. */
    public static final class Picture {
        public final TLRPC.PhotoSize size;
        public final ImageLocation location;
        public final Object parent;

        private Picture(TLRPC.PhotoSize size, ImageLocation location, Object parent) {
            this.size = size;
            this.location = location;
            this.parent = parent;
        }
    }

    private CloseText() {
    }

    public static String title(CloseBook.News news) {
        switch (news) {
            case PHOTO:
                return getString(R.string.ForkCloseNewPhoto);
            case STORY:
                return getString(R.string.ForkCloseNewStory);
            case NAME:
                return getString(R.string.ForkCloseNewName);
            case ABOUT:
                return getString(R.string.ForkCloseNewAbout);
            case USERNAME:
                return getString(R.string.ForkCloseNewUsername);
            case CHANNEL:
                return getString(R.string.ForkCloseNewChannel);
            default:
                return getString(R.string.ForkCloseNewMusic);
        }
    }

    /** A date that comes round, in words: what, how soon and, when known, how many years. */
    public static String coming(CloseBook.Coming coming) {
        String text;
        if (coming.birthday) {
            text = coming.days == 0 ? getString(R.string.ForkCloseBirthdayToday)
                    : LocaleController.formatString(R.string.ForkCloseBirthday, coming.days);
        } else {
            text = coming.days == 0 ? LocaleController.formatString(R.string.ForkCloseDateToday, coming.text)
                    : LocaleController.formatString(R.string.ForkCloseDateIn, coming.text, coming.days);
        }
        if (coming.years > 0) {
            text += " · " + LocaleController.formatString(
                    coming.birthday ? R.string.ForkCloseAge : R.string.ForkCloseYears,
                    coming.years);
        }
        return text;
    }

    /** The new thing itself, as far as it can be written; empty for a picture without words. */
    public static String value(int account, CloseBook.News news, CloseWatch.Shown shown) {
        switch (news) {
            case STORY:
                return shown.story != null && shown.story.caption != null ? shown.story.caption : "";
            case NAME:
                return shown.current.name != null ? shown.current.name : "";
            case ABOUT:
                return shown.current.about != null ? shown.current.about : "";
            case USERNAME:
                return shown.current.username != null ? "@" + shown.current.username : "";
            case CHANNEL:
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(shown.current.channelId);
                return chat != null ? chat.title : "";
            case MUSIC:
                return music(shown.music);
            default:
                return "";
        }
    }

    private static String music(TLRPC.Document document) {
        if (document == null) {
            return "";
        }
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeAudio && attribute.title != null) {
                return attribute.performer != null ? attribute.performer + " — " + attribute.title : attribute.title;
            }
        }
        String name = FileLoader.getDocumentFileName(document);
        return name != null ? name : "";
    }

    /**
     * The moment in words. A photo, a story and sometimes a name are dated by the server; everything else says that
     * this is when it was noticed here, which may be hours after the change.
     */
    public static String moment(CloseBook.Item item, CloseBook.Current current) {
        String time = LocaleController.formatDateTime(item.time, true);
        boolean dated = item.news == CloseBook.News.PHOTO || item.news == CloseBook.News.STORY
                || item.news == CloseBook.News.NAME && item.time == current.nameDate;
        return dated ? time : LocaleController.formatString(R.string.ForkCloseNoticed, time);
    }

    /** @return null when this news has no picture. */
    public static Picture picture(CloseBook.News news, CloseWatch.Shown shown, TLRPC.User user, int side) {
        if (news == CloseBook.News.PHOTO && shown.photo != null) {
            return of(shown.photo.sizes, side, shown.photo, null, user);
        }
        TL_stories.StoryItem story = news == CloseBook.News.STORY ? shown.story : null;
        if (story == null || story.media == null) {
            return null;
        }
        if (story.media.photo != null) {
            return of(story.media.photo.sizes, side, story.media.photo, null, story);
        }
        if (story.media.document != null) {
            return of(story.media.document.thumbs, side, null, story.media.document, story);
        }
        return null;
    }

    private static Picture of(ArrayList<TLRPC.PhotoSize> sizes, int side, TLRPC.Photo photo, TLRPC.Document document,
                              TLObject parent) {
        if (sizes == null) {
            return null;
        }
        // the tiny blurred previews are no picture
        TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(sizes, side, false, null, true);
        if (size == null) {
            return null;
        }
        ImageLocation location = photo != null ? ImageLocation.getForPhoto(size, photo)
                : ImageLocation.getForDocument(size, document);
        return location == null ? null : new Picture(size, location, parent);
    }
}
