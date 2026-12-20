package com.swipeclean.gallery.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.SwipeSession;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Persists Bin queue (ordered), Kept IDs, active folder/sort mode,
 * cached blur scores, and cached 64-bit dHash fingerprints.
 */
public final class SwipeStateStore {
    private static final String PREFS_NAME = "swipeclean_state_v1";
    private static final String BLUR_PREFS_NAME = "swipeclean_blur_cache_v1";
    private static final String LUMA_PREFS_NAME = "swipeclean_luma_cache_v1";
    private static final String DHASH_PREFS_NAME = "swipeclean_dhash_cache_v1";

    private static final String KEY_BIN_IDS = "bin_ids_csv";
    private static final String KEY_KEPT_IDS = "kept_ids_csv";
    private static final String KEY_ACTIVE_BUCKET = "active_bucket_id";
    private static final String KEY_SORT_MODE = "sort_mode";
    private static final String KEY_SWIPE_COUNT = "total_swipes";

    private final SharedPreferences prefs;
    private final SharedPreferences blurPrefs;
    private final SharedPreferences lumaPrefs;
    private final SharedPreferences dHashPrefs;

    public SwipeStateStore(Context context) {
        Context app = context.getApplicationContext();
        this.prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.blurPrefs = app.getSharedPreferences(BLUR_PREFS_NAME, Context.MODE_PRIVATE);
        this.lumaPrefs = app.getSharedPreferences(LUMA_PREFS_NAME, Context.MODE_PRIVATE);
        this.dHashPrefs = app.getSharedPreferences(DHASH_PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<Long> getBinIds() {
        return FormatUtils.parseIds(prefs.getString(KEY_BIN_IDS, ""));
    }

    public Set<Long> getKeptIds() {
        return new LinkedHashSet<>(FormatUtils.parseIds(prefs.getString(KEY_KEPT_IDS, "")));
    }

    public void saveSessionState(Collection<Long> binIds, Collection<Long> keptIds) {
        prefs.edit()
                .putString(KEY_BIN_IDS, FormatUtils.serializeIds(binIds))
                .putString(KEY_KEPT_IDS, FormatUtils.serializeIds(keptIds))
                .apply();
    }

    public String getActiveBucketId() {
        return prefs.getString(KEY_ACTIVE_BUCKET, AlbumBucket.ALL_ID);
    }

    public void setActiveBucketId(String bucketId) {
        prefs.edit()
                .putString(KEY_ACTIVE_BUCKET, bucketId != null ? bucketId : AlbumBucket.ALL_ID)
                .apply();
    }

    public SwipeSession.SortMode getSortMode() {
        String raw = prefs.getString(KEY_SORT_MODE, SwipeSession.SortMode.NEWEST.name());
        try {
            return SwipeSession.SortMode.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return SwipeSession.SortMode.NEWEST;
        }
    }

    public void setSortMode(SwipeSession.SortMode mode) {
        prefs.edit()
                .putString(KEY_SORT_MODE, (mode != null ? mode : SwipeSession.SortMode.NEWEST).name())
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
        Map<String, ?> all = dHashPrefs.getAll();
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
        if (hashes == null || hashes.isEmpty()) {
            return;
        }
        SharedPreferences.Editor editor = dHashPrefs.edit();
        for (Map.Entry<Long, Long> entry : hashes.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                editor.putLong(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        editor.apply();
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
        return prefs.getInt(KEY_SWIPE_COUNT, 0);
    }

    public void incrementTotalSwipes() {
        int current = prefs.getInt(KEY_SWIPE_COUNT, 0);
        if (current < 1000) {
            prefs.edit().putInt(KEY_SWIPE_COUNT, current + 1).apply();
        }
    }
}
