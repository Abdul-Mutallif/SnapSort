package com.swipeclean.gallery.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.SwipeSession;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Persists Bin queue, Kept IDs, active folder/sort mode, cached sharpness/dHash/SHA-256 maps,
 * and SAF persisted document folder trees cleanly separated per WorkspaceMode.
 */
public final class SwipeStateStore {
    private static final String PREFS_IMAGES = "swipeclean_state_v1";
    private static final String PREFS_VIDEOS = "swipeclean_state_videos_v1";
    private static final String PREFS_DOCS = "swipeclean_state_docs_v1";

    private static final String BLUR_PREFS_NAME = "swipeclean_blur_cache_v1";
    private static final String LUMA_PREFS_NAME = "swipeclean_luma_cache_v1";
    private static final String DHASH_PREFS_IMAGES = "swipeclean_dhash_cache_v1";
    private static final String DHASH_PREFS_VIDEOS = "swipeclean_video_dhash_v1";
    private static final String DOC_HASH_PREFS_NAME = "swipeclean_doc_hash_cache_v1";
    private static final String DOC_TREES_PREFS_NAME = "swipeclean_doc_trees_v1";

    private static final String KEY_BIN_IDS = "bin_ids_csv";
    private static final String KEY_KEPT_IDS = "kept_ids_csv";
    private static final String KEY_ACTIVE_BUCKET = "active_bucket_id";
    private static final String KEY_SORT_MODE = "sort_mode";
    private static final String KEY_DOC_TYPE_FILTER = "doc_type_filter";
    private static final String KEY_SWIPE_COUNT = "total_swipes";
    private static final String KEY_DOC_TREE_URIS = "doc_tree_uris";
    private static final String KEY_PRIVACY_SCREEN = "privacy_screen_enabled";
    private static final String KEY_FOLDERS_BY_SIZE = "sort_folders_by_size";
    private static final String KEY_TOTAL_BYTES_FREED = "total_bytes_freed";
    private static final String KEY_TOTAL_ITEMS_DELETED = "total_items_deleted";

    private final SharedPreferences imagePrefs;
    private final SharedPreferences videoPrefs;
    private final SharedPreferences docPrefs;
    private final SharedPreferences blurPrefs;
    private final SharedPreferences lumaPrefs;
    private final SharedPreferences imageDHashPrefs;
    private final SharedPreferences videoDHashPrefs;
    private final SharedPreferences docHashPrefs;
    private final SharedPreferences docTreePrefs;

    public SwipeStateStore(Context context) {
        Context app = context.getApplicationContext();
        this.imagePrefs = app.getSharedPreferences(PREFS_IMAGES, Context.MODE_PRIVATE);
        this.videoPrefs = app.getSharedPreferences(PREFS_VIDEOS, Context.MODE_PRIVATE);
        this.docPrefs = app.getSharedPreferences(PREFS_DOCS, Context.MODE_PRIVATE);
        this.blurPrefs = app.getSharedPreferences(BLUR_PREFS_NAME, Context.MODE_PRIVATE);
        this.lumaPrefs = app.getSharedPreferences(LUMA_PREFS_NAME, Context.MODE_PRIVATE);
        this.imageDHashPrefs = app.getSharedPreferences(DHASH_PREFS_IMAGES, Context.MODE_PRIVATE);
        this.videoDHashPrefs = app.getSharedPreferences(DHASH_PREFS_VIDEOS, Context.MODE_PRIVATE);
        this.docHashPrefs = app.getSharedPreferences(DOC_HASH_PREFS_NAME, Context.MODE_PRIVATE);
        this.docTreePrefs = app.getSharedPreferences(DOC_TREES_PREFS_NAME, Context.MODE_PRIVATE);
    }

    private SharedPreferences statePrefs(WorkspaceMode mode) {
        if (mode == WorkspaceMode.VIDEOS) return videoPrefs;
        if (mode == WorkspaceMode.DOCUMENTS) return docPrefs;
        return imagePrefs;
    }

    private SharedPreferences dHashPrefs(WorkspaceMode mode) {
        return mode == WorkspaceMode.VIDEOS ? videoDHashPrefs : imageDHashPrefs;
    }

    public List<Long> getBinIds() {
        return getBinIds(WorkspaceMode.IMAGES);
    }

    public List<Long> getBinIds(WorkspaceMode mode) {
        return FormatUtils.parseIds(statePrefs(mode).getString(KEY_BIN_IDS, ""));
    }

    public Set<Long> getKeptIds() {
        return getKeptIds(WorkspaceMode.IMAGES);
    }

    public Set<Long> getKeptIds(WorkspaceMode mode) {
        return new LinkedHashSet<>(FormatUtils.parseIds(statePrefs(mode).getString(KEY_KEPT_IDS, "")));
    }

    public void saveSessionState(Collection<Long> binIds, Collection<Long> keptIds) {
        saveSessionState(WorkspaceMode.IMAGES, binIds, keptIds);
    }

    public void saveSessionState(WorkspaceMode mode, Collection<Long> binIds, Collection<Long> keptIds) {
        statePrefs(mode).edit()
                .putString(KEY_BIN_IDS, FormatUtils.serializeIds(binIds))
                .putString(KEY_KEPT_IDS, FormatUtils.serializeIds(keptIds))
                .apply();
    }

    public String getActiveBucketId() {
        return getActiveBucketId(WorkspaceMode.IMAGES);
    }

    public String getActiveBucketId(WorkspaceMode mode) {
        return statePrefs(mode).getString(KEY_ACTIVE_BUCKET, AlbumBucket.ALL_ID);
    }

    public void setActiveBucketId(String bucketId) {
        setActiveBucketId(WorkspaceMode.IMAGES, bucketId);
    }

    public void setActiveBucketId(WorkspaceMode mode, String bucketId) {
        statePrefs(mode).edit()
                .putString(KEY_ACTIVE_BUCKET, bucketId != null ? bucketId : AlbumBucket.ALL_ID)
                .apply();
    }

    public SwipeSession.SortMode getSortMode() {
        return getSortMode(WorkspaceMode.IMAGES);
    }

    public SwipeSession.SortMode getSortMode(WorkspaceMode mode) {
        SwipeSession.SortMode fallback = mode == WorkspaceMode.IMAGES
                ? SwipeSession.SortMode.NEWEST
                : SwipeSession.SortMode.LARGEST;
        String raw = statePrefs(mode).getString(KEY_SORT_MODE, fallback.name());
        try {
            return SwipeSession.SortMode.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    public void setSortMode(SwipeSession.SortMode mode) {
        setSortMode(WorkspaceMode.IMAGES, mode);
    }

    public void setSortMode(WorkspaceMode workspace, SwipeSession.SortMode mode) {
        statePrefs(workspace).edit()
                .putString(KEY_SORT_MODE, (mode != null ? mode : SwipeSession.SortMode.NEWEST).name())
                .apply();
    }

    public SwipeSession.DocTypeFilter getDocTypeFilter() {
        String raw = docPrefs.getString(KEY_DOC_TYPE_FILTER, SwipeSession.DocTypeFilter.ALL.name());
        try {
            SwipeSession.DocTypeFilter parsed = SwipeSession.DocTypeFilter.valueOf(raw);
            if (parsed == SwipeSession.DocTypeFilter.ARCHIVE || parsed == SwipeSession.DocTypeFilter.TEXT) {
                return SwipeSession.DocTypeFilter.ALL;
            }
            return parsed;
        } catch (IllegalArgumentException ignored) {
            return SwipeSession.DocTypeFilter.ALL;
        }
    }

    public void setDocTypeFilter(SwipeSession.DocTypeFilter filter) {
        SwipeSession.DocTypeFilter safe = (filter == null
                || filter == SwipeSession.DocTypeFilter.ARCHIVE
                || filter == SwipeSession.DocTypeFilter.TEXT)
                ? SwipeSession.DocTypeFilter.ALL
                : filter;
        docPrefs.edit()
                .putString(KEY_DOC_TYPE_FILTER, safe.name())
                .apply();
    }

    public Map<Long, Float> loadBlurScores() {
        return loadFloatMap(blurPrefs);
    }

    public void saveImageMetrics(Map<Long, BlurDetector.ImageMetrics> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return;
        }
        SharedPreferences.Editor blurEditor = blurPrefs.edit();
        SharedPreferences.Editor lumaEditor = lumaPrefs.edit();
        for (Map.Entry<Long, BlurDetector.ImageMetrics> entry : metrics.entrySet()) {
            Long id = entry.getKey();
            BlurDetector.ImageMetrics val = entry.getValue();
            if (id != null && val != null) {
                String k = String.valueOf(id);
                if (val.sharpness >= 0f) blurEditor.putFloat(k, val.sharpness);
                if (val.meanLuma >= 0f) lumaEditor.putFloat(k, val.meanLuma);
            }
        }
        blurEditor.apply();
        lumaEditor.apply();
    }

    public Map<Long, Long> loadDHashes() {
        return loadDHashes(WorkspaceMode.IMAGES);
    }

    public Map<Long, Long> loadDHashes(WorkspaceMode mode) {
        Map<String, ?> all = dHashPrefs(mode).getAll();
        Map<Long, Long> out = new HashMap<>(all.size());
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            try {
                long id = Long.parseLong(entry.getKey());
                if (entry.getValue() instanceof Long) {
                    out.put(id, (Long) entry.getValue());
                } else if (entry.getValue() instanceof Number) {
                    out.put(id, ((Number) entry.getValue()).longValue());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public void saveDHashes(Map<Long, Long> hashes) {
        saveDHashes(WorkspaceMode.IMAGES, hashes);
    }

    public void saveDHashes(WorkspaceMode mode, Map<Long, Long> hashes) {
        if (hashes == null || hashes.isEmpty()) {
            return;
        }
        SharedPreferences.Editor editor = dHashPrefs(mode).edit();
        for (Map.Entry<Long, Long> entry : hashes.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                editor.putLong(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        editor.apply();
    }

    public Map<Long, String> loadDocHashes() {
        Map<String, ?> all = docHashPrefs.getAll();
        Map<Long, String> out = new HashMap<>(all.size());
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            try {
                long id = Long.parseLong(entry.getKey());
                if (entry.getValue() instanceof String) {
                    out.put(id, (String) entry.getValue());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public void saveDocHashes(Map<Long, String> hashes) {
        if (hashes == null || hashes.isEmpty()) {
            return;
        }
        SharedPreferences.Editor editor = docHashPrefs.edit();
        for (Map.Entry<Long, String> entry : hashes.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                editor.putString(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        editor.apply();
    }

    public List<String> getDocTreeUris() {
        Set<String> set = docTreePrefs.getStringSet(KEY_DOC_TREE_URIS, null);
        if (set == null || set.isEmpty()) {
            return new ArrayList<>();
        }
        return new ArrayList<>(set);
    }

    public void addDocTreeUri(String uriString) {
        if (uriString == null || uriString.isEmpty()) {
            return;
        }
        Set<String> next = new LinkedHashSet<>(getDocTreeUris());
        next.add(uriString);
        docTreePrefs.edit().putStringSet(KEY_DOC_TREE_URIS, next).apply();
    }

    public void removeDocTreeUri(String uriString) {
        if (uriString == null || uriString.isEmpty()) {
            return;
        }
        Set<String> next = new LinkedHashSet<>(getDocTreeUris());
        if (next.remove(uriString)) {
            docTreePrefs.edit().putStringSet(KEY_DOC_TREE_URIS, next).apply();
        }
    }

    private static Map<Long, Float> loadFloatMap(SharedPreferences sp) {
        Map<String, ?> all = sp.getAll();
        Map<Long, Float> out = new HashMap<>(all.size());
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            try {
                long id = Long.parseLong(entry.getKey());
                if (entry.getValue() instanceof Float) {
                    out.put(id, (Float) entry.getValue());
                } else if (entry.getValue() instanceof Number) {
                    out.put(id, ((Number) entry.getValue()).floatValue());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public int getTotalSwipes() {
        return imagePrefs.getInt(KEY_SWIPE_COUNT, 0);
    }

    public void incrementTotalSwipes() {
        int current = imagePrefs.getInt(KEY_SWIPE_COUNT, 0);
        if (current < 1000) {
            imagePrefs.edit().putInt(KEY_SWIPE_COUNT, current + 1).apply();
        }
    }

    public boolean isPrivacyScreenEnabled() {
        return imagePrefs.getBoolean(KEY_PRIVACY_SCREEN, false);
    }

    public void setPrivacyScreenEnabled(boolean enabled) {
        imagePrefs.edit().putBoolean(KEY_PRIVACY_SCREEN, enabled).apply();
    }

    public boolean isSortFoldersBySize() {
        return imagePrefs.getBoolean(KEY_FOLDERS_BY_SIZE, false);
    }

    public void setSortFoldersBySize(boolean bySize) {
        imagePrefs.edit().putBoolean(KEY_FOLDERS_BY_SIZE, bySize).apply();
    }

    public long getTotalBytesFreed() {
        return Math.max(0L, imagePrefs.getLong(KEY_TOTAL_BYTES_FREED, 0L));
    }

    public int getTotalItemsDeleted() {
        return Math.max(0, imagePrefs.getInt(KEY_TOTAL_ITEMS_DELETED, 0));
    }

    public void recordPermanentDeletion(long bytesFreed, int itemCount) {
        long safeBytes = Math.max(0L, bytesFreed);
        int safeCount = Math.max(0, itemCount);
        if (safeBytes == 0L && safeCount == 0) {
            return;
        }
        long currentBytes = getTotalBytesFreed();
        int currentCount = getTotalItemsDeleted();
        long nextBytes = (Long.MAX_VALUE - currentBytes < safeBytes)
                ? Long.MAX_VALUE
                : (currentBytes + safeBytes);
        int nextCount = (Integer.MAX_VALUE - currentCount < safeCount)
                ? Integer.MAX_VALUE
                : (currentCount + safeCount);
        imagePrefs.edit()
                .putLong(KEY_TOTAL_BYTES_FREED, nextBytes)
                .putInt(KEY_TOTAL_ITEMS_DELETED, nextCount)
                .apply();
    }
}
