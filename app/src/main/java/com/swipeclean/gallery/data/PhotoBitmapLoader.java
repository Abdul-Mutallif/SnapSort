package com.swipeclean.gallery.data;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import com.swipeclean.gallery.model.PhotoItem;

import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * High-speed LRU bitmap cache and multi-threaded subsampled decoder with lookahead prefetch
 * plus tiny blurred ambient fill generation for edge-to-edge card presentation.
 */
public final class PhotoBitmapLoader {
    public interface BitmapCallback {
        void onBitmapReady(Bitmap bitmap);
    }

    private static final int AMBIENT_BLUR_MAX_EDGE = 48;
    private static volatile PhotoBitmapLoader instance;

    private final LruCache<String, Bitmap> cache;
    private final LruCache<Long, Bitmap> ambientBlurCache;
    private final ExecutorService foregroundPool;
    private final ExecutorService prefetchPool;
    private final Handler mainHandler;
    private final Set<String> inFlightKeys = Collections.synchronizedSet(new HashSet<>());

    private PhotoBitmapLoader() {
        long maxMemoryKb = Runtime.getRuntime().maxMemory() / 1024L;
        int cacheSizeKb = (int) Math.min(96L * 1024L, Math.max(16L * 1024L, maxMemoryKb / 6L));
        cache = new LruCache<String, Bitmap>(cacheSizeKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
        ambientBlurCache = new LruCache<Long, Bitmap>(64);
        foregroundPool = Executors.newFixedThreadPool(2);
        prefetchPool = Executors.newFixedThreadPool(2);
        mainHandler = new Handler(Looper.getMainLooper());
    }

    public static PhotoBitmapLoader getInstance() {
        if (instance == null) {
            synchronized (PhotoBitmapLoader.class) {
                if (instance == null) {
                    instance = new PhotoBitmapLoader();
                }
            }
        }
        return instance;
    }

    private static String cacheKey(long id, int maxEdgePx) {
        return id + "@" + maxEdgePx;
    }

    public void loadInto(
            Context context,
            PhotoItem item,
            int maxEdgePx,
            ImageView target,
            Runnable onLoaded) {
        loadIntoWithAmbient(context, item, maxEdgePx, target, null, onLoaded);
    }

    /**
     * Loads the main sharp bitmap into target and an ultra-smooth blurred ambient fill into ambientTarget.
     */
    public void loadIntoWithAmbient(
            Context context,
            PhotoItem item,
            int maxEdgePx,
            ImageView target,
            ImageView ambientTarget,
            Runnable onLoaded) {
        if (item == null || target == null) {
            return;
        }
        String key = cacheKey(item.id, maxEdgePx);
        target.setTag(key);
        if (ambientTarget != null) {
            ambientTarget.setTag(key);
        }

        Bitmap cached = cache.get(key);
        Bitmap cachedAmbient = ambientBlurCache.get(item.id);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            if (ambientTarget != null) {
                if (cachedAmbient != null && !cachedAmbient.isRecycled()) {
                    ambientTarget.setImageBitmap(cachedAmbient);
                } else {
                    Bitmap ambient = createAmbientBlur(cached);
                    if (ambient != null) {
                        ambientBlurCache.put(item.id, ambient);
                        ambientTarget.setImageBitmap(ambient);
                    } else {
                        ambientTarget.setImageDrawable(null);
                    }
                }
            }
            if (onLoaded != null) {
                onLoaded.run();
            }
            return;
        }

        target.setImageDrawable(null);
        if (ambientTarget != null) {
            ambientTarget.setImageDrawable(null);
        }
        Context appContext = context.getApplicationContext();
        foregroundPool.execute(() -> {
            Bitmap decoded = getOrDecode(appContext, item, maxEdgePx, key);
            Bitmap ambient = decoded != null ? getOrCreateAmbient(item.id, decoded) : null;
            mainHandler.post(() -> {
                if (!key.equals(target.getTag())) {
                    return;
                }
                if (decoded != null && !decoded.isRecycled()) {
                    target.setImageBitmap(decoded);
                }
                if (ambientTarget != null && key.equals(ambientTarget.getTag())) {
                    if (ambient != null && !ambient.isRecycled()) {
                        ambientTarget.setImageBitmap(ambient);
                    }
                }
                if (onLoaded != null) {
                    onLoaded.run();
                }
            });
        });
    }

    public void loadAsync(Context context, PhotoItem item, int maxEdgePx, BitmapCallback callback) {
        if (item == null) {
            callback.onBitmapReady(null);
            return;
        }
        String key = cacheKey(item.id, maxEdgePx);
        Bitmap cached = cache.get(key);
        if (cached != null && !cached.isRecycled()) {
            callback.onBitmapReady(cached);
            return;
        }
        Context appContext = context.getApplicationContext();
        foregroundPool.execute(() -> {
            Bitmap decoded = getOrDecode(appContext, item, maxEdgePx, key);
            mainHandler.post(() -> callback.onBitmapReady(decoded));
        });
    }

    public void prefetch(Context context, List<PhotoItem> upcoming, int maxEdgePx) {
        if (upcoming == null || upcoming.isEmpty()) {
            return;
        }
        Context appContext = context.getApplicationContext();
        for (PhotoItem item : upcoming) {
            if (item == null) continue;
            String key = cacheKey(item.id, maxEdgePx);
            if (cache.get(key) != null || !inFlightKeys.add(key)) {
                continue;
            }
            prefetchPool.execute(() -> {
                try {
                    if (cache.get(key) == null) {
                        Bitmap decoded = decodeSampledBitmap(appContext, item, maxEdgePx);
                        if (decoded != null) {
                            cache.put(key, decoded);
                            getOrCreateAmbient(item.id, decoded);
                        }
                    }
                } finally {
                    inFlightKeys.remove(key);
                }
            });
        }
    }

    public void evictPhoto(long id) {
        ambientBlurCache.remove(id);
        for (String key : cache.snapshot().keySet()) {
            if (key.startsWith(id + "@")) {
                cache.remove(key);
            }
        }
    }

    private Bitmap getOrDecode(Context context, PhotoItem item, int maxEdgePx, String key) {
        Bitmap existing = cache.get(key);
        if (existing != null && !existing.isRecycled()) {
            return existing;
        }
        Bitmap decoded = decodeSampledBitmap(context, item, maxEdgePx);
        if (decoded != null) {
            cache.put(key, decoded);
        }
        return decoded;
    }

    private Bitmap getOrCreateAmbient(long id, Bitmap decoded) {
        Bitmap existing = ambientBlurCache.get(id);
        if (existing != null && !existing.isRecycled()) {
            return existing;
        }
        Bitmap created = createAmbientBlur(decoded);
        if (created != null) {
            ambientBlurCache.put(id, created);
        }
        return created;
    }

    /**
     * Scales source to ~48px longest edge and applies fast 2-pass separable box blur.
     * Upscaled by GPU bilinear filtering in ImageView, this yields a soft creamy blur in <0.2ms.
     */
    public static Bitmap createAmbientBlur(Bitmap src) {
        if (src == null || src.isRecycled() || src.getWidth() < 4 || src.getHeight() < 4) {
            return null;
        }
        try {
            int srcW = src.getWidth();
            int srcH = src.getHeight();
            int longest = Math.max(srcW, srcH);
            float scale = Math.min(1f, (float) AMBIENT_BLUR_MAX_EDGE / (float) longest);
            int w = Math.max(6, Math.round(srcW * scale));
            int h = Math.max(6, Math.round(srcH * scale));

            Bitmap tiny = Bitmap.createScaledBitmap(src, w, h, true);
            if (tiny.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap copy = tiny.copy(Bitmap.Config.ARGB_8888, true);
                if (tiny != src) tiny.recycle();
                tiny = copy;
            } else if (tiny == src) {
                tiny = src.copy(Bitmap.Config.ARGB_8888, true);
            }
            if (tiny == null) return null;

            int[] pixels = new int[w * h];
            int[] scratch = new int[w * h];
            tiny.getPixels(pixels, 0, w, 0, 0, w, h);

            for (int pass = 0; pass < 2; pass++) {
                blurHorizontal(pixels, scratch, w, h, 3);
                blurVertical(scratch, pixels, w, h, 3);
            }

            tiny.setPixels(pixels, 0, w, 0, 0, w, h);
            return tiny;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void blurHorizontal(int[] src, int[] dst, int w, int h, int radius) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int rSum = 0, gSum = 0, bSum = 0, count = 0;
                int xStart = Math.max(0, x - radius);
                int xEnd = Math.min(w - 1, x + radius);
                for (int kx = xStart; kx <= xEnd; kx++) {
                    int c = src[row + kx];
                    rSum += (c >> 16) & 0xFF;
                    gSum += (c >> 8) & 0xFF;
                    bSum += c & 0xFF;
                    count++;
                }
                dst[row + x] = (0xFF << 24)
                        | ((rSum / count) << 16)
                        | ((gSum / count) << 8)
                        | (bSum / count);
            }
        }
    }

    private static void blurVertical(int[] src, int[] dst, int w, int h, int radius) {
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                int rSum = 0, gSum = 0, bSum = 0, count = 0;
                int yStart = Math.max(0, y - radius);
                int yEnd = Math.min(h - 1, y + radius);
                for (int ky = yStart; ky <= yEnd; ky++) {
                    int c = src[ky * w + x];
                    rSum += (c >> 16) & 0xFF;
                    gSum += (c >> 8) & 0xFF;
                    bSum += c & 0xFF;
                    count++;
                }
                dst[y * w + x] = (0xFF << 24)
                        | ((rSum / count) << 16)
                        | ((gSum / count) << 8)
                        | (bSum / count);
            }
        }
    }

    private static Bitmap decodeSampledBitmap(Context context, PhotoItem item, int maxEdgePx) {
        Uri uri = MediaRepository.uriForId(item.id);
        ContentResolver resolver = context.getContentResolver();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(resolver, uri);
                return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int srcW = info.getSize().getWidth();
                    int srcH = info.getSize().getHeight();
                    int longest = Math.max(srcW, srcH);
                    if (longest > maxEdgePx && longest > 0) {
                        float scale = (float) maxEdgePx / (float) longest;
                        int targetW = Math.max(1, Math.round(srcW * scale));
                        int targetH = Math.max(1, Math.round(srcH * scale));
                        decoder.setTargetSize(targetW, targetH);
                    }
                });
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

            int sampleSize = 1;
            int longest = Math.max(bounds.outWidth, bounds.outHeight);
            while ((longest / sampleSize) > maxEdgePx * 2) {
                sampleSize *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp;
            try (InputStream is = resolver.openInputStream(uri)) {
                if (is == null) return null;
                bmp = BitmapFactory.decodeStream(is, null, opts);
            }
            if (bmp == null) return null;

            if (item.orientationDegrees != 0) {
                Matrix m = new Matrix();
                m.postRotate(item.orientationDegrees);
                Bitmap rotated = Bitmap.createBitmap(
                        bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (rotated != bmp) {
                    bmp.recycle();
                }
                return rotated;
            }
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
