package com.swipeclean.gallery.data;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.util.Size;

import com.swipeclean.gallery.model.PhotoItem;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fast on-device image analyzer computing Laplacian sharpness variance and mean luminance
 * in a single pass on ~128px thumbnails.
 */
public final class BlurDetector {
    public static final float BLURRY_SUSPECT_THRESHOLD = 135.0f;
    public static final float DARK_LUMA_THRESHOLD = 28.0f;
    private static final int THUMB_TARGET_PX = 128;

    public static final class ImageMetrics {
        public final float sharpness;
        public final float meanLuma;

        public ImageMetrics(float sharpness, float meanLuma) {
            this.sharpness = sharpness;
            this.meanLuma = meanLuma;
        }
    }

    public interface ScanListener {
        void onProgress(int completed, int total);
        void onFinished(Map<Long, ImageMetrics> newMetrics, boolean cancelled);
    }

    private BlurDetector() {}

    /**
     * Pure-Java single-pass sharpness (Laplacian variance) + mean luminance calculation.
     * Returns null if image is null or smaller than 4x4.
     */
    public static ImageMetrics computeMetrics(int[] argbPixels, int width, int height) {
        if (argbPixels == null || width < 4 || height < 4 || argbPixels.length < width * height) {
            return null;
        }

        int totalPixels = width * height;
        int[] luma = new int[totalPixels];
        long lumaSum = 0L;
        for (int i = 0; i < totalPixels; i++) {
            int c = argbPixels[i];
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            int y = (r * 77 + g * 150 + b * 29) >> 8;
            luma[i] = y;
            lumaSum += y;
        }
        float meanLuma = (float) ((double) lumaSum / totalPixels);

        double sum = 0.0;
        double sumSq = 0.0;
        int count = 0;

        for (int y = 1; y < height - 1; y++) {
            int row = y * width;
            for (int x = 1; x < width - 1; x++) {
                int idx = row + x;
                int lap = (luma[idx] << 2)
                        - luma[idx - 1]
                        - luma[idx + 1]
                        - luma[idx - width]
                        - luma[idx + width];
                sum += lap;
                sumSq += (double) lap * lap;
                count++;
            }
        }

        if (count <= 0) {
            return null;
        }
        double mean = sum / count;
        double variance = (sumSq / count) - (mean * mean);
        return new ImageMetrics((float) Math.max(0.0, variance), meanLuma);
    }

    public static float computeLaplacianVariance(int[] argbPixels, int width, int height) {
        ImageMetrics metrics = computeMetrics(argbPixels, width, height);
        return metrics != null ? metrics.sharpness : -1f;
    }

    public static boolean isBlurrySuspect(float sharpness) {
        return sharpness >= 0f && sharpness < BLURRY_SUSPECT_THRESHOLD;
    }

    public static boolean isDarkPocketShot(float meanLuma) {
        return meanLuma >= 0f && meanLuma < DARK_LUMA_THRESHOLD;
    }

    public static boolean isDarkOrLowDetail(float sharpness, float meanLuma) {
        return isBlurrySuspect(sharpness) || isDarkPocketShot(meanLuma);
    }

    public static ImageMetrics measurePhotoMetrics(Context context, PhotoItem item) {
        if (item == null) {
            return null;
        }
        Bitmap thumb = decodeSmallThumbnail(context, item.id);
        if (thumb == null) {
            return null;
        }
        try {
            Bitmap argb = thumb;
            if (thumb.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap copy = thumb.copy(Bitmap.Config.ARGB_8888, false);
                if (copy != null) {
                    argb = copy;
                }
            }
            int w = argb.getWidth();
            int h = argb.getHeight();
            if (w < 4 || h < 4) {
                if (argb != thumb) argb.recycle();
                return null;
            }
            int[] pixels = new int[w * h];
            argb.getPixels(pixels, 0, w, 0, 0, w, h);
            if (argb != thumb) {
                argb.recycle();
            }
            return computeMetrics(pixels, w, h);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (!thumb.isRecycled()) {
                thumb.recycle();
            }
        }
    }

    private static Bitmap decodeSmallThumbnail(Context context, long photoId) {
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        Uri uri = MediaRepository.uriForId(photoId);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Bitmap bmp = resolver.loadThumbnail(uri, new Size(THUMB_TARGET_PX, THUMB_TARGET_PX), null);
                if (bmp != null) {
                    return downscaleIfNeeded(bmp);
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = resolver.openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int longest = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while ((longest / sample) > THUMB_TARGET_PX * 2) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream is = resolver.openInputStream(uri)) {
                if (is == null) return null;
                Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
                return bmp != null ? downscaleIfNeeded(bmp) : null;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap downscaleIfNeeded(Bitmap src) {
        int longest = Math.max(src.getWidth(), src.getHeight());
        if (longest <= THUMB_TARGET_PX + 32) {
            return src;
        }
        float scale = (float) THUMB_TARGET_PX / (float) longest;
        int w = Math.max(4, Math.round(src.getWidth() * scale));
        int h = Math.max(4, Math.round(src.getHeight() * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
        if (scaled != src) {
            src.recycle();
        }
        return scaled;
    }

    public static ScanHandle scanBatch(Context context, List<PhotoItem> targets, ScanListener listener) {
        ScanHandle handle = new ScanHandle();
        if (targets == null || targets.isEmpty()) {
            listener.onFinished(Collections.emptyMap(), false);
            return handle;
        }

        Context appCtx = context.getApplicationContext();
        int total = targets.size();
        int threads = Math.min(3, Math.max(1, total));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        Map<Long, ImageMetrics> results = Collections.synchronizedMap(new HashMap<>(total));
        AtomicInteger completed = new AtomicInteger(0);
        AtomicInteger remaining = new AtomicInteger(total);
        List<PhotoItem> copy = new ArrayList<>(targets);

        for (PhotoItem item : copy) {
            pool.execute(() -> {
                try {
                    if (!handle.cancelled.get()) {
                        ImageMetrics metrics = measurePhotoMetrics(appCtx, item);
                        if (metrics != null) {
                            results.put(item.id, metrics);
                        }
                    }
                } finally {
                    int done = completed.incrementAndGet();
                    if (!handle.cancelled.get() && (done % 8 == 0 || done == total)) {
                        listener.onProgress(done, total);
                    }
                    if (remaining.decrementAndGet() == 0) {
                        pool.shutdown();
                        listener.onFinished(new HashMap<>(results), handle.cancelled.get());
                    }
                }
            });
        }
        return handle;
    }

    public static final class ScanHandle {
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        public void cancel() {
            cancelled.set(true);
        }
    }
}
