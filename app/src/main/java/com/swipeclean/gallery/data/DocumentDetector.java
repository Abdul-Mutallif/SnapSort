package com.swipeclean.gallery.data;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import com.swipeclean.gallery.model.PhotoItem;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * On-device exact duplicate detector for Documents using streamed SHA-256 + byte-size grouping.
 * Reuses DuplicateDetector.DuplicateResult so swipe deck & compare integration stay uniform.
 */
public final class DocumentDetector {
    private static final int BUFFER_BYTES = 16 * 1024;
    private static final long FULL_HASH_MAX_BYTES = 16L * 1024L * 1024L;
    private static final int SAMPLE_HEAD_BYTES = 2 * 1024 * 1024;

    public interface ScanListener {
        void onProgress(int completed, int total);
        void onFinished(Map<Long, String> newHashes, boolean cancelled);
    }

    public static final class ScanHandle {
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        public void cancel() {
            cancelled.set(true);
        }
    }

    private DocumentDetector() {}

    /**
     * Groups exact-content duplicate documents back-to-back, plus singles matching kept docs.
     * Size must match too, eliminating hash-only ambiguity across very large sampled files.
     */
    public static DuplicateDetector.DuplicateResult buildDocumentDuplicateDeck(
            List<PhotoItem> unreviewedCandidates,
            List<PhotoItem> keptReferences,
            Map<Long, String> docHashes) {
        List<PhotoItem> ordered = new ArrayList<>();
        Map<Long, String> badges = new HashMap<>();
        Map<Long, PhotoItem> compareTargets = new HashMap<>();

        if (unreviewedCandidates == null || unreviewedCandidates.isEmpty() || docHashes == null) {
            return new DuplicateDetector.DuplicateResult(ordered, badges, compareTargets);
        }

        Map<String, List<PhotoItem>> groups = new LinkedHashMap<>();
        for (PhotoItem item : unreviewedCandidates) {
            String h = docHashes.get(item.id);
            if (h == null || h.isEmpty()) {
                continue;
            }
            String key = item.sizeBytes + ":" + h;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
        }

        List<List<PhotoItem>> dupGroups = new ArrayList<>();
        List<PhotoItem> singles = new ArrayList<>();
        for (List<PhotoItem> group : groups.values()) {
            if (group.size() >= 2) {
                // Oldest / original copy first, newer duplicates right behind it.
                group.sort((a, b) -> Long.compare(a.dateAddedSeconds, b.dateAddedSeconds));
                dupGroups.add(group);
            } else {
                singles.add(group.get(0));
            }
        }

        dupGroups.sort((g1, g2) -> Long.compare(g2.get(0).sizeBytes, g1.get(0).sizeBytes));

        for (List<PhotoItem> group : dupGroups) {
            int total = group.size();
            PhotoItem anchor = group.get(0);
            for (int i = 0; i < total; i++) {
                PhotoItem item = group.get(i);
                ordered.add(item);
                badges.put(item.id, "Match " + (i + 1) + "/" + total);
                if (i > 0) {
                    compareTargets.put(item.id, anchor);
                }
            }
        }

        if (keptReferences != null && !keptReferences.isEmpty()) {
            Map<String, PhotoItem> keptMap = new HashMap<>();
            for (PhotoItem kept : keptReferences) {
                String kh = docHashes.get(kept.id);
                if (kh != null && !kh.isEmpty()) {
                    keptMap.putIfAbsent(kept.sizeBytes + ":" + kh, kept);
                }
            }
            for (PhotoItem single : singles) {
                String h = docHashes.get(single.id);
                if (h == null || h.isEmpty()) continue;
                PhotoItem match = keptMap.get(single.sizeBytes + ":" + h);
                if (match != null) {
                    ordered.add(single);
                    badges.put(single.id, "Exact duplicate");
                    compareTargets.put(single.id, match);
                }
            }
        }

        return new DuplicateDetector.DuplicateResult(ordered, badges, compareTargets);
    }

    public static String computeDigestFromStream(InputStream is, long declaredSizeBytes) {
        if (is == null) {
            return null;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[BUFFER_BYTES];
            long readTotal = 0L;
            int n;
            while ((n = is.read(buf)) > 0) {
                md.update(buf, 0, n);
                readTotal += n;
                if (declaredSizeBytes > FULL_HASH_MAX_BYTES && readTotal >= SAMPLE_HEAD_BYTES) {
                    break;
                }
            }
            if (readTotal == 0L) {
                return null;
            }
            byte[] digest = md.digest();
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String measureDocumentDigest(Context context, PhotoItem item) {
        if (item == null || item.contentUri == null || item.contentUri.isEmpty()) {
            return null;
        }
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        try (InputStream is = resolver.openInputStream(Uri.parse(item.contentUri))) {
            return computeDigestFromStream(is, item.sizeBytes);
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
        int threads = Math.min(2, Math.max(1, total));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        Map<Long, String> results = Collections.synchronizedMap(new HashMap<>(total));
        AtomicInteger completed = new AtomicInteger(0);
        AtomicInteger remaining = new AtomicInteger(total);
        List<PhotoItem> copy = new ArrayList<>(targets);

        for (PhotoItem item : copy) {
            pool.execute(() -> {
                try {
                    if (!handle.cancelled.get()) {
                        String hash = measureDocumentDigest(appCtx, item);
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
}
