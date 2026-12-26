package com.swipeclean.gallery.data;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * High-speed LRU bitmap cache and multi-threaded decoder supporting Images, Video thumbnails,
 * APK app icons, and native PDF inspection & rendering with zero external dependencies.
 */
public final class PhotoBitmapLoader {
    public interface BitmapCallback {
        void onBitmapReady(Bitmap bitmap);
    }

    public interface ColorCallback {
        void onColorReady(int mutedTintColor);
    }

    public interface ApkCallback {
        void onApkInfoReady(ApkInfo info);
    }

    public static final class PdfInspectResult {
        public final int pageCount;
        public final boolean locked;

        public PdfInspectResult(int pageCount, boolean locked) {
            this.pageCount = pageCount;
            this.locked = locked;
        }
    }

    public static final class ApkInfo {
        public final Bitmap icon;
        public final String appLabel;
        public final String versionName;

        public ApkInfo(Bitmap icon, String appLabel, String versionName) {
            this.icon = icon;
            this.appLabel = appLabel != null ? appLabel : "";
            this.versionName = versionName != null ? versionName : "";
        }

        public boolean hasIcon() {
            return icon != null && !icon.isRecycled();
        }
    }

    private static final int AMBIENT_BLUR_MAX_EDGE = 48;
    private static final int MAX_PDF_RENDER_EDGE = 1280;
    private static final int APK_ICON_SIZE_PX = 144;
    private static final long APK_TEMP_COPY_MAX_BYTES = 64L * 1024L * 1024L;
    private static final Object PDF_RENDER_LOCK = new Object();
    private static volatile PhotoBitmapLoader instance;

    private final LruCache<String, Bitmap> cache;
    private final LruCache<String, Bitmap> ambientBlurCache;
    private final LruCache<String, ApkInfo> apkInfoCache;
    private final LruCache<String, Integer> dominantColorCache;
    private final ExecutorService foregroundPool;
    private final ExecutorService prefetchPool;
    private final ExecutorService metadataPool;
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
        ambientBlurCache = new LruCache<>(64);
        apkInfoCache = new LruCache<>(48);
        dominantColorCache = new LruCache<>(64);
        foregroundPool = Executors.newFixedThreadPool(2);
        prefetchPool = Executors.newFixedThreadPool(2);
        metadataPool = Executors.newSingleThreadExecutor();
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

    private static String cacheKey(PhotoItem item, int maxEdgePx) {
        return item.cacheKeyPrefix() + "@" + maxEdgePx;
    }

    public void loadInto(
            Context context,
            PhotoItem item,
            int maxEdgePx,
            ImageView target,
            Runnable onLoaded) {
        loadIntoWithAmbient(context, item, maxEdgePx, target, null, onLoaded);
    }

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
        String key = cacheKey(item, maxEdgePx);
        String ambKey = item.cacheKeyPrefix();
        target.setTag(key);
        if (ambientTarget != null) {
            ambientTarget.setTag(key);
        }

        Bitmap cached = cache.get(key);
        Bitmap cachedAmbient = ambientBlurCache.get(ambKey);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            if (ambientTarget != null) {
                if (cachedAmbient != null && !cachedAmbient.isRecycled()) {
                    ambientTarget.setImageBitmap(cachedAmbient);
                } else {
                    Bitmap ambient = createAmbientBlur(cached);
                    if (ambient != null) {
                        ambientBlurCache.put(ambKey, ambient);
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
            Bitmap ambient = decoded != null ? getOrCreateAmbient(ambKey, decoded) : null;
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
        String key = cacheKey(item, maxEdgePx);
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
            if (item.isDocument() && !item.isPdf()) continue;
            String key = cacheKey(item, maxEdgePx);
            if (cache.get(key) != null || !inFlightKeys.add(key)) {
                continue;
            }
            prefetchPool.execute(() -> {
                try {
                    if (cache.get(key) == null) {
                        Bitmap decoded = decodeItemBitmap(appContext, item, maxEdgePx);
                        if (decoded != null) {
                            cache.put(key, decoded);
                            getOrCreateAmbient(item.cacheKeyPrefix(), decoded);
                        }
                    }
                } finally {
                    inFlightKeys.remove(key);
                }
            });
        }
    }

    public void evictPhoto(long id) {
        evictItem(WorkspaceMode.IMAGES, id);
    }

    public void evictItem(WorkspaceMode mode, long id) {
        String prefix = (mode != null ? mode.name() : WorkspaceMode.IMAGES.name()) + "_" + id;
        ambientBlurCache.remove(prefix);
        apkInfoCache.remove(prefix);
        dominantColorCache.remove(prefix);
        for (String key : cache.snapshot().keySet()) {
            if (key.startsWith(prefix + "@")) {
                cache.remove(key);
            }
        }
    }

    private Bitmap getOrDecode(Context context, PhotoItem item, int maxEdgePx, String key) {
        Bitmap existing = cache.get(key);
        if (existing != null && !existing.isRecycled()) {
            return existing;
        }
        Bitmap decoded = decodeItemBitmap(context, item, maxEdgePx);
        if (decoded != null) {
            cache.put(key, decoded);
        }
        return decoded;
    }

    private Bitmap getOrCreateAmbient(String ambKey, Bitmap decoded) {
        Bitmap existing = ambientBlurCache.get(ambKey);
        if (existing != null && !existing.isRecycled()) {
            return existing;
        }
        Bitmap created = createAmbientBlur(decoded);
        if (created != null) {
            ambientBlurCache.put(ambKey, created);
            dominantColorCache.put(ambKey, extractDominantColor(created));
        }
        return created;
    }

    public void loadDominantColorAsync(
            Context context, PhotoItem item, int maxEdgePx, ColorCallback callback) {
        if (callback == null || item == null) {
            return;
        }
        String ambKey = item.cacheKeyPrefix();
        Integer cached = dominantColorCache.get(ambKey);
        if (cached != null) {
            callback.onColorReady(cached);
            return;
        }
        Bitmap amb = ambientBlurCache.get(ambKey);
        if (amb != null && !amb.isRecycled()) {
            int col = extractDominantColor(amb);
            dominantColorCache.put(ambKey, col);
            callback.onColorReady(col);
            return;
        }
        if (item.isDocument() && !item.isPdf()) {
            callback.onColorReady(0);
            return;
        }
        Context appContext = context.getApplicationContext();
        String cacheKey = cacheKey(item, maxEdgePx);
        metadataPool.execute(() -> {
            Bitmap bmp = getOrDecode(appContext, item, maxEdgePx, cacheKey);
            int color = 0;
            if (bmp != null && !bmp.isRecycled()) {
                Bitmap ambient = getOrCreateAmbient(ambKey, bmp);
                Integer computed = dominantColorCache.get(ambKey);
                color = computed != null ? computed : extractDominantColor(ambient != null ? ambient : bmp);
            }
            final int finalColor = color;
            mainHandler.post(() -> callback.onColorReady(finalColor));
        });
    }

    public void loadAmbientBitmapAsync(
            Context context, PhotoItem item, int maxEdgePx, BitmapCallback callback) {
        if (callback == null || item == null) {
            return;
        }
        String ambKey = item.cacheKeyPrefix();
        Bitmap cached = ambientBlurCache.get(ambKey);
        if (cached != null && !cached.isRecycled()) {
            callback.onBitmapReady(cached);
            return;
        }
        if (item.isDocument() && !item.isPdf()) {
            callback.onBitmapReady(null);
            return;
        }
        Context appContext = context.getApplicationContext();
        String key = cacheKey(item, maxEdgePx);
        foregroundPool.execute(() -> {
            Bitmap decoded = getOrDecode(appContext, item, maxEdgePx, key);
            Bitmap ambient = decoded != null ? getOrCreateAmbient(ambKey, decoded) : null;
            mainHandler.post(() -> callback.onBitmapReady(ambient));
        });
    }

    /**
     * Samples the ambient thumbnail across a sparse grid and returns a saturated, muted color
     * suitable for subtle adaptive backdrop refraction behind dark glass cards.
     */
    public static int extractDominantColor(Bitmap src) {
        if (src == null || src.isRecycled()) {
            return 0;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0) {
            return 0;
        }
        int stepX = Math.max(1, w / 8);
        int stepY = Math.max(1, h / 8);
        long rSum = 0L;
        long gSum = 0L;
        long bSum = 0L;
        long weightSum = 0L;
        float[] hsv = new float[3];
        for (int y = stepY / 2; y < h; y += stepY) {
            for (int x = stepX / 2; x < w; x += stepX) {
                int px = src.getPixel(x, y);
                Color.colorToHSV(px, hsv);
                // Favor colorful pixels while ignoring blown highlights and near-black shadow noise.
                if (hsv[2] < 0.10f) continue;
                int weight = Math.round(1f + hsv[1] * 6f);
                rSum += Color.red(px) * weight;
                gSum += Color.green(px) * weight;
                bSum += Color.blue(px) * weight;
                weightSum += weight;
            }
        }
        if (weightSum == 0L) {
            return 0;
        }
        int r = (int) (rSum / weightSum);
        int g = (int) (gSum / weightSum);
        int b = (int) (bSum / weightSum);
        return Color.rgb(r, g, b);
    }

    public void loadApkInfoAsync(Context context, PhotoItem item, ApkCallback callback) {
        if (callback == null) {
            return;
        }
        if (item == null || !item.isApk() || item.contentUri == null || item.contentUri.isEmpty()) {
            callback.onApkInfoReady(new ApkInfo(null, "", ""));
            return;
        }
        String key = item.cacheKeyPrefix();
        ApkInfo cached = apkInfoCache.get(key);
        if (cached != null && (cached.icon == null || !cached.icon.isRecycled())) {
            callback.onApkInfoReady(cached);
            return;
        }
        Context appContext = context.getApplicationContext();
        metadataPool.execute(() -> {
            ApkInfo info = extractApkInfo(appContext, item);
            apkInfoCache.put(key, info);
            mainHandler.post(() -> callback.onApkInfoReady(info));
        });
    }

    private static ApkInfo extractApkInfo(Context appContext, PhotoItem item) {
        Uri parsedUri = Uri.parse(item.contentUri);
        if (!SafeSecurityHelper.isSafeMediaUri(appContext, parsedUri)) {
            return new ApkInfo(null, "", "");
        }
        String directPath = resolveReadableApkPath(appContext, item);
        if (directPath != null) {
            return parseApkFile(appContext, directPath);
        }
        if (item.sizeBytes > APK_TEMP_COPY_MAX_BYTES) {
            return new ApkInfo(null, "", "");
        }
        File tempApk = null;
        try {
            tempApk = File.createTempFile("apk_icon_", ".apk", appContext.getCacheDir());
            long totalCopied = 0L;
            try (InputStream in = appContext.getContentResolver().openInputStream(parsedUri);
                 FileOutputStream out = new FileOutputStream(tempApk)) {
                if (in == null) {
                    return new ApkInfo(null, "", "");
                }
                byte[] buf = new byte[16 * 1024];
                int read;
                while ((read = in.read(buf)) != -1) {
                    totalCopied += read;
                    if (totalCopied > APK_TEMP_COPY_MAX_BYTES) {
                        return new ApkInfo(null, "", "");
                    }
                    out.write(buf, 0, read);
                }
            }
            return parseApkFile(appContext, tempApk.getAbsolutePath());
        } catch (Throwable ignored) {
            return new ApkInfo(null, "", "");
        } finally {
            if (tempApk != null && tempApk.exists()) {
                // Always delete temporary copy immediately after extracting icon/label.
                tempApk.delete();
            }
        }
    }

    private static String resolveReadableApkPath(Context appContext, PhotoItem item) {
        Uri uri = Uri.parse(item.contentUri);
        if (!SafeSecurityHelper.isSafeMediaUri(appContext, uri)) {
            return null;
        }
        File dataDir = appContext.getDataDir();
        String privateRoot = dataDir != null ? dataDir.getAbsolutePath() : null;
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            String path = uri.getPath();
            if (SafeSecurityHelper.isSafeExternalFilePath(path, privateRoot) && new File(path).canRead()) {
                return path;
            }
            return null;
        }
        try (Cursor cursor = appContext.getContentResolver().query(
                uri,
                new String[]{MediaStore.MediaColumns.DATA},
                null,
                null,
                null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String path = cursor.getString(0);
                if (SafeSecurityHelper.isSafeExternalFilePath(path, privateRoot) && new File(path).canRead()) {
                    return path;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static ApkInfo parseApkFile(Context appContext, String apkPath) {
        try {
            PackageManager pm = appContext.getPackageManager();
            PackageInfo pkgInfo = pm.getPackageArchiveInfo(apkPath, 0);
            if (pkgInfo == null || pkgInfo.applicationInfo == null) {
                return new ApkInfo(null, "", "");
            }
            pkgInfo.applicationInfo.sourceDir = apkPath;
            pkgInfo.applicationInfo.publicSourceDir = apkPath;

            String label = "";
            try {
                CharSequence rawLabel = pkgInfo.applicationInfo.loadLabel(pm);
                if (rawLabel != null) {
                    label = SafeSecurityHelper.sanitizeDisplayText(rawLabel.toString(), 96, false);
                }
            } catch (Throwable ignored) {
            }
            String version = pkgInfo.versionName != null
                    ? SafeSecurityHelper.sanitizeDisplayText(pkgInfo.versionName, 48, false)
                    : "";

            Bitmap iconBmp = null;
            try {
                Drawable drawable = pkgInfo.applicationInfo.loadIcon(pm);
                if (drawable != null) {
                    iconBmp = Bitmap.createBitmap(
                            APK_ICON_SIZE_PX, APK_ICON_SIZE_PX, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(iconBmp);
                    drawable.setBounds(0, 0, APK_ICON_SIZE_PX, APK_ICON_SIZE_PX);
                    drawable.draw(canvas);
                }
            } catch (Throwable ignored) {
                iconBmp = null;
            }
            return new ApkInfo(iconBmp, label, version);
        } catch (Throwable ignored) {
            return new ApkInfo(null, "", "");
        }
    }

    public static int getPdfPageCount(Context context, PhotoItem item) {
        return inspectPdf(context, item).pageCount;
    }

    public static PdfInspectResult inspectPdf(Context context, PhotoItem item) {
        if (item == null || !item.isPdf() || item.contentUri == null || item.contentUri.isEmpty()) {
            return new PdfInspectResult(0, false);
        }
        Uri parsedUri = Uri.parse(item.contentUri);
        if (!SafeSecurityHelper.isSafeMediaUri(context, parsedUri)) {
            return new PdfInspectResult(0, false);
        }
        synchronized (PDF_RENDER_LOCK) {
            ContentResolver resolver = context.getApplicationContext().getContentResolver();
            try (ParcelFileDescriptor pfd = resolver.openFileDescriptor(parsedUri, "r")) {
                if (pfd == null) {
                    return new PdfInspectResult(0, false);
                }
                try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                    return new PdfInspectResult(renderer.getPageCount(), false);
                }
            } catch (SecurityException locked) {
                return new PdfInspectResult(0, true);
            } catch (Throwable ignored) {
                return new PdfInspectResult(0, false);
            }
        }
    }

    public static Bitmap renderPdfPage(Context context, String uriString, int pageIndex, int maxEdgePx) {
        if (uriString == null || uriString.isEmpty()) {
            return null;
        }
        Uri parsedUri = Uri.parse(uriString);
        if (!SafeSecurityHelper.isSafeMediaUri(context, parsedUri)) {
            return null;
        }
        synchronized (PDF_RENDER_LOCK) {
            ContentResolver resolver = context.getApplicationContext().getContentResolver();
            try (ParcelFileDescriptor pfd = resolver.openFileDescriptor(parsedUri, "r")) {
                if (pfd == null) return null;
                try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                    int total = renderer.getPageCount();
                    if (total <= 0) return null;
                    int safeIdx = Math.max(0, Math.min(total - 1, pageIndex));
                    try (PdfRenderer.Page page = renderer.openPage(safeIdx)) {
                        int pw = Math.max(1, page.getWidth());
                        int ph = Math.max(1, page.getHeight());
                        int cap = Math.min(MAX_PDF_RENDER_EDGE, Math.max(360, maxEdgePx));
                        float scale = (float) cap / (float) Math.max(pw, ph);
                        int outW = Math.max(1, Math.round(pw * scale));
                        int outH = Math.max(1, Math.round(ph * scale));
                        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bmp);
                        canvas.drawColor(Color.WHITE);
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        return bmp;
                    }
                }
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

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

    private static Bitmap decodeItemBitmap(Context context, PhotoItem item, int maxEdgePx) {
        if (item.isDocument()) {
            if (item.isPdf()) {
                return renderPdfPage(context, item.contentUri, 0, maxEdgePx);
            }
            return null;
        }
        if (item.isVideo()) {
            return decodeVideoFrame(context, item, maxEdgePx);
        }
        return decodeSampledBitmap(context, item, maxEdgePx);
    }

    @SuppressWarnings("deprecation")
    private static Bitmap decodeVideoFrame(Context context, PhotoItem item, int maxEdgePx) {
        ContentResolver resolver = context.getContentResolver();
        Uri uri = item.contentUri != null && !item.contentUri.isEmpty()
                ? Uri.parse(item.contentUri)
                : MediaRepository.uriForId(WorkspaceMode.VIDEOS, item.id);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                int target = Math.min(1080, Math.max(320, maxEdgePx));
                Bitmap bmp = resolver.loadThumbnail(uri, new Size(target, target), null);
                if (bmp != null) {
                    return bmp;
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            Bitmap mini = MediaStore.Video.Thumbnails.getThumbnail(
                    resolver, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
            if (mini != null) {
                return mini;
            }
        } catch (Throwable ignored) {
        }

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            return retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Bitmap decodeSampledBitmap(Context context, PhotoItem item, int maxEdgePx) {
        Uri uri = item.contentUri != null && !item.contentUri.isEmpty()
                ? Uri.parse(item.contentUri)
                : MediaRepository.uriForId(WorkspaceMode.IMAGES, item.id);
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
