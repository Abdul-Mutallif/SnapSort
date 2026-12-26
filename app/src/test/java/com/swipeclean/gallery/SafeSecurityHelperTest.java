package com.swipeclean.gallery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.swipeclean.gallery.util.SafeSecurityHelper;

import org.junit.Test;

import java.io.File;

public class SafeSecurityHelperTest {

    @Test
    public void sanitizeFilenameStripsBidiSpoofingAndControlChars() {
        String spoofed = "statement_\u202Efdp.apk\u0000\n";
        assertEquals("statement_fdp.apk", SafeSecurityHelper.sanitizeFilename(spoofed));
    }

    @Test
    public void sanitizeDisplayTextPreservesNewlinesWhenRequested() {
        String snippet = "Line one\n\u202ELine two\t\u0007end";
        assertEquals("Line one\nLine two end", SafeSecurityHelper.sanitizeDisplayText(snippet, 128, true));
    }

    @Test
    public void sanitizeFilenameTruncatesExcessivelyLongInput() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            sb.append('a');
        }
        assertEquals(SafeSecurityHelper.MAX_FILENAME_LENGTH, SafeSecurityHelper.sanitizeFilename(sb.toString()).length());
    }

    @Test
    public void isSafeExternalFilePathRejectsPrivateDataAndTraversal() throws Exception {
        File tmpRoot = new File(System.getProperty("java.io.tmpdir"), "snapsort_sec_test");
        File privateDir = new File(tmpRoot, "app_private");
        File externalFile = new File(tmpRoot, "Downloads/report.pdf");
        File insidePrivate = new File(privateDir, "shared_prefs/state.xml");

        assertTrue(SafeSecurityHelper.isSafeExternalFilePath(externalFile.getAbsolutePath(), privateDir.getAbsolutePath()));
        assertFalse(SafeSecurityHelper.isSafeExternalFilePath(insidePrivate.getAbsolutePath(), privateDir.getAbsolutePath()));
        assertFalse(SafeSecurityHelper.isSafeExternalFilePath("/storage/emulated/0/../data/secret", privateDir.getAbsolutePath()));
        assertFalse(SafeSecurityHelper.isSafeExternalFilePath("/data/data/com.swipeclean.gallery/files/key", privateDir.getAbsolutePath()));
        assertFalse(SafeSecurityHelper.isSafeExternalFilePath("/storage/test.pdf\u0000.jpg", privateDir.getAbsolutePath()));
    }
}
