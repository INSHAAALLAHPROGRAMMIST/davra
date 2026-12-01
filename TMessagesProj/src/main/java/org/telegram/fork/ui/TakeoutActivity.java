package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import org.telegram.fork.tools.TakeoutExport;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** Exporting the owner's own data: what, from when, how far it has come and where the file goes. Behind the PIN. */
public class TakeoutActivity extends ForkFragment {

    private static final int ID_CONTACTS = 1;
    private static final int ID_LEFT = 2;
    private static final int ID_PRIVATE = 3;
    private static final int ID_GROUPS = 4;
    private static final int ID_START = 5;
    private static final int ID_STOP = 6;
    private static final int ID_SAVE = 7;
    private static final int ID_DELETE = 8;
    private static final int ID_PERIOD = 10;
    private static final int REQUEST_SAVE = 7303;
    private static final long TICK_MS = 1000L;

    private static final int[] PERIOD_DAYS = {30, 365, 0};
    private static final int[] PERIODS = {R.string.ForkExportMonth, R.string.ForkExportYear, R.string.ForkExportAll};

    private final TakeoutExport.Options options = new TakeoutExport.Options();
    private int period = 1;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            TakeoutExport export = TakeoutExport.current();
            if (export != null && export.status() == TakeoutExport.Status.RUNNING) {
                refresh();
                AndroidUtilities.runOnUIThread(this, TICK_MS);
            } else {
                refresh();
            }
        }
    };

    @Override
    protected boolean requiresPin() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkExport);
    }

    @Override
    public void onResume() {
        super.onResume();
        watch();
    }

    @Override
    public void onPause() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        super.onPause();
    }

    private void watch() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, TICK_MS);
    }

    /** The export of this account running or ended since the app started. */
    private TakeoutExport mine() {
        TakeoutExport export = TakeoutExport.current();
        return export != null && export.userId() == getUserConfig().getClientUserId() ? export : null;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        TakeoutExport export = mine();
        if (export != null && export.status() == TakeoutExport.Status.RUNNING) {
            items.add(UItem.asShadow(LocaleController.formatString(R.string.ForkExportRunning,
                    export.chatsDone(), export.chatsTotal(), export.messages())));
            items.add(UItem.asButton(ID_STOP, getString(R.string.ForkExportStop)).red());
            items.add(UItem.asShadow(getString(R.string.ForkExportKeepOpen)));
            return;
        }
        File ready = TakeoutExport.ready(currentAccount);
        if (ready != null) {
            items.add(UItem.asShadow(export != null && export.leftOut() > 0
                    ? LocaleController.formatString(R.string.ForkExportLeftOut,
                    AndroidUtilities.formatFileSize(ready.length()), export.leftOut())
                    : LocaleController.formatString(R.string.ForkExportReady,
                    AndroidUtilities.formatFileSize(ready.length()))));
            items.add(UItem.asButton(ID_SAVE, getString(R.string.ForkExportSave)).accent());
            items.add(UItem.asButton(ID_DELETE, getString(R.string.ForkExportDelete)).red());
            items.add(UItem.asShadow(getString(R.string.ForkExportPlain)));
        } else if (export != null && export.status() == TakeoutExport.Status.FAILED) {
            items.add(UItem.asShadow(export.waitSeconds() > 0
                    ? LocaleController.formatString(R.string.ForkExportWait, duration(export.waitSeconds()))
                    : LocaleController.formatString(R.string.ForkExportFailed, export.error())));
        }
        items.add(UItem.asHeader(getString(R.string.ForkExportWhat)));
        items.add(UItem.asCheck(ID_CONTACTS, getString(R.string.ForkExportContacts)).setChecked(options.contacts));
        items.add(UItem.asCheck(ID_LEFT, getString(R.string.ForkExportLeft)).setChecked(options.left));
        items.add(UItem.asCheck(ID_PRIVATE, getString(R.string.ForkExportPrivate)).setChecked(options.privates));
        items.add(UItem.asCheck(ID_GROUPS, getString(R.string.ForkExportGroups)).setChecked(options.groups));
        items.add(UItem.asShadow(null));
        if (options.privates || options.groups) {
            items.add(UItem.asHeader(getString(R.string.ForkExportPeriod)));
            for (int i = 0; i < PERIODS.length; i++) {
                items.add(UItem.asRadio(ID_PERIOD + i, getString(PERIODS[i])).setChecked(period == i));
            }
            items.add(UItem.asShadow(null));
        }
        items.add(UItem.asButton(ID_START, getString(R.string.ForkExportStart)).accent());
        items.add(UItem.asShadow(getString(R.string.ForkExportInfo)));
    }

    private static String duration(int seconds) {
        return seconds >= 3600 ? LocaleController.formatPluralString("Hours", (seconds + 3599) / 3600)
                : LocaleController.formatPluralString("Minutes", (seconds + 59) / 60);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_CONTACTS) {
            options.contacts = !options.contacts;
        } else if (item.id == ID_LEFT) {
            options.left = !options.left;
        } else if (item.id == ID_PRIVATE) {
            options.privates = !options.privates;
        } else if (item.id == ID_GROUPS) {
            options.groups = !options.groups;
        } else if (item.id >= ID_PERIOD && item.id < ID_PERIOD + PERIODS.length) {
            period = item.id - ID_PERIOD;
        } else if (item.id == ID_START) {
            start();
        } else if (item.id == ID_STOP || item.id == ID_DELETE) {
            TakeoutExport.discard();
        } else if (item.id == ID_SAVE) {
            chooseFile();
            return;
        }
        refresh();
    }

    private void start() {
        if (!options.contacts && !options.left && !options.privates && !options.groups) {
            return;
        }
        // a copy, so that what is chosen on the screen later does not change the running export
        TakeoutExport.Options chosen = new TakeoutExport.Options();
        chosen.contacts = options.contacts;
        chosen.left = options.left;
        chosen.privates = options.privates;
        chosen.groups = options.groups;
        int days = PERIOD_DAYS[period];
        chosen.since = days == 0 ? 0 : getConnectionsManager().getCurrentTime() - days * 24 * 60 * 60;
        if (!TakeoutExport.start(currentAccount, chosen)) {
            toast(getString(R.string.ForkExportBusy));
            return;
        }
        watch();
    }

    private void chooseFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE,
                "telegram-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".zip");
        try {
            startActivityForResult(intent, REQUEST_SAVE);
        } catch (Exception e) {
            // a telephone without a file chooser
            FileLog.e(e);
            toast(getString(R.string.ForkExportSaveFailed));
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        Uri uri = requestCode == REQUEST_SAVE && resultCode == Activity.RESULT_OK && data != null
                ? data.getData() : null;
        File ready = uri != null ? TakeoutExport.ready(currentAccount) : null;
        if (ready == null) {
            return;
        }
        ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
        Utilities.globalQueue.postRunnable(() -> {
            boolean saved = false;
            try (InputStream in = new FileInputStream(ready); OutputStream out = resolver.openOutputStream(uri, "w")) {
                if (out != null) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                    saved = true;
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            boolean done = saved;
            AndroidUtilities.runOnUIThread(() -> {
                if (done) {
                    // one copy where the owner put it is enough
                    TakeoutExport.discard();
                }
                toast(getString(done ? R.string.ForkExportSaved : R.string.ForkExportSaveFailed));
            });
        });
    }

    private static void toast(CharSequence text) {
        Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }
}
