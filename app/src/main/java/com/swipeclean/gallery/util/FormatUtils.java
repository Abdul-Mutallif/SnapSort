package com.swipeclean.gallery.util;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pure formatting and serialization helpers.
 */
public final class FormatUtils {
    private FormatUtils() {}

    public static String formatBytes(long bytes) {
        if (bytes < 0) {
            bytes = 0;
        }
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        double gb = mb / 1024.0;
        return String.format(Locale.US, "%.2f GB", gb);
    }

    public static String formatDurationMs(long durationMs) {
        if (durationMs <= 0L) {
            return "0:00";
        }
        long totalSec = Math.max(1L, Math.round(durationMs / 1000.0));
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs);
        }
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    public static String formatResolutionTag(int width, int height) {
        int shortEdge = Math.min(width, height);
        int longEdge = Math.max(width, height);
        if (longEdge >= 3800 || shortEdge >= 2100) {
            return "4K";
        }
        if (longEdge >= 1900 || shortEdge >= 1060) {
            return "1080p";
        }
        if (longEdge >= 1260 || shortEdge >= 700) {
            return "720p";
        }
        if (shortEdge > 0) {
            return shortEdge + "p";
        }
        return "";
    }

    public static long stableIdForKey(String key) {
        if (key == null || key.isEmpty()) {
            return 1L;
        }
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            hash ^= key.charAt(i);
            hash *= 0x100000001b3L;
        }
        long positive = hash & 0x7FFFFFFFFFFFFFFFL;
        return positive == 0L ? 1L : positive;
    }

    public static String formatPhotoDate(long epochSeconds, long nowMillis) {
        if (epochSeconds <= 0) {
            return "";
        }
        long itemMillis = epochSeconds * 1000L;
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        Calendar item = Calendar.getInstance();
        item.setTimeInMillis(itemMillis);

        if (isSameDay(now, item)) {
            return "Today";
        }
        Calendar yesterday = (Calendar) now.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (isSameDay(yesterday, item)) {
            return "Yesterday";
        }
        if (now.get(Calendar.YEAR) == item.get(Calendar.YEAR)) {
            return new SimpleDateFormat("MMM d", Locale.US).format(new Date(itemMillis));
        }
        return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date(itemMillis));
    }

    private static boolean isSameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    public static String serializeIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(ids.size() * 8);
        boolean first = true;
        for (Long id : ids) {
            if (id == null) continue;
            if (!first) sb.append(',');
            sb.append(id);
            first = false;
        }
        return sb.toString();
    }

    public static List<Long> parseIds(String raw) {
        List<Long> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            try {
                out.add(Long.parseLong(trimmed));
            } catch (NumberFormatException ignored) {
                // Skip malformed token without losing valid IDs.
            }
        }
        return out;
    }
}
