package com.swipeclean.gallery.data;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import com.swipeclean.gallery.model.PhotoItem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Handles MediaStore queries and safe cross-version deletion (Android 8 through 16+).
 */
public final class MediaRepository {
    private static final int DELETE_BATCH_LIMIT = 200;

    private MediaRepository() {}

    public static Uri uriForId(long id) {
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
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
                        uriForId(id).toString(),
                        cursor.getString(nameCol),
                        cursor.getString(bucketIdCol),
                        cursor.getString(bucketNameCol),
                        dateAdded,
                        cursor.getLong(sizeCol),
                        cursor.getInt(orientCol),
                        cursor.getInt(widthCol),
                        cursor.getInt(heightCol)
                ));
            }
        } catch (SecurityException ignored) {
            // Permission revoked or missing; return empty list gracefully.
        }
        return items;
    }

    /**
     * Queries MediaStore to find which IDs from candidateIds still exist on the device.
     */
    public static Set<Long> findExistingIds(Context context, Collection<Long> candidateIds) {
        Set<Long> existing = new HashSet<>();
        if (candidateIds == null || candidateIds.isEmpty()) {
            return existing;
        }
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        List<Long> idList = new ArrayList<>(candidateIds);
        String[] projection = new String[]{MediaStore.Images.Media._ID};

        for (int start = 0; start < idList.size(); start += DELETE_BATCH_LIMIT) {
            int end = Math.min(idList.size(), start + DELETE_BATCH_LIMIT);
            List<Long> chunk = idList.subList(start, end);
            StringBuilder where = new StringBuilder(MediaStore.Images.Media._ID).append(" IN (");
            String[] args = new String[chunk.size()];
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) where.append(',');
                where.append('?');
                args[i] = String.valueOf(chunk.get(i));
            }
            where.append(')');

            try (Cursor c = resolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    where.toString(),
                    args,
                    null)) {
                if (c != null) {
                    int col = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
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

    /**
     * Coordinates multi-chunk OS deletion on API 30+ and sequential deletion on API 26–29.
     */
    public static final class BatchDeleteRunner {
        public interface Callback {
            void onCompleted(List<Long> deletedIds, boolean cancelled);
            void onError(String message);
        }

        private final Activity activity;
        private final int requestCode;
        private final Callback callback;
        private final List<Long> pendingIds = new ArrayList<>();
        private final List<Long> currentChunkIds = new ArrayList<>();
        private final List<Long> deletedIds = new ArrayList<>();
        private int cursorIndex = 0;
        private long api29PendingRecoverId = -1L;

        public BatchDeleteRunner(Activity activity, int requestCode, Callback callback) {
            this.activity = activity;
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

            Set<Long> existing = findExistingIds(activity, targetIds);
            for (Long id : targetIds) {
                if (existing.contains(id)) {
                    pendingIds.add(id);
                } else {
                    // Already gone externally — mark as cleaned.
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
                    uris.add(uriForId(id));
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
                Uri uri = uriForId(id);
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
                        activity.getContentResolver().delete(uriForId(id), null, null);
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
