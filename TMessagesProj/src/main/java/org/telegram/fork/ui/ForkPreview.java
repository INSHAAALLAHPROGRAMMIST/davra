package org.telegram.fork.ui;

import android.os.Bundle;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

/** How a message reads in a one line row of a list, and how its chat is opened at it. */
final class ForkPreview {

    private ForkPreview() {
    }

    /** What the message is and says; empty for a service note such as someone joining. */
    static String text(int account, TLRPC.Message message) {
        if (message instanceof TLRPC.TL_messageEmpty || message instanceof TLRPC.TL_messageService) {
            return "";
        }
        String own = message.message != null ? message.message : "";
        if (message.media == null || message.media instanceof TLRPC.TL_messageMediaEmpty
                || message.media instanceof TLRPC.TL_messageMediaWebPage) {
            return own;
        }
        String kind = "";
        try {
            CharSequence described = new MessageObject(account, message, false, false).messageText;
            kind = described != null ? described.toString() : "";
        } catch (Exception e) {
            FileLog.e(e);
        }
        return own.isEmpty() || own.equals(kind) ? kind : kind.isEmpty() ? own : kind + " · " + own;
    }

    static String cut(String text, int length) {
        String line = text.replace('\n', ' ').trim();
        if (line.length() <= length) {
            return line;
        }
        int end = Character.isHighSurrogate(line.charAt(length - 1)) ? length - 1 : length;
        return line.substring(0, end) + "…";
    }

    static void open(BaseFragment fragment, long dialogId, int messageId) {
        Bundle args = new Bundle();
        if (DialogObject.isUserDialog(dialogId)) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        args.putInt("message_id", messageId);
        fragment.presentFragment(new ChatActivity(args));
    }
}
