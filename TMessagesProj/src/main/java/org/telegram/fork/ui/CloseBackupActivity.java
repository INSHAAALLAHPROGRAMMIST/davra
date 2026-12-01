package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import org.telegram.fork.close.CloseBackup;
import org.telegram.fork.close.CloseJobService;
import org.telegram.fork.close.CloseWatch;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Saving what was written down about the close people into a password protected file, and restoring it. The password
 * is asked first: while the file is being chosen the app is in the background, which shuts the PIN door and with it
 * this screen.
 */
public class CloseBackupActivity extends ForkFragment {

    private static final int ID_SAVE = 1;
    private static final int ID_RESTORE = 2;
    private static final int REQUEST_SAVE = 7301;
    private static final int REQUEST_RESTORE = 7302;
    private static final int MAX_PASSWORD = 100;
    /** Far more than the fullest list with every note can come to. */
    private static final int MAX_FILE = 20 * 1024 * 1024;

    /** The sealed copy waiting for a place to be saved to. */
    private byte[] sealed;
    /** The password for the file being chosen. */
    private char[] password;

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkCloseBackup);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(ID_SAVE, getString(R.string.ForkCloseBackupSave)).accent());
        items.add(UItem.asButton(ID_RESTORE, getString(R.string.ForkCloseBackupRestore)).accent());
        items.add(UItem.asShadow(getString(R.string.ForkCloseBackupInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_SAVE) {
            if (CloseWatch.book(currentAccount).people().isEmpty()) {
                toast(getString(R.string.ForkCloseBackupEmpty));
                return;
            }
            askNewPassword();
        } else if (item.id == ID_RESTORE) {
            ForkInput.ask(this, getString(R.string.ForkCloseBackupPassword), null, ForkInput.PASSWORD, MAX_PASSWORD,
                    getString(R.string.ForkCloseBackupChoose), text -> {
                        if (text.isEmpty()) {
                            return;
                        }
                        password = text.toCharArray();
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        open(intent, REQUEST_RESTORE);
                    });
        }
    }

    private void askNewPassword() {
        ForkInput.ask(this, getString(R.string.ForkCloseBackupNewPassword),
                LocaleController.formatString(R.string.ForkCloseBackupPasswordRules, CloseBackup.MIN_PASSWORD),
                ForkInput.PASSWORD, MAX_PASSWORD, getString(R.string.OK), first -> {
                    if (first.length() < CloseBackup.MIN_PASSWORD) {
                        toast(LocaleController.formatString(R.string.ForkCloseBackupPasswordRules,
                                CloseBackup.MIN_PASSWORD));
                        askNewPassword();
                        return;
                    }
                    ForkInput.ask(this, getString(R.string.ForkCloseBackupRepeat), null, ForkInput.PASSWORD,
                            MAX_PASSWORD, getString(R.string.ForkCloseBackupChoose), second -> {
                                if (!first.equals(second)) {
                                    toast(getString(R.string.ForkCloseBackupMismatch));
                                    askNewPassword();
                                    return;
                                }
                                seal(second.toCharArray());
                            });
                });
    }

    private void seal(char[] chosen) {
        String text = CloseBackup.write(CloseWatch.book(currentAccount));
        // deriving the key takes a moment
        Utilities.globalQueue.postRunnable(() -> {
            byte[] result = null;
            try {
                result = CloseBackup.seal(text, chosen);
            } catch (GeneralSecurityException e) {
                FileLog.e(e);
            }
            byte[] done = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (done == null) {
                    toast(getString(R.string.ForkCloseBackupFailed));
                    return;
                }
                sealed = done;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/octet-stream");
                intent.putExtra(Intent.EXTRA_TITLE,
                        "yaqinlar-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".bak");
                open(intent, REQUEST_SAVE);
            });
        });
    }

    private void open(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (Exception e) {
            // a telephone without a file chooser
            FileLog.e(e);
            toast(getString(R.string.ForkCloseBackupFailed));
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_SAVE && requestCode != REQUEST_RESTORE) {
            return;
        }
        Uri uri = resultCode == Activity.RESULT_OK && data != null ? data.getData() : null;
        byte[] copy = sealed;
        char[] chosen = password;
        sealed = null;
        password = null;
        if (uri == null) {
            return;
        }
        if (requestCode == REQUEST_SAVE && copy != null) {
            save(uri, copy);
        } else if (requestCode == REQUEST_RESTORE && chosen != null) {
            restore(uri, chosen);
        }
    }

    private void save(Uri uri, byte[] copy) {
        ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
        Utilities.globalQueue.postRunnable(() -> {
            boolean saved = false;
            try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                if (out != null) {
                    out.write(copy);
                    saved = true;
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            int text = saved ? R.string.ForkCloseBackupSaved : R.string.ForkCloseBackupFailed;
            AndroidUtilities.runOnUIThread(() -> toast(getString(text)));
        });
    }

    private void restore(Uri uri, char[] chosen) {
        int account = currentAccount;
        ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
        Utilities.globalQueue.postRunnable(() -> {
            String text = null;
            int failure = R.string.ForkCloseBackupFailed;
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in != null) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) > 0 && bytes.size() <= MAX_FILE) {
                        bytes.write(buffer, 0, read);
                    }
                    text = CloseBackup.open(bytes.toByteArray(), chosen);
                }
            } catch (IllegalArgumentException e) {
                failure = R.string.ForkCloseBackupStrange;
            } catch (GeneralSecurityException e) {
                failure = R.string.ForkCloseBackupWrong;
            } catch (Exception e) {
                FileLog.e(e);
            }
            String opened = text;
            int why = failure;
            AndroidUtilities.runOnUIThread(() -> apply(account, opened, why));
        });
    }

    private void apply(int account, String text, int failure) {
        if (text == null) {
            toast(getString(failure));
            return;
        }
        try {
            CloseBackup.Restored restored = CloseBackup.read(CloseWatch.book(account), text);
            CloseJobService.schedule();
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.newSuggestionsAvailable);
            CloseWatch.refresh(account, true);
            String result = LocaleController.formatString(R.string.ForkCloseBackupRestored,
                    restored.people, restored.entries);
            if (restored.skipped > 0) {
                result += "\n" + LocaleController.formatString(R.string.ForkCloseBackupSkipped, restored.skipped);
            }
            toast(result);
        } catch (IllegalArgumentException e) {
            toast(getString(R.string.ForkCloseBackupStrange));
        }
    }

    /** With the app's own context: this screen may be gone by the time there is something to say. */
    private static void toast(CharSequence text) {
        Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }
}
