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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * On-device duplicate & burst photo detector using 64-bit perceptual difference hashing (9x8 dHash)
 * combined with aspect ratio and burst timestamp proximity.
 */
public final class DuplicateDetector {
    public static final int EXACT_MAX_HAMMING = 6;
    public static final int BURST_MAX_HAMMING = 12;
    public static final long BURST_MAX_GAP_SECONDS = 12L;
    private static final int THUMB_TARGET_PX = 64;

    public interface ScanListener {
        void onProgress(int completed, int total);
        void onFinished(Map<Long, Long> newHashes, boolean cancelled);
    }

    public static final class DuplicateResult {
        public final List<PhotoItem> orderedDuplicates;
        public final Map<Long, String> badgeLabels;
        public final Map<Long, PhotoItem> compareTargets;

        public DuplicateResult(
                List<PhotoItem> orderedDuplicates,
                Map<Long, String> badgeLabels,
                Map<Long, PhotoItem> compareTargets) {
            this.orderedDuplicates = orderedDuplicates;
            this.badgeLabels = badgeLabels;
            this.compareTargets = compareTargets;
        }
    }

    private DuplicateDetector() {}

    /**
     * Computes a 64-bit dHash on an ARGB bitmap buffer by downsampling with box-averaging
     * into a 9x8 luminance grid and setting bit (y*8 + x) when luma[y,x] < luma[y,x+1].
     */
    public static long computeDHash(int[] argbPixels, int width, int height) {
        if (argbPixels == null || width < 9 || height < 8 || argbPixels.length < width * height) {
            return 0L;
        }
        int[] grid = new int[9 * 8];
        for (int gy = 0; gy < 8; gy++) {
            int y0 = (gy * height) / 8;
            int y1 = Math.max(y0 + 1, ((gy + 1) * height) / 8);
            for (int gx = 0; gx < 9; gx++) {
                int x0 = (gx * width) / 9;
                int x1 = Math.max(x0 + 1, ((gx + 1) * width) / 9);
                long sum = 0L;
                int count = 0;
                for (int y = y0; y < y1; y++) {
                    int row = y * width;
                    for (int x = x0; x < x1; x++) {
                        int c = argbPixels[row + x];
                        int r = (c >> 16) & 0xFF;
                        int g = (c >> 8) & 0xFF;
                        int b = c & 0xFF;
                        sum += (r * 77 + g * 150 + b * 29) >> 8;
                        count++;
                    }
                }
                grid[gy * 9 + gx] = count > 0 ? (int) (sum / count) : 0;
            }
        }

        long hash = 0L;
        int bit = 0;
        for (int gy = 0; gy < 8; gy++) {
            int row = gy * 9;
            for (int gx = 0; gx < 8; gx++) {
                if (grid[row + gx] < grid[row + gx + 1]) {
                    hash |= (1L << bit);
                }
                bit++;
            }
        }
        return hash;
    }

    public static int hammingDistance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    public static boolean areSimilar(PhotoItem a, long hashA, PhotoItem b, long hashB) {
        if (a.isVideo() != b.isVideo()) {
            return false;
        }
        if (a.isVideo() && a.durationMs > 0L && b.durationMs > 0L) {
            if (Math.abs(a.durationMs - b.durationMs) > 3000L) {
                return false;
            }
        }
        if (!aspectsCompatible(a, b)) {
            return false;
        }
        int dist = hammingDistance(hashA, hashB);
        if (dist <= EXACT_MAX_HAMMING) {
            return true;
        }
        if (dist <= BURST_MAX_HAMMING && a.bucketId.equals(b.bucketId)) {
            long gap = Math.abs(a.dateAddedSeconds - b.dateAddedSeconds);
            return a.dateAddedSeconds > 0 && b.dateAddedSeconds > 0 && gap <= BURST_MAX_GAP_SECONDS;
        }
        return false;
    }

    private static boolean aspectsCompatible(PhotoItem a, PhotoItem b) {
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) {
            return true;
        }
        float ratioA = (float) a.width / (float) a.height;
        float ratioB = (float) b.width / (float) b.height;
        return Math.abs(ratioA - ratioB) <= 0.22f;
    }

    /**
     * Groups duplicate and burst photos within unreviewedCandidates (keeping each cluster back-to-back)
     * and also surfaces single unreviewed photos that match an already-kept reference photo.
     */
    public static DuplicateResult buildDuplicateDeck(
            List<PhotoItem> unreviewedCandidates,
            List<PhotoItem> keptReferences,
            Map<Long, Long> dHashMap) {
        List<PhotoItem> ordered = new ArrayList<>();
        Map<Long, String> badges = new HashMap<>();
        Map<Long, PhotoItem> compareTargets = new HashMap<>();

        if (unreviewedCandidates == null || unreviewedCandidates.isEmpty() || dHashMap == null) {
            return new DuplicateResult(ordered, badges, compareTargets);
        }

        List<PhotoItem> scored = new ArrayList<>(unreviewedCandidates.size());
        long[] hashes = new long[unreviewedCandidates.size()];
        int count = 0;
        for (PhotoItem item : unreviewedCandidates) {
            Long h = dHashMap.get(item.id);
            if (h != null) {
                scored.add(item);
                hashes[count++] = h;
            }
        }
        if (count == 0) {
            return new DuplicateResult(ordered, badges, compareTargets);
        }

        // Union-Find over scored unreviewed candidates
        int[] parent = new int[count];
        for (int i = 0; i < count; i++) parent[i] = i;

        for (int i = 0; i < count; i++) {
            PhotoItem a = scored.get(i);
            long ha = hashes[i];
            for (int j = i + 1; j < count; j++) {
                if (areSimilar(a, ha, scored.get(j), hashes[j])) {
                    union(parent, i, j);
                }
            }
        }

        Map<Integer, List<PhotoItem>> clusters = new HashMap<>();
        for (int i = 0; i < count; i++) {
            int root = find(parent, i);
            clusters.computeIfAbsent(root, k -> new ArrayList<>()).add(scored.get(i));
        }

        List<List<PhotoItem>> duplicateGroups = new ArrayList<>();
        List<PhotoItem> singletons = new ArrayList<>();
        for (List<PhotoItem> group : clusters.values()) {
            if (group.size() >= 2) {
                // Newest/largest first within cluster so best quality comes first
                group.sort((a, b) -> {
                    int c = Long.compare(b.sizeBytes, a.sizeBytes);
                    return c != 0 ? c : Long.compare(b.dateAddedSeconds, a.dateAddedSeconds);
                });
                duplicateGroups.add(group);
            } else {
                singletons.add(group.get(0));
            }
        }

        // Sort duplicate groups by newest item in group
        duplicateGroups.sort((g1, g2) -> Long.compare(g2.get(0).dateAddedSeconds, g1.get(0).dateAddedSeconds));

        Set<Long> addedIds = new HashSet<>();
        for (List<PhotoItem> group : duplicateGroups) {
            int total = group.size();
            PhotoItem anchor = group.get(0);
            for (int idx = 0; idx < total; idx++) {
                PhotoItem item = group.get(idx);
                ordered.add(item);
                addedIds.add(item.id);
                badges.put(item.id, "Match " + (idx + 1) + "/" + total);
                if (idx > 0) {
                    compareTargets.put(item.id, anchor);
                }
            }
        }

        // Check singletons against already-kept photos
        if (keptReferences != null && !keptReferences.isEmpty()) {
            for (PhotoItem candidate : singletons) {
                if (addedIds.contains(candidate.id)) continue;
                Long ch = dHashMap.get(candidate.id);
                if (ch == null) continue;
                for (PhotoItem kept : keptReferences) {
                    Long kh = dHashMap.get(kept.id);
                    if (kh != null && areSimilar(candidate, ch, kept, kh)) {
                        ordered.add(candidate);
                        addedIds.add(candidate.id);
                        badges.put(candidate.id, "Similar to kept");
                        compareTargets.put(candidate.id, kept);
                        break;
                    }
                }
            }
        }

        return new DuplicateResult(ordered, badges, compareTargets);
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[rb] = ra;
        }
    }

    public static Long measurePhotoDHash(Context context, PhotoItem item) {
        if (item == null) {
            return null;
        }
        Bitmap thumb = decodeTinyThumb(context, item);
        if (thumb == null) {
            return null;
        }
        try {
            Bitmap argb = thumb;
            if (thumb.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap copy = thumb.copy(Bitmap.Config.ARGB_8888, false);
                if (copy != null) argb = copy;
            }
            int w = argb.getWidth();
            int h = argb.getHeight();
            if (w < 9 || h < 8) {
                if (argb != thumb) argb.recycle();
                return null;
            }
            int[] pixels = new int[w * h];
            argb.getPixels(pixels, 0, w, 0, 0, w, h);
            if (argb != thumb) argb.recycle();
            return computeDHash(pixels, w, h);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (!thumb.isRecycled()) {
                thumb.recycle();
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static Bitmap decodeTinyThumb(Context context, PhotoItem item) {
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        Uri uri = item.contentUri != null && !item.contentUri.isEmpty()
                ? Uri.parse(item.contentUri)
                : MediaRepository.uriForId(item.mediaType, item.id);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Bitmap bmp = resolver.loadThumbnail(uri, new Size(THUMB_TARGET_PX, THUMB_TARGET_PX), null);
                if (bmp != null) {
                    return bmp;
                }
            } catch (Throwable ignored) {
            }
        }

        if (item.isVideo()) {
            try {
                Bitmap vBmp = android.provider.MediaStore.Video.Thumbnails.getThumbnail(
                        resolver,
                        item.id,
                        android.provider.MediaStore.Video.Thumbnails.MICRO_KIND,
                        null);
                if (vBmp != null) {
                    return vBmp;
                }
            } catch (Throwable ignored) {
            }
            return null;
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
                return BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Throwable ignored) {
            return null;
        }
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
        Map<Long, Long> results = Collections.synchronizedMap(new HashMap<>(total));
        AtomicInteger completed = new AtomicInteger(0);
        AtomicInteger remaining = new AtomicInteger(total);
        List<PhotoItem> copy = new ArrayList<>(targets);

        for (PhotoItem item : copy) {
            pool.execute(() -> {
                try {
                    if (!handle.cancelled.get()) {
                        Long hash = measurePhotoDHash(appCtx, item);
                        if (hash != null) {
                            results.put(item.id, hash);
                        }
                    }
                } finally {
                    int done = completed.incrementAndGet();
                    if (!handle.cancelled.get() && (done % 10 == 0 || done == total)) {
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
