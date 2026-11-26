package org.telegram.fork;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

/**
 * "Clean content": no GIF tab, no recommended or searched sticker sets, and stickers and GIFs from strangers and
 * crowds stay covered until tapped. Installed sets and acquaintances behave as usual.
 */
public final class CleanContent {

    private static volatile Boolean on;

    private CleanContent() {
    }

    public static boolean isOn() {
        Boolean value = on;
        if (value == null) {
            on = value = new CleanPolicy(ForkStore.get()).isOn();
        }
        return value;
    }

    public static void setOn(boolean value) {
        new CleanPolicy(ForkStore.get()).setOn(value);
        on = value;
    }

    /** A sticker (also animated or video) as opposed to an enlarged emoji. */
    public static boolean isSticker(MessageObject message) {
        return (message.isSticker() || message.isAnimatedSticker() || message.isVideoSticker()) && !message.isAnimatedEmoji();
    }

    public static boolean covers(MessageObject message) {
        if (!isOn() || message == null || message.messageOwner == null || !(isSticker(message) || message.isGif())) {
            return false;
        }
        MessagesController controller = MessagesController.getInstance(message.currentAccount);
        long senderId = message.getFromChatId();
        TLRPC.User sender = senderId > 0 ? controller.getUser(senderId) : null;
        TLRPC.Chat chat = message.getDialogId() < 0 ? controller.getChat(-message.getDialogId()) : null;
        boolean known = sender != null && (sender.contact || sender.self);
        boolean channel = chat != null && ChatObject.isChannel(chat) && !chat.megagroup;
        int members = chat != null ? chat.participants_count : 0;
        return CleanPolicy.covers(message.isOut(), known, channel, members);
    }
}
