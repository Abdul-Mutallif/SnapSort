package com.swipeclean.gallery.data;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.FormatUtils;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Handles MediaStore queries (Images & Videos), SAF / MediaStore document indexing (Documents),
 * and safe cross-version deletion across Android 8 through 16+.
 */
public final class MediaRepository {
    private static final int DELETE_BATCH_LIMIT = 200;
    private static final int MAX_SAF_DEPTH = 3;
    private static final int MAX_DOC_ITEMS = 3000;

    private static final Set<String> SUPPORTED_DOC_EXTS = new HashSet<>();
    static {
        String[] exts = {
                "pdf", "apk",
                "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "epub"
        };
        Collections.addAll(SUPPORTED_DOC_EXTS, exts);
    }

    private static final Set<String> EXCLUDED_DOC_EXTS = new HashSet<>();
    static {
        String[] excluded = {
                "txt", "log", "csv", "md", "json", "xml",
                "zip", "rar", "7z", "tar", "gz", "bz2"
        };
        Collections.addAll(EXCLUDED_DOC_EXTS, excluded);
    }

    private MediaRepository() {}

    public static Uri uriForId(long id) {
        return uriForId(WorkspaceMode.IMAGES, id);
    }

    public static Uri uriForId(WorkspaceMode mode, long id) {
        if (mode == WorkspaceMode.VIDEOS) {
            return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
        }
        if (mode == WorkspaceMode.DOCUMENTS) {
            return ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id);
        }
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }

    public static List<PhotoItem> loadWorkspaceItems(
            Context context,
            WorkspaceMode mode,
            List<String> docTreeUris) {
        if (mode == WorkspaceMode.VIDEOS) {
            return loadAllVideos(context);
        }
        if (mode == WorkspaceMode.DOCUMENTS) {
            return loadAllDocuments(context, docTreeUris);
        }
        return loadAllPhotos(context);
    }

    public static List<PhotoItem> loadAllPhotos(Context context) {
        List<PhotoItem> items = new ArrayList<>();
        ContentResolver resolver = context.getApplicationContext().getContentResolver();

        String[] projection = new String[]{
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.BUCKET_ID,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.ORIENTATION,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT
        };

        String selection = MediaStore.Images.Media.SIZE + " > 0";
        String sortOrder = MediaStore.Images.Media.DATE_ADDED + " DESC, "
                + MediaStore.Images.Media._ID + " DESC";

        try (Cursor cursor = resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder)) {
            if (cursor == null) {
                return items;
            }

            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
            int bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID);
            int bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
            int addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED);
            int modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
            int orientCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.ORIENTATION);
            int widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH);
            int heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                long dateAdded = cursor.getLong(addedCol);
                if (dateAdded <= 0) {
                    dateAdded = cursor.getLong(modifiedCol);
                }
                items.add(new PhotoItem(
                        id,
                        uriForId(WorkspaceMode.IMAGES, id).toString(),
                        SafeSecurityHelper.sanitizeFilename(cursor.getString(nameCol)),
                        cursor.getString(bucketIdCol),
                        SafeSecurityHelper.sanitizeDisplayText(cursor.getString(bucketNameCol), 120, false),
                        dateAdded,
                        cursor.getLong(sizeCol),
                        cursor.getInt(orientCol),
                        cursor.getInt(widthCol),
                        cursor.getInt(heightCol)));
            }
        } catch (SecurityException ignored) {
        }
        return items;
    }

    public static List<PhotoItem> loadAllVideos(Context context) {
        List<PhotoItem> items = new ArrayList<>();
        ContentResolver resolver = context.getApplicationContext().getContentResolver();

        String[] projection = new String[]{
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.DATE_MODIFIED,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.MIME_TYPE
        };

        String selection = MediaStore.Video.Media.SIZE + " > 0";
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC, "
                + MediaStore.Video.Media._ID + " DESC";

        try (Cursor cursor = resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder)) {
            if (cursor == null) {
                return items;
            }

            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID);
            int bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
            int addedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED);
            int modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH);
            int heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT);
            int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                long dateAdded = cursor.getLong(addedCol);
                if (dateAdded <= 0) {
                    dateAdded = cursor.getLong(modifiedCol);
                }
                items.add(new PhotoItem(
                        id,
                        uriForId(WorkspaceMode.VIDEOS, id).toString(),
                        SafeSecurityHelper.sanitizeFilename(cursor.getString(nameCol)),
                        cursor.getString(bucketIdCol),
                        SafeSecurityHelper.sanitizeDisplayText(cursor.getString(bucketNameCol), 120, false),
                        dateAdded,
                        cursor.getLong(sizeCol),
                        0,
                        cursor.getInt(widthCol),
                        cursor.getInt(heightCol),
                        WorkspaceMode.VIDEOS,
                        cursor.getLong(durCol),
                        cursor.getString(mimeCol),
                        0,
                        ""));
            }
        } catch (SecurityException ignored) {
        }
        return items;
    }

    public static List<PhotoItem> loadAllDocuments(Context context, List<String> treeUris) {
        List<PhotoItem> items = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        ContentResolver resolver = context.getApplicationContext().getContentResolver();

        boolean hasAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? Environment.isExternalStorageManager()
                : true;

        if (hasAllFiles) {
            File extRoot = Environment.getExternalStorageDirectory();
            if (extRoot != null && extRoot.exists() && extRoot.canRead()) {
                scanExternalStorageDocuments(extRoot, items, seenIds);
            }
        }

        if (treeUris != null && items.size() < MAX_DOC_ITEMS) {
            for (String treeStr : treeUris) {
                if (treeStr == null || treeStr.isEmpty()) continue;
                try {
                    traverseSafTree(resolver, Uri.parse(treeStr), items, seenIds);
                } catch (Throwable ignored) {
                }
                if (items.size() >= MAX_DOC_ITEMS) {
                    break;
                }
            }
        }

        // Additional fallback on Android 8–10 via MediaStore.Files
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && items.size() < MAX_DOC_ITEMS) {
            loadLegacyMediaStoreDocuments(resolver, items, seenIds);
        }

        items.sort((a, b) -> {
            int c = Long.compare(b.dateAddedSeconds, a.dateAddedSeconds);
            return c != 0 ? c : Long.compare(b.sizeBytes, a.sizeBytes);
        });
        return items;
    }

    private static void scanExternalStorageDocuments(
            File rootDir, List<PhotoItem> out, Set<Long> seenIds) {
        ArrayDeque<FileDepth> queue = new ArrayDeque<>();
        queue.add(new FileDepth(rootDir, 0));

        while (!queue.isEmpty() && out.size() < MAX_DOC_ITEMS) {
            FileDepth node = queue.poll();
            if (node == null) break;
            File[] children = node.dir.listFiles();
            if (children == null) continue;

            String folderId = node.dir.getAbsolutePath();
            String folderName = node.dir.getName();
            if (folderName == null || folderName.isEmpty() || node.depth == 0) {
                folderName = "Device Storage";
            }

            for (File child : children) {
                if (out.size() >= MAX_DOC_ITEMS) break;
                String name = child.getName();
                if (name == null || name.startsWith(".")) {
                    continue;
                }
                if (child.isDirectory()) {
                    if (node.depth >= 5) continue;
                    // Skip Android/data and Android/obb app sandboxes; allow Android/media (e.g. WhatsApp Docs)
                    if (node.depth == 1 && "Android".equalsIgnoreCase(node.dir.getName())
                            && ("data".equalsIgnoreCase(name) || "obb".equalsIgnoreCase(name))) {
                        continue;
                    }
                    queue.add(new FileDepth(child, node.depth + 1));
                    continue;
                }

                long size = child.length();
                if (size <= 0L) continue;
                String mime = guessMimeForName(name);
                if (!isSupportedDocument(name, mime)) {
                    continue;
                }
                String uriStr = Uri.fromFile(child).toString();
                long stableId = FormatUtils.stableIdForKey(uriStr);
                if (!seenIds.add(stableId)) {
                    continue;
                }
                out.add(new PhotoItem(
                        stableId,
                        uriStr,
                        SafeSecurityHelper.sanitizeFilename(name),
                        folderId,
                        SafeSecurityHelper.sanitizeDisplayText(folderName, 120, false),
                        child.lastModified() / 1000L,
                        size,
                        0, 0, 0,
                        WorkspaceMode.DOCUMENTS,
                        0L,
                        mime,
                        0,
                        ""));
            }
        }
    }

    private static String guessMimeForName(String name) {
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toLowerCase(Locale.US);
            if ("apk".equals(ext)) return "application/vnd.android.package-archive";
            String guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (guessed != null) return guessed;
        }
        return "";
    }

    private static final class FileDepth {
        final File dir;
        final int depth;

        FileDepth(File dir, int depth) {
            this.dir = dir;
            this.depth = depth;
        }
    }

    private static void traverseSafTree(
            ContentResolver resolver,
            Uri treeUri,
            List<PhotoItem> out,
            Set<Long> seenIds) {
        String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
        String rootLabel = extractFolderDisplayName(resolver, treeUri, rootDocId);

        ArrayDeque<SafFolderNode> queue = new ArrayDeque<>();
        queue.add(new SafFolderNode(rootDocId, rootLabel, 0));

        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
        };

        while (!queue.isEmpty() && out.size() < MAX_DOC_ITEMS) {
            SafFolderNode node = queue.poll();
            if (node == null) break;
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, node.docId);

            try (Cursor c = resolver.query(childrenUri, projection, null, null, null)) {
                if (c == null) continue;
                int idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                int mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
                int modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                int sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);

                while (c.moveToNext() && out.size() < MAX_DOC_ITEMS) {
                    if (idCol < 0) continue;
                    String docId = c.getString(idCol);
                    String name = nameCol >= 0 ? c.getString(nameCol) : "";
                    String mime = mimeCol >= 0 ? c.getString(mimeCol) : "";
                    long modMillis = modCol >= 0 ? c.getLong(modCol) : 0L;
                    long size = sizeCol >= 0 ? c.getLong(sizeCol) : 0L;

                    if (name == null || name.startsWith(".")) {
                        continue;
                    }
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        if (node.depth < MAX_SAF_DEPTH && !"Android".equalsIgnoreCase(name)) {
                            queue.add(new SafFolderNode(docId, name, node.depth + 1));
                        }
                        continue;
                    }
                    if (size <= 0L || !isSupportedDocument(name, mime)) {
                        continue;
                    }
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    String uriStr = docUri.toString();
                    long stableId = FormatUtils.stableIdForKey(uriStr);
                    if (!seenIds.add(stableId)) {
                        continue;
                    }
                    String bucketKey = node.depth == 0 ? treeUri.toString() : (treeUri + "#" + node.docId);
                    out.add(new PhotoItem(
                            stableId,
                            uriStr,
                            SafeSecurityHelper.sanitizeFilename(name),
                            bucketKey,
                            SafeSecurityHelper.sanitizeDisplayText(node.displayName, 120, false),
                            modMillis / 1000L,
                            size,
                            0,
                            0,
                            0,
                            WorkspaceMode.DOCUMENTS,
                            0L,
                            mime,
                            0,
                            ""));
                }
            } catch (SecurityException ignored) {
            }
        }
    }

    private static String extractFolderDisplayName(
            ContentResolver resolver, Uri treeUri, String rootDocId) {
        try {
            Uri rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId);
            try (Cursor c = resolver.query(
                    rootUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    if (name != null && !name.isEmpty()) {
                        return name;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (rootDocId != null) {
            int colon = rootDocId.lastIndexOf(':');
            if (colon >= 0 && colon < rootDocId.length() - 1) {
                String tail = rootDocId.substring(colon + 1);
                int slash = tail.lastIndexOf('/');
                return slash >= 0 ? tail.substring(slash + 1) : tail;
            }
        }
        return "Documents";
    }

    @SuppressWarnings("deprecation")
    private static void loadLegacyMediaStoreDocuments(
            ContentResolver resolver,
            List<PhotoItem> out,
            Set<Long> seenIds) {
        Uri filesUri = MediaStore.Files.getContentUri("external");
        String[] projection = new String[]{
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.DATE_ADDED,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Images.Media.BUCKET_ID,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        };
        String selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "="
                + MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
                + " AND " + MediaStore.Files.FileColumns.SIZE + " > 0";
        String sortOrder = MediaStore.Files.FileColumns.DATE_ADDED + " DESC";

        try (Cursor c = resolver.query(filesUri, projection, selection, null, sortOrder)) {
            if (c == null) return;
            int idCol = c.getColumnIndex(MediaStore.Files.FileColumns._ID);
            int nameCol = c.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
            int mimeCol = c.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
            int addedCol = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED);
            int modCol = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
            int sizeCol = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
            int bIdCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_ID);
            int bNameCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);

            while (c.moveToNext() && out.size() < MAX_DOC_ITEMS) {
                if (idCol < 0) continue;
                long rawId = c.getLong(idCol);
                String name = nameCol >= 0 ? c.getString(nameCol) : "";
                String mime = mimeCol >= 0 ? c.getString(mimeCol) : "";
                if (name == null || !isSupportedDocument(name, mime)) {
                    continue;
                }
                if (!seenIds.add(rawId)) {
                    continue;
                }
                long date = addedCol >= 0 ? c.getLong(addedCol) : 0L;
                if (date <= 0 && modCol >= 0) {
                    date = c.getLong(modCol);
                }
                String bId = bIdCol >= 0 ? c.getString(bIdCol) : "legacy_docs";
                String bName = bNameCol >= 0 ? c.getString(bNameCol) : "Downloads";
                out.add(new PhotoItem(
                        rawId,
                        uriForId(WorkspaceMode.DOCUMENTS, rawId).toString(),
                        SafeSecurityHelper.sanitizeFilename(name),
                        bId != null ? bId : "legacy_docs",
                        bName != null && !bName.isEmpty()
                                ? SafeSecurityHelper.sanitizeDisplayText(bName, 120, false)
                                : "Downloads",
                        date,
                        sizeCol >= 0 ? c.getLong(sizeCol) : 0L,
                        0, 0, 0,
                        WorkspaceMode.DOCUMENTS,
                        0L,
                        mime,
                        0,
                        ""));
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isSupportedDocument(String displayName, String mimeType) {
        if (displayName != null) {
            int dot = displayName.lastIndexOf('.');
            if (dot >= 0 && dot < displayName.length() - 1) {
                String ext = displayName.substring(dot + 1).toLowerCase(Locale.US);
                if (EXCLUDED_DOC_EXTS.contains(ext)) {
                    return false;
                }
                if (SUPPORTED_DOC_EXTS.contains(ext)) {
                    return true;
                }
            }
        }
        if (mimeType != null) {
            String lower = mimeType.toLowerCase(Locale.US);
            return lower.equals("application/pdf")
                    || lower.equals("application/vnd.android.package-archive")
                    || lower.contains("officedocument")
                    || lower.contains("msword")
                    || lower.contains("ms-excel")
                    || lower.contains("ms-powerpoint");
        }
        return false;
    }

    public static String readTextSnippet(Context context, PhotoItem docItem) {
        if (docItem == null || docItem.contentUri == null || docItem.contentUri.isEmpty()) {
            return "";
        }
        Uri parsedUri = Uri.parse(docItem.contentUri);
        if (!SafeSecurityHelper.isSafeMediaUri(context, parsedUri)) {
            return "";
        }
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        try (InputStream is = resolver.openInputStream(parsedUri)) {
            if (is == null) return "";
            byte[] rawBuf = new byte[8 * 1024];
            int totalRead = 0;
            while (totalRead < rawBuf.length) {
                int r = is.read(rawBuf, totalRead, rawBuf.length - totalRead);
                if (r <= 0) break;
                totalRead += r;
            }
            if (totalRead <= 0) return "";
            String sample = new String(rawBuf, 0, totalRead, StandardCharsets.UTF_8);
            BufferedReader br = new BufferedReader(new java.io.StringReader(sample));
            StringBuilder sb = new StringBuilder();
            String line;
            int lines = 0;
            while (lines < 6 && sb.length() < 320 && (line = br.readLine()) != null) {
                String clean = SafeSecurityHelper.sanitizeDisplayText(line, 180, false);
                if (!clean.isEmpty()) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(clean);
                    lines++;
                }
            }
            return SafeSecurityHelper.sanitizeDisplayText(sb.toString(), 320, true);
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static List<Long> deleteDocumentsBlocking(Context context, List<PhotoItem> targets) {
        List<Long> deletedIds = new ArrayList<>();
        if (targets == null || targets.isEmpty()) {
            return deletedIds;
        }
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        List<String> deletedPaths = new ArrayList<>();
        for (PhotoItem item : targets) {
            if (item == null || item.contentUri == null || item.contentUri.isEmpty()) {
                continue;
            }
            Uri uri = Uri.parse(item.contentUri);
            try {
                if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                    File f = new File(uri.getPath());
                    if (!f.exists() || f.delete()) {
                        deletedIds.add(item.id);
                        deletedPaths.add(f.getAbsolutePath());
                    }
                } else if (DocumentsContract.isDocumentUri(context, uri)) {
                    if (DocumentsContract.deleteDocument(resolver, uri)) {
                        deletedIds.add(item.id);
                    }
                } else {
                    int rows = resolver.delete(uri, null, null);
                    if (rows > 0) {
                        deletedIds.add(item.id);
                    }
                }
            } catch (Throwable ignored) {
                if (!documentExists(resolver, uri)) {
                    deletedIds.add(item.id);
                }
            }
        }
        if (!deletedPaths.isEmpty()) {
            try {
                MediaScannerConnection.scanFile(
                        context.getApplicationContext(),
                        deletedPaths.toArray(new String[0]),
                        null,
                        null);
            } catch (Throwable ignored) {
            }
        }
        return deletedIds;
    }

    private static boolean documentExists(ContentResolver resolver, Uri uri) {
        try (Cursor c = resolver.query(uri, new String[]{"_display_name"}, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Queries MediaStore to find which IDs from candidateIds still exist on the device.
     */
    public static Set<Long> findExistingIds(Context context, Collection<Long> candidateIds) {
        return findExistingIds(context, WorkspaceMode.IMAGES, candidateIds);
    }

    public static Set<Long> findExistingIds(
            Context context, WorkspaceMode mode, Collection<Long> candidateIds) {
        Set<Long> existing = new HashSet<>();
        if (candidateIds == null || candidateIds.isEmpty() || mode == WorkspaceMode.DOCUMENTS) {
            return existing;
        }
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        Uri baseUri = mode == WorkspaceMode.VIDEOS
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

        List<Long> idList = new ArrayList<>(candidateIds);
        String[] projection = new String[]{MediaStore.MediaColumns._ID};

        for (int start = 0; start < idList.size(); start += DELETE_BATCH_LIMIT) {
            int end = Math.min(idList.size(), start + DELETE_BATCH_LIMIT);
            List<Long> chunk = idList.subList(start, end);
            StringBuilder where = new StringBuilder(MediaStore.MediaColumns._ID).append(" IN (");
            String[] args = new String[chunk.size()];
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) where.append(',');
                where.append('?');
                args[i] = String.valueOf(chunk.get(i));
            }
            where.append(')');

            try (Cursor c = resolver.query(baseUri, projection, where.toString(), args, null)) {
                if (c != null) {
                    int col = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                    while (c.moveToNext()) {
                        existing.add(c.getLong(col));
                    }
                }
            } catch (SecurityException ignored) {
                break;
            }
        }
        return existing;
    }

    private static final class SafFolderNode {
        final String docId;
        final String displayName;
        final int depth;

        SafFolderNode(String docId, String displayName, int depth) {
            this.docId = docId;
            this.displayName = displayName != null && !displayName.isEmpty() ? displayName : "Folder";
            this.depth = depth;
        }
    }

    /**
     * Coordinates multi-chunk OS deletion on API 30+ and sequential deletion on API 26–29
     * for both Images and Videos.
     */
    public static final class BatchDeleteRunner {
        public interface Callback {
            void onCompleted(List<Long> deletedIds, boolean cancelled);
            void onError(String message);
        }

        private final Activity activity;
        private final WorkspaceMode mode;
        private final int requestCode;
        private final Callback callback;
        private final List<Long> pendingIds = new ArrayList<>();
        private final List<Long> currentChunkIds = new ArrayList<>();
        private final List<Long> deletedIds = new ArrayList<>();
        private int cursorIndex = 0;
        private long api29PendingRecoverId = -1L;

        public BatchDeleteRunner(Activity activity, int requestCode, Callback callback) {
            this(activity, WorkspaceMode.IMAGES, requestCode, callback);
        }

        public BatchDeleteRunner(
                Activity activity, WorkspaceMode mode, int requestCode, Callback callback) {
            this.activity = activity;
            this.mode = mode != null ? mode : WorkspaceMode.IMAGES;
            this.requestCode = requestCode;
            this.callback = callback;
        }

        public void start(List<Long> targetIds) {
            pendingIds.clear();
            currentChunkIds.clear();
            deletedIds.clear();
            cursorIndex = 0;
            api29PendingRecoverId = -1L;

            if (targetIds == null || targetIds.isEmpty()) {
                callback.onCompleted(deletedIds, false);
                return;
            }

            Set<Long> existing = findExistingIds(activity, mode, targetIds);
            for (Long id : targetIds) {
                if (existing.contains(id)) {
                    pendingIds.add(id);
                } else {
                    deletedIds.add(id);
                }
            }

            if (cursorIndex >= pendingIds.size()) {
                callback.onCompleted(deletedIds, false);
                return;
            }
            processNext();
        }

        private void processNext() {
            if (cursorIndex >= pendingIds.size()) {
                callback.onCompleted(deletedIds, false);
                return;
            }

            ContentResolver resolver = activity.getContentResolver();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                int end = Math.min(pendingIds.size(), cursorIndex + DELETE_BATCH_LIMIT);
                currentChunkIds.clear();
                List<Uri> uris = new ArrayList<>(end - cursorIndex);
                for (int i = cursorIndex; i < end; i++) {
                    long id = pendingIds.get(i);
                    currentChunkIds.add(id);
                    uris.add(uriForId(mode, id));
                }
                cursorIndex = end;

                try {
                    PendingIntent pi = MediaStore.createDeleteRequest(resolver, uris);
                    activity.startIntentSenderForResult(
                            pi.getIntentSender(), requestCode, null, 0, 0, 0);
                } catch (Exception e) {
                    callback.onError(e.getMessage() != null ? e.getMessage() : "Delete failed");
                }
                return;
            }

            // Android 8–10 (API 26–29)
            while (cursorIndex < pendingIds.size()) {
                long id = pendingIds.get(cursorIndex);
                Uri uri = uriForId(mode, id);
                try {
                    int rows = resolver.delete(uri, null, null);
                    if (rows >= 0) {
                        deletedIds.add(id);
                    }
                    cursorIndex++;
                } catch (SecurityException se) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                            && se instanceof RecoverableSecurityException) {
                        RecoverableSecurityException rse = (RecoverableSecurityException) se;
                        api29PendingRecoverId = id;
                        try {
                            IntentSender sender = rse.getUserAction().getActionIntent().getIntentSender();
                            activity.startIntentSenderForResult(sender, requestCode, null, 0, 0, 0);
                            return;
                        } catch (IntentSender.SendIntentException sie) {
                            cursorIndex++;
                        }
                    } else {
                        cursorIndex++;
                    }
                }
            }
            callback.onCompleted(deletedIds, false);
        }

        public void handleActivityResult(int reqCode, int resultCode) {
            if (reqCode != requestCode) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (resultCode == Activity.RESULT_OK) {
                    deletedIds.addAll(currentChunkIds);
                    currentChunkIds.clear();
                    processNext();
                } else {
                    currentChunkIds.clear();
                    callback.onCompleted(deletedIds, true);
                }
            } else {
                if (resultCode == Activity.RESULT_OK && api29PendingRecoverId >= 0) {
                    long id = api29PendingRecoverId;
                    api29PendingRecoverId = -1L;
                    try {
                        activity.getContentResolver().delete(uriForId(mode, id), null, null);
                        deletedIds.add(id);
                    } catch (SecurityException ignored) {
                    }
                    cursorIndex++;
                    processNext();
                } else {
                    api29PendingRecoverId = -1L;
                    callback.onCompleted(deletedIds, true);
                }
            }
        }
    }
}
