package com.swipeclean.gallery.model;

/**
 * Represents a device media folder/album bucket for filtering.
 */
public final class AlbumBucket {
    public static final String ALL_ID = "";

    public final String id;
    public final String name;
    public final int unreviewedCount;
    public final int totalCount;
    public final long unreviewedBytes;

    public AlbumBucket(String id, String name, int unreviewedCount, int totalCount, long unreviewedBytes) {
        this.id = id != null ? id : ALL_ID;
        this.name = name != null ? name : "All Photos";
        this.unreviewedCount = unreviewedCount;
        this.totalCount = totalCount;
        this.unreviewedBytes = Math.max(0L, unreviewedBytes);
    }

    public boolean isAll() {
        return ALL_ID.equals(id);
    }
}
