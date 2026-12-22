package com.swipeclean.gallery.model;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable representation of a gallery image, video, or document item.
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
    public final WorkspaceMode mediaType;
    public final long durationMs;
    public final String mimeType;
    public final int pageCount;
    public final String docSummary;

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
        this(
                id,
                contentUri,
                displayName,
                bucketId,
                bucketName,
                dateAddedSeconds,
                sizeBytes,
                orientationDegrees,
                width,
                height,
                WorkspaceMode.IMAGES,
                0L,
                "image/*",
                0,
                "");
    }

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
            int height,
            WorkspaceMode mediaType,
            long durationMs,
            String mimeType,
            int pageCount,
            String docSummary) {
        this.id = id;
        this.contentUri = contentUri != null ? contentUri : "";
        this.displayName = displayName != null ? displayName : "";
        this.bucketId = bucketId != null ? bucketId : "";
        this.bucketName = bucketName != null && !bucketName.isEmpty() ? bucketName : "Gallery";
        this.dateAddedSeconds = dateAddedSeconds;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.orientationDegrees = orientationDegrees;
        this.width = width;
        this.height = height;
        this.mediaType = mediaType != null ? mediaType : WorkspaceMode.IMAGES;
        this.durationMs = Math.max(0L, durationMs);
        this.mimeType = mimeType != null ? mimeType : "";
        this.pageCount = Math.max(0, pageCount);
        this.docSummary = docSummary != null ? docSummary : "";
    }

    public boolean isVideo() {
        return mediaType == WorkspaceMode.VIDEOS;
    }

    public boolean isDocument() {
        return mediaType == WorkspaceMode.DOCUMENTS;
    }

    public String fileExtension() {
        int dot = displayName.lastIndexOf('.');
        if (dot >= 0 && dot < displayName.length() - 1) {
            return displayName.substring(dot + 1).toLowerCase(Locale.US);
        }
        if ("application/pdf".equalsIgnoreCase(mimeType)) {
            return "pdf";
        }
        if ("application/vnd.android.package-archive".equalsIgnoreCase(mimeType)) {
            return "apk";
        }
        return "";
    }

    public boolean isPdf() {
        return "pdf".equals(fileExtension()) || "application/pdf".equalsIgnoreCase(mimeType);
    }

    public boolean isApk() {
        return "apk".equals(fileExtension())
                || "application/vnd.android.package-archive".equalsIgnoreCase(mimeType);
    }

    public boolean isTextReadable() {
        String ext = fileExtension();
        return "txt".equals(ext)
                || "csv".equals(ext)
                || "log".equals(ext)
                || "md".equals(ext)
                || "json".equals(ext)
                || "xml".equals(ext)
                || mimeType.startsWith("text/");
    }

    public String cacheKeyPrefix() {
        return mediaType.name() + "_" + id;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhotoItem)) return false;
        PhotoItem other = (PhotoItem) o;
        return id == other.id
                && mediaType == other.mediaType
                && Objects.equals(contentUri, other.contentUri);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, mediaType, contentUri);
    }
}
