package org.telegram.fork;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;

/** What "I forgot the PIN" does. */
final class ForkReset {

    private ForkReset() {
    }

    /**
     * Signs the hidden accounts out of this device (their local data goes with them) and removes the PIN.
     */
    static void signOutHiddenAndClearPin() {
        ArrayList<Integer> hidden = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated() && ForkAccounts.isHidden(a)) {
                hidden.add(a);
            }
        }
        for (int account : hidden) {
            MessagesController.getInstance(account).performLogout(1);
        }
        // otherwise a reset would open the diaries to whoever resets
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated() && !hidden.contains(a)) {
                org.telegram.fork.close.CloseWatch.book(a).clearDiaries();
            }
        }
        // and the export of the chats as well
        org.telegram.fork.tools.TakeoutExport.discard();
        PinGate.vault().clear();
    }
}
