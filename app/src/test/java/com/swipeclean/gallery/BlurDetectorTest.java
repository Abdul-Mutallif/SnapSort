package com.swipeclean.gallery;

import com.swipeclean.gallery.data.BlurDetector;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BlurDetectorTest {

    @Test
    public void flatAndSmoothImagesScoreLowAndFlagAsBlurry() {
        int w = 32;
        int h = 32;
        int[] flatPixels = new int[w * h];
        for (int i = 0; i < flatPixels.length; i++) {
            flatPixels[i] = 0xFF808080;
        }
        float flatScore = BlurDetector.computeLaplacianVariance(flatPixels, w, h);
        assertEquals(0L, Math.round(flatScore));
        assertTrue(BlurDetector.isBlurrySuspect(flatScore));

        int[] smoothPixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = 60 + x * 3;
                smoothPixels[y * w + x] = (0xFF << 24) | (v << 16) | (v << 8) | v;
            }
        }
        float smoothScore = BlurDetector.computeLaplacianVariance(smoothPixels, w, h);
        assertTrue(BlurDetector.isBlurrySuspect(smoothScore));
    }

    @Test
    public void darkPocketFramesAreDetectedByMeanLuma() {
        int w = 24;
        int h = 24;
        int[] darkPixels = new int[w * h];
        for (int i = 0; i < darkPixels.length; i++) {
            darkPixels[i] = 0xFF0A0A0A; // ~10 luma
        }
        BlurDetector.ImageMetrics metrics = BlurDetector.computeMetrics(darkPixels, w, h);
        assertNotNull(metrics);
        assertTrue(BlurDetector.isDarkPocketShot(metrics.meanLuma));
        assertTrue(BlurDetector.isDarkOrLowDetail(metrics.sharpness, metrics.meanLuma));
    }

    @Test
    public void sharpHighContrastEdgesScoreHighAndNotBlurry() {
        int w = 32;
        int h = 32;
        int[] sharpPixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean white = ((x / 2) + (y / 2)) % 2 == 0;
                sharpPixels[y * w + x] = white ? 0xFFFFFFFF : 0xFF101010;
            }
        }
        BlurDetector.ImageMetrics metrics = BlurDetector.computeMetrics(sharpPixels, w, h);
        assertNotNull(metrics);
        assertTrue(metrics.sharpness > 500f);
        assertFalse(BlurDetector.isBlurrySuspect(metrics.sharpness));
        assertFalse(BlurDetector.isDarkPocketShot(metrics.meanLuma));
        assertFalse(BlurDetector.isDarkOrLowDetail(metrics.sharpness, metrics.meanLuma));
    }

    @Test
    public void tinyOrNullInputReturnsInvalid() {
        assertNull(BlurDetector.computeMetrics(null, 10, 10));
        assertNull(BlurDetector.computeMetrics(new int[4], 2, 2));
        assertTrue(BlurDetector.computeLaplacianVariance(null, 10, 10) < 0f);
    }
}
