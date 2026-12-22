package com.swipeclean.gallery;

import com.swipeclean.gallery.util.FormatUtils;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FormatUtilsTest {

    @Test
    public void formatBytesHandlesAllRanges() {
        assertEquals("0 B", FormatUtils.formatBytes(-5));
        assertEquals("512 B", FormatUtils.formatBytes(512));
        assertEquals("2 KB", FormatUtils.formatBytes(2048));
        assertEquals("3.5 MB", FormatUtils.formatBytes((long) (3.5 * 1024 * 1024)));
        assertEquals("1.25 GB", FormatUtils.formatBytes((long) (1.25 * 1024 * 1024 * 1024)));
    }

    @Test
    public void serializeAndParseIdsPreservesOrderAndIgnoresBadTokens() {
        List<Long> original = Arrays.asList(42L, 7L, 9999999999L, 15L);
        String encoded = FormatUtils.serializeIds(original);
        assertEquals("42,7,9999999999,15", encoded);
        assertEquals(original, FormatUtils.parseIds(encoded));

        assertTrue(FormatUtils.parseIds("").isEmpty());
        assertTrue(FormatUtils.parseIds(null).isEmpty());
        assertEquals(Collections.singletonList(12L), FormatUtils.parseIds("bad, 12 , ,xyz"));
    }

    @Test
    public void durationResolutionAndStableIdHelpersWork() {
        assertEquals("0:00", FormatUtils.formatDurationMs(0));
        assertEquals("0:42", FormatUtils.formatDurationMs(42100L));
        assertEquals("1:05:09", FormatUtils.formatDurationMs((3600 + 5 * 60 + 9) * 1000L));

        assertEquals("4K", FormatUtils.formatResolutionTag(3840, 2160));
        assertEquals("1080p", FormatUtils.formatResolutionTag(1080, 1920));
        assertEquals("720p", FormatUtils.formatResolutionTag(1280, 720));

        long a = FormatUtils.stableIdForKey("content://tree/Download/doc1.pdf");
        long b = FormatUtils.stableIdForKey("content://tree/Download/doc2.pdf");
        assertTrue(a > 0L && b > 0L && a != b);
        assertEquals(a, FormatUtils.stableIdForKey("content://tree/Download/doc1.pdf"));
    }
}
