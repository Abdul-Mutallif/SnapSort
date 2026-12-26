package com.swipeclean.gallery;

import com.swipeclean.gallery.data.DocumentDetector;
import com.swipeclean.gallery.data.DuplicateDetector;
import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DocumentDetectorTest {

    private static PhotoItem doc(long id, String name, long dateSec, long sizeBytes, String mime) {
        return new PhotoItem(
                id,
                "content://docs/" + id,
                name,
                "dl",
                "Downloads",
                dateSec,
                sizeBytes,
                0,
                0,
                0,
                WorkspaceMode.DOCUMENTS,
                0L,
                mime,
                0,
                "");
    }

    @Test
    public void digestIsDeterministicAndDistinguishesDifferentBytes() {
        byte[] a = "SnapSort exact document payload".getBytes(StandardCharsets.UTF_8);
        byte[] b = "SnapSort different payload!".getBytes(StandardCharsets.UTF_8);

        String h1 = DocumentDetector.computeDigestFromStream(new ByteArrayInputStream(a), a.length);
        String h2 = DocumentDetector.computeDigestFromStream(new ByteArrayInputStream(a), a.length);
        String h3 = DocumentDetector.computeDigestFromStream(new ByteArrayInputStream(b), b.length);

        assertNotNull(h1);
        assertEquals(h1, h2);
        assertFalse(h1.equals(h3));
    }

    @Test
    public void buildDocumentDuplicateDeckGroupsExactMatchesAndKeptReferences() {
        PhotoItem pdfOrig = doc(1, "invoice.pdf", 1700000010L, 42000L, "application/pdf");
        PhotoItem pdfCopy = doc(2, "invoice (1).pdf", 1700000050L, 42000L, "application/pdf");
        PhotoItem apkUnique = doc(3, "app-release.apk", 1700000080L, 8400000L, "application/vnd.android.package-archive");
        PhotoItem dupOfKept = doc(4, "ticket_copy.pdf", 1700000090L, 12000L, "application/pdf");
        PhotoItem keptRef = doc(5, "ticket.pdf", 1700000020L, 12000L, "application/pdf");

        Map<Long, String> hashes = new HashMap<>();
        hashes.put(1L, "aaaa1111");
        hashes.put(2L, "aaaa1111");
        hashes.put(3L, "bbbb2222");
        hashes.put(4L, "cccc3333");
        hashes.put(5L, "cccc3333");

        DuplicateDetector.DuplicateResult result = DocumentDetector.buildDocumentDuplicateDeck(
                Arrays.asList(pdfOrig, pdfCopy, apkUnique, dupOfKept),
                Collections.singletonList(keptRef),
                hashes);

        assertEquals(Arrays.asList(pdfOrig, pdfCopy, dupOfKept), result.orderedDuplicates);
        assertEquals("Match 1/2", result.badgeLabels.get(pdfOrig.id));
        assertEquals("Match 2/2", result.badgeLabels.get(pdfCopy.id));
        assertEquals("Exact duplicate", result.badgeLabels.get(dupOfKept.id));
        assertNull(result.compareTargets.get(pdfOrig.id));
        assertEquals(pdfOrig, result.compareTargets.get(pdfCopy.id));
        assertEquals(keptRef, result.compareTargets.get(dupOfKept.id));
    }

    @Test
    public void supportedDocumentExtensionDetectionWorksAcrossCommonTypes() {
        assertTrue(MediaRepository.isSupportedDocument("notes.pdf", "application/pdf"));
        assertTrue(MediaRepository.isSupportedDocument("SnapSort-v1.1.0.apk", "application/octet-stream"));
        assertTrue(MediaRepository.isSupportedDocument("report.docx", ""));
        assertTrue(MediaRepository.isSupportedDocument("budget.xlsx", ""));
        assertFalse(MediaRepository.isSupportedDocument("backup.zip", "application/zip"));
        assertFalse(MediaRepository.isSupportedDocument("archive.rar", ""));
        assertFalse(MediaRepository.isSupportedDocument("vacation.jpg", "image/jpeg"));
        assertFalse(MediaRepository.isSupportedDocument("clip.mp4", "video/mp4"));
        assertFalse(MediaRepository.isSupportedDocument("notes.txt", "text/plain"));
        assertFalse(MediaRepository.isSupportedDocument("CRASH.TXT", ""));
        assertFalse(MediaRepository.isSupportedDocument("debug.log", "text/plain"));
        assertFalse(MediaRepository.isSupportedDocument("app.LOG", "application/octet-stream"));
        assertFalse(MediaRepository.isSupportedDocument("data.csv", "text/csv"));
        assertFalse(MediaRepository.isSupportedDocument("readme.md", "text/markdown"));
        assertFalse(MediaRepository.isSupportedDocument("config.json", "application/json"));
    }
}
