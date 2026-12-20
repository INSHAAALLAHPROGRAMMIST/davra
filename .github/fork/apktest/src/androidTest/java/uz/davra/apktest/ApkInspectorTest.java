package uz.davra.apktest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.telegram.fork.ApkGuard;
import org.telegram.fork.ApkInspector;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.EnumSet;

/** Reads the sample application from its file, the way a downloaded file is read. */
@RunWith(AndroidJUnit4.class)
public class ApkInspectorTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    /** A copy outside the installed place, under a name a chat might use. */
    private File copy(String name, int limit) throws IOException {
        File result = new File(context.getCacheDir(), name);
        try (InputStream in = new FileInputStream(context.getApplicationInfo().sourceDir);
             OutputStream out = new FileOutputStream(result)) {
            byte[] buffer = new byte[4096];
            int left = limit;
            int read;
            while (left > 0 && (read = in.read(buffer, 0, Math.min(buffer.length, left))) > 0) {
                out.write(buffer, 0, read);
                left -= read;
            }
        }
        return result;
    }

    @Test
    public void readsTheSample() throws IOException {
        ApkInspector.Info info = ApkInspector.inspect(context, copy("Sud chaqiruvi.apk", Integer.MAX_VALUE));
        assertNotNull(info);
        assertEquals("uz.davra.apktest", info.packageName);
        assertEquals("Namuna ilova", info.label);
        assertEquals("1.2.3", info.versionName);
        assertEquals(7, info.versionCode);
        assertEquals(1, info.certificates.size());
        assertEquals(32 * 3 - 1, info.certificates.get(0).length());
        assertEquals(EnumSet.of(ApkGuard.Risk.SMS, ApkGuard.Risk.ACCESSIBILITY, ApkGuard.Risk.NOTIFICATIONS,
                        ApkGuard.Risk.ADMIN, ApkGuard.Risk.OVERLAY, ApkGuard.Risk.CONTACTS),
                ApkGuard.risks(info.permissions, info.guards));
    }

    @Test
    public void brokenFilesAreUnreadable() throws IOException {
        File text = new File(context.getCacheDir(), "not-an-apk.apk");
        try (OutputStream out = new FileOutputStream(text)) {
            out.write("not an application".getBytes("UTF-8"));
        }
        assertNull(ApkInspector.inspect(context, text));
        assertNull(ApkInspector.inspect(context, copy("half.apk", 1000)));
        File empty = copy("empty.apk", 0);
        assertTrue(empty.exists());
        assertNull(ApkInspector.inspect(context, empty));
        assertNull(ApkInspector.inspect(context, new File(context.getCacheDir(), "missing.apk")));
    }
}
