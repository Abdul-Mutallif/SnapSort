package com.swipeclean.gallery.model;

/**
 * Immutable representation of a single gallery image.
 */
public final class PhotoItem {
    public final long id;
    public final String contentUri;
    public final String displayName;
    public final String bucketId;
    public final String bucketName;
    public final long dateAddedSeconds;
    public final long sizeBytes;
    public final int orientationDegrees;
    public final int width;
    public final int height;

    public PhotoItem(
            long id,
            String contentUri,
            String displayName,
            String bucketId,
            String bucketName,
            long dateAddedSeconds,
            long sizeBytes,
            int orientationDegrees,
            int width,
            int height) {
        this.id = id;
        this.contentUri = contentUri;
        this.displayName = displayName != null ? displayName : "";
        this.bucketId = bucketId != null ? bucketId : "";
        this.bucketName = bucketName != null && !bucketName.isEmpty() ? bucketName : "Gallery";
        this.dateAddedSeconds = dateAddedSeconds;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.orientationDegrees = orientationDegrees;
        this.width = width;
        this.height = height;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhotoItem)) return false;
        PhotoItem other = (PhotoItem) o;
        return id == other.id;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id);
    }
}
