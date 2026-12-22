package com.swipeclean.gallery;

import com.swipeclean.gallery.data.DuplicateDetector;
import com.swipeclean.gallery.model.PhotoItem;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DuplicateDetectorTest {

    private static PhotoItem photo(long id, String bucketId, long dateSec, long bytes, int w, int h) {
        return new PhotoItem(
                id,
                "content://media/external/images/media/" + id,
                "IMG_" + id + ".jpg",
                bucketId,
                bucketId,
                dateSec,
                bytes,
                0,
                w,
                h);
    }

    private static int[] horizontalGradientPixels(int width, int height, boolean reverse) {
        int[] px = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int v = (width <= 1) ? 128 : (x * 255) / (width - 1);
                if (reverse) {
                    v = 255 - v;
                }
                px[y * width + x] = (0xFF << 24) | (v << 16) | (v << 8) | v;
            }
        }
        return px;
    }

    @Test
    public void computeDHashIsScaleInvariantAndDistinguishesOppositeGradients() {
        long hSmall = DuplicateDetector.computeDHash(horizontalGradientPixels(18, 16, false), 18, 16);
        long hLarge = DuplicateDetector.computeDHash(horizontalGradientPixels(36, 32, false), 36, 32);
        long hReverse = DuplicateDetector.computeDHash(horizontalGradientPixels(18, 16, true), 18, 16);

        assertEquals(0, DuplicateDetector.hammingDistance(hSmall, hLarge));
        assertTrue(DuplicateDetector.hammingDistance(hSmall, hReverse) >= 56);
    }

    @Test
    public void areSimilarHandlesExactBurstAndAspectGuards() {
        PhotoItem base = photo(1, "cam", 1700000100L, 4000, 1080, 1920);
        PhotoItem daysLaterSameAspect = photo(2, "dl", 1700900100L, 4000, 1080, 1920);
        PhotoItem burstSameBucket = photo(3, "cam", 1700000105L, 4100, 1080, 1920);
        PhotoItem lateBurst = photo(4, "cam", 1700000200L, 4100, 1080, 1920);
        PhotoItem otherFolderBurst = photo(5, "ss", 1700000105L, 4100, 1080, 1920);
        PhotoItem flippedOrientation = photo(6, "cam", 1700000101L, 4000, 1920, 1080);

        long hBase = 0x1122334455667788L;
        // 10 flipped bits -> exceeds EXACT (6) but within BURST (12)
        long hBurst = hBase ^ 0x00000000000003FFL;
        assertEquals(10, DuplicateDetector.hammingDistance(hBase, hBurst));

        assertTrue(DuplicateDetector.areSimilar(base, hBase, daysLaterSameAspect, hBase ^ 0x7L));
        assertTrue(DuplicateDetector.areSimilar(base, hBase, burstSameBucket, hBurst));
        assertFalse(DuplicateDetector.areSimilar(base, hBase, lateBurst, hBurst));
        assertFalse(DuplicateDetector.areSimilar(base, hBase, otherFolderBurst, hBurst));
        assertFalse(DuplicateDetector.areSimilar(base, hBase, flippedOrientation, hBase));
    }

    @Test
    public void buildDuplicateDeckGroupsClustersAndMatchesKeptPhotos() {
        PhotoItem pSmall = photo(10, "cam", 1700000010L, 1500, 1080, 1920);
        PhotoItem pLarge = photo(11, "cam", 1700000012L, 4500, 1080, 1920);
        PhotoItem pUnique = photo(12, "cam", 1700000050L, 3000, 1080, 1920);
        PhotoItem pSimilarToKept = photo(13, "cam", 1700000090L, 2800, 1080, 1920);
        PhotoItem keptRef = photo(99, "cam", 1700000085L, 3200, 1080, 1920);

        Map<Long, Long> hashes = new HashMap<>();
        hashes.put(10L, 0x0F0F0F0F0F0F0F0FL);
        hashes.put(11L, 0x0F0F0F0F0F0F0F0EL); // 1 bit off
        hashes.put(12L, 0xF0F0F0F0F0F0F0F0L); // completely opposite
        hashes.put(13L, 0x0000FFFF0000FFFFL);
        hashes.put(99L, 0x0000FFFF0000FFFEL); // matches pSimilarToKept

        DuplicateDetector.DuplicateResult res = DuplicateDetector.buildDuplicateDeck(
                Arrays.asList(pSmall, pLarge, pUnique, pSimilarToKept),
                Collections.singletonList(keptRef),
                hashes);

        // Largest in cluster (pLarge) comes before pSmall, followed by kept-match; pUnique omitted
        assertEquals(Arrays.asList(pLarge, pSmall, pSimilarToKept), res.orderedDuplicates);
        assertEquals("Match 1/2", res.badgeLabels.get(pLarge.id));
        assertEquals("Match 2/2", res.badgeLabels.get(pSmall.id));
        assertEquals("Similar to kept", res.badgeLabels.get(pSimilarToKept.id));
        assertNull(res.compareTargets.get(pLarge.id));
        assertEquals(pLarge, res.compareTargets.get(pSmall.id));
        assertEquals(keptRef, res.compareTargets.get(pSimilarToKept.id));
    }

    @Test
    public void areSimilarRespectsVideoDurationProximityGuard() {
        PhotoItem vidA = new PhotoItem(
                100, "content://vid/100", "VID_1.mp4", "cam", "Camera",
                1700000100L, 9000000L, 0, 1080, 1920,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 15000L, "video/mp4", 0, "");
        PhotoItem vidSimilarDur = new PhotoItem(
                101, "content://vid/101", "VID_2.mp4", "cam", "Camera",
                1700000110L, 9200000L, 0, 1080, 1920,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 16200L, "video/mp4", 0, "");
        PhotoItem vidDifferentDur = new PhotoItem(
                102, "content://vid/102", "VID_3.mp4", "cam", "Camera",
                1700000120L, 19200000L, 0, 1080, 1920,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 45000L, "video/mp4", 0, "");
        PhotoItem photoSameHash = photo(103, "cam", 1700000100L, 500000L, 1080, 1920);

        long h = 0x123456789ABCDEF0L;
        assertTrue(DuplicateDetector.areSimilar(vidA, h, vidSimilarDur, h));
        assertFalse(DuplicateDetector.areSimilar(vidA, h, vidDifferentDur, h));
        assertFalse(DuplicateDetector.areSimilar(vidA, h, photoSameHash, h));
    }
}
