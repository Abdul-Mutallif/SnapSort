package com.swipeclean.gallery.model;

import com.swipeclean.gallery.data.BlurDetector;
import com.swipeclean.gallery.data.DuplicateDetector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure state machine managing the swipe queue, sort modes (including Blurry First & Duplicates),
 * kept history, bin queue, compare photo tracking, and undo stack.
 * Mapping: RIGHT -> DELETE (move to Bin), LEFT -> KEEP.
 */
public final class SwipeSession {
    public static final int MAX_UNDO_HISTORY = 100;

    public enum Decision {
        KEEP,
        DELETE
    }

    public enum SortMode {
        NEWEST,
        OLDEST,
        LARGEST,
        BLURRY_FIRST,
        DUPLICATES
    }

    public static final class SwipeAction {
        public final PhotoItem photo;
        public final Decision decision;
        public final PhotoItem previousComparePhoto;

        public SwipeAction(PhotoItem photo, Decision decision, PhotoItem previousComparePhoto) {
            this.photo = photo;
            this.decision = decision;
            this.previousComparePhoto = previousComparePhoto;
        }
    }

    private final List<PhotoItem> allPhotos = new ArrayList<>();
    private final List<PhotoItem> deck = new ArrayList<>();
    private final Set<Long> keptIds = new HashSet<>();
    private final LinkedHashSet<Long> binIds = new LinkedHashSet<>();
    private final Map<Long, Float> blurScores = new HashMap<>();
    private final Map<Long, Long> dHashMap = new HashMap<>();
    private final Map<Long, String> duplicateBadges = new HashMap<>();
    private final Map<Long, PhotoItem> duplicateCompareTargets = new HashMap<>();
    private final ArrayDeque<SwipeAction> undoStack = new ArrayDeque<>();

    private String activeBucketId = AlbumBucket.ALL_ID;
    private SortMode sortMode = SortMode.NEWEST;
    private PhotoItem comparePhoto;

    public void loadState(
            List<PhotoItem> galleryPhotos,
            Collection<Long> initialBinIds,
            Collection<Long> initialKeptIds) {
        allPhotos.clear();
        if (galleryPhotos != null) {
            allPhotos.addAll(galleryPhotos);
        }

        binIds.clear();
        if (initialBinIds != null) {
            binIds.addAll(initialBinIds);
        }

        keptIds.clear();
        if (initialKeptIds != null) {
            keptIds.addAll(initialKeptIds);
        }
        keptIds.removeAll(binIds);

        Set<Long> existingIds = new HashSet<>(allPhotos.size());
        for (PhotoItem item : allPhotos) {
            existingIds.add(item.id);
        }
        binIds.retainAll(existingIds);
        keptIds.retainAll(existingIds);
        if (comparePhoto != null && !existingIds.contains(comparePhoto.id)) {
            comparePhoto = null;
        }
        pruneUndoStackToExisting(existingIds);

        rebuildDeck();
    }

    public void setBlurScores(Map<Long, Float> sharpnessMap) {
        blurScores.clear();
        if (sharpnessMap != null) {
            blurScores.putAll(sharpnessMap);
        }
    }

    public void mergeImageMetrics(Map<Long, BlurDetector.ImageMetrics> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            return;
        }
        for (Map.Entry<Long, BlurDetector.ImageMetrics> entry : metrics.entrySet()) {
            Long id = entry.getKey();
            BlurDetector.ImageMetrics m = entry.getValue();
            if (id != null && m != null && m.sharpness >= 0f) {
                blurScores.put(id, m.sharpness);
            }
        }
    }

    public float getBlurScore(long photoId) {
        Float score = blurScores.get(photoId);
        return score != null ? score : -1f;
    }

    public void setDHashes(Map<Long, Long> hashes) {
        dHashMap.clear();
        if (hashes != null) {
            dHashMap.putAll(hashes);
        }
    }

    public void mergeDHashes(Map<Long, Long> hashes) {
        if (hashes != null && !hashes.isEmpty()) {
            dHashMap.putAll(hashes);
        }
    }

    public Map<Long, Long> snapshotDHashes() {
        return new HashMap<>(dHashMap);
    }

    public List<PhotoItem> snapshotUnreviewedInActiveBucket() {
        List<PhotoItem> out = new ArrayList<>();
        for (PhotoItem item : allPhotos) {
            if (matchesActiveBucket(item) && !binIds.contains(item.id) && !keptIds.contains(item.id)) {
                out.add(item);
            }
        }
        return out;
    }

    public List<PhotoItem> snapshotKeptInActiveBucket() {
        List<PhotoItem> out = new ArrayList<>();
        for (PhotoItem item : allPhotos) {
            if (matchesActiveBucket(item) && keptIds.contains(item.id) && !binIds.contains(item.id)) {
                out.add(item);
            }
        }
        return out;
    }

    public void applyDuplicateResult(DuplicateDetector.DuplicateResult result) {
        deck.clear();
        duplicateBadges.clear();
        duplicateCompareTargets.clear();
        if (result == null) {
            return;
        }
        for (PhotoItem item : result.orderedDuplicates) {
            if (matchesActiveBucket(item) && !binIds.contains(item.id) && !keptIds.contains(item.id)) {
                deck.add(item);
            }
        }
        duplicateBadges.putAll(result.badgeLabels);
        duplicateCompareTargets.putAll(result.compareTargets);
    }

    public String getDuplicateBadge(long photoId) {
        return duplicateBadges.get(photoId);
    }

    public void setSortMode(SortMode mode) {
        SortMode next = mode != null ? mode : SortMode.NEWEST;
        if (next != sortMode) {
            sortMode = next;
            rebuildDeck();
        }
    }

    public SortMode getSortMode() {
        return sortMode;
    }

    public void setActiveBucket(String bucketId) {
        String next = bucketId != null ? bucketId : AlbumBucket.ALL_ID;
        if (!next.equals(activeBucketId)) {
            activeBucketId = next;
            undoStack.clear();
            rebuildDeck();
        }
    }

    public String getActiveBucketId() {
        return activeBucketId;
    }

    public PhotoItem getComparePhoto() {
        PhotoItem top = currentCard();
        if (sortMode == SortMode.DUPLICATES && top != null) {
            PhotoItem dupTarget = duplicateCompareTargets.get(top.id);
            if (dupTarget != null && !binIds.contains(dupTarget.id)) {
                return dupTarget;
            }
        }
        return comparePhoto;
    }

    public void rebuildDeck() {
        deck.clear();
        duplicateBadges.clear();
        duplicateCompareTargets.clear();

        if (sortMode == SortMode.DUPLICATES) {
            List<PhotoItem> unreviewed = new ArrayList<>();
            List<PhotoItem> keptRefs = new ArrayList<>();
            for (PhotoItem item : allPhotos) {
                if (!matchesActiveBucket(item) || binIds.contains(item.id)) {
                    continue;
                }
                if (keptIds.contains(item.id)) {
                    keptRefs.add(item);
                } else {
                    unreviewed.add(item);
                }
            }
            DuplicateDetector.DuplicateResult dupResult =
                    DuplicateDetector.buildDuplicateDeck(unreviewed, keptRefs, dHashMap);
            deck.addAll(dupResult.orderedDuplicates);
            duplicateBadges.putAll(dupResult.badgeLabels);
            duplicateCompareTargets.putAll(dupResult.compareTargets);
            return;
        }

        for (PhotoItem item : allPhotos) {
            if (binIds.contains(item.id) || keptIds.contains(item.id)) {
                continue;
            }
            if (!matchesActiveBucket(item)) {
                continue;
            }
            deck.add(item);
        }
        applyActiveSort(deck);
    }

    private void applyActiveSort(List<PhotoItem> items) {
        switch (sortMode) {
            case OLDEST:
                items.sort((a, b) -> {
                    int c = Long.compare(a.dateAddedSeconds, b.dateAddedSeconds);
                    return c != 0 ? c : Long.compare(a.id, b.id);
                });
                break;
            case LARGEST:
                items.sort((a, b) -> {
                    int c = Long.compare(b.sizeBytes, a.sizeBytes);
                    return c != 0 ? c : Long.compare(b.dateAddedSeconds, a.dateAddedSeconds);
                });
                break;
            case BLURRY_FIRST:
                items.sort((a, b) -> {
                    float sa = getBlurScore(a.id);
                    float sb = getBlurScore(b.id);
                    boolean hasA = sa >= 0f;
                    boolean hasB = sb >= 0f;
                    if (hasA && hasB) {
                        int c = Float.compare(sa, sb);
                        return c != 0 ? c : Long.compare(b.dateAddedSeconds, a.dateAddedSeconds);
                    }
                    if (hasA != hasB) {
                        return hasA ? -1 : 1;
                    }
                    return Long.compare(b.dateAddedSeconds, a.dateAddedSeconds);
                });
                break;
            case NEWEST:
            default:
                break;
        }
    }

    public boolean needsBlurScan() {
        return sortMode == SortMode.BLURRY_FIRST;
    }

    public boolean needsDuplicateScan() {
        return sortMode == SortMode.DUPLICATES;
    }

    public List<PhotoItem> getUnscannedPhotosInActiveBucket() {
        List<PhotoItem> missing = new ArrayList<>();
        for (PhotoItem item : deck) {
            if (!blurScores.containsKey(item.id)) {
                missing.add(item);
            }
        }
        return missing;
    }

    public List<PhotoItem> getUnscannedDHashPhotosInActiveBucket() {
        List<PhotoItem> missing = new ArrayList<>();
        for (PhotoItem item : allPhotos) {
            if (!matchesActiveBucket(item) || binIds.contains(item.id)) {
                continue;
            }
            if (!dHashMap.containsKey(item.id)) {
                missing.add(item);
            }
        }
        return missing;
    }

    public PhotoItem currentCard() {
        return deck.isEmpty() ? null : deck.get(0);
    }

    public List<PhotoItem> peekUpcoming(int maxCount) {
        int count = Math.min(maxCount, deck.size());
        return new ArrayList<>(deck.subList(0, count));
    }

    public int getRemainingCount() {
        return deck.size();
    }

    public int getBinCount() {
        return binIds.size();
    }

    public int getKeptCount() {
        return keptIds.size();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public SwipeAction swipeCurrent(Decision decision) {
        if (deck.isEmpty() || decision == null) {
            return null;
        }
        PhotoItem top = deck.remove(0);
        PhotoItem prevCompare = comparePhoto;

        if (decision == Decision.DELETE) {
            keptIds.remove(top.id);
            binIds.add(top.id);
        } else {
            binIds.remove(top.id);
            keptIds.add(top.id);
            comparePhoto = top;
        }
        SwipeAction action = new SwipeAction(top, decision, prevCompare);
        undoStack.push(action);
        while (undoStack.size() > MAX_UNDO_HISTORY) {
            undoStack.removeLast();
        }
        return action;
    }

    public SwipeAction undo() {
        if (undoStack.isEmpty()) {
            return null;
        }
        SwipeAction action = undoStack.pop();
        if (action.decision == Decision.DELETE) {
            binIds.remove(action.photo.id);
        } else {
            keptIds.remove(action.photo.id);
            comparePhoto = action.previousComparePhoto;
        }
        if (matchesActiveBucket(action.photo) && !deck.contains(action.photo)) {
            deck.add(0, action.photo);
        }
        return action;
    }

    public boolean restoreFromBin(long photoId) {
        if (!binIds.remove(photoId)) {
            return false;
        }
        keptIds.remove(photoId);
        removeFromUndoStack(photoId);

        PhotoItem found = findPhotoById(photoId);
        if (found != null && matchesActiveBucket(found) && !deck.contains(found)) {
            deck.add(0, found);
        }
        return true;
    }

    public int restoreAllFromBin() {
        int count = binIds.size();
        if (count == 0) {
            return 0;
        }
        Set<Long> restored = new HashSet<>(binIds);
        binIds.clear();
        keptIds.removeAll(restored);
        for (long id : restored) {
            removeFromUndoStack(id);
        }
        rebuildDeck();
        return count;
    }

    public void removePermanentlyDeleted(Collection<Long> deletedIds) {
        if (deletedIds == null || deletedIds.isEmpty()) {
            return;
        }
        Set<Long> removed = new HashSet<>(deletedIds);
        binIds.removeAll(removed);
        keptIds.removeAll(removed);
        if (comparePhoto != null && removed.contains(comparePhoto.id)) {
            comparePhoto = null;
        }
        for (Long id : removed) {
            blurScores.remove(id);
            dHashMap.remove(id);
            duplicateBadges.remove(id);
            duplicateCompareTargets.remove(id);
        }
        Iterator<PhotoItem> it = allPhotos.iterator();
        while (it.hasNext()) {
            if (removed.contains(it.next().id)) {
                it.remove();
            }
        }
        Iterator<PhotoItem> deckIt = deck.iterator();
        while (deckIt.hasNext()) {
            if (removed.contains(deckIt.next().id)) {
                deckIt.remove();
            }
        }
        for (long id : removed) {
            removeFromUndoStack(id);
        }
    }

    public void resetKeptForActiveBucket() {
        if (AlbumBucket.ALL_ID.equals(activeBucketId)) {
            keptIds.clear();
        } else {
            for (PhotoItem item : allPhotos) {
                if (activeBucketId.equals(item.bucketId)) {
                    keptIds.remove(item.id);
                }
            }
        }
        comparePhoto = null;
        undoStack.clear();
        rebuildDeck();
    }

    public List<PhotoItem> getBinPhotosNewestFirst() {
        List<PhotoItem> result = new ArrayList<>(binIds.size());
        List<Long> orderedIds = new ArrayList<>(binIds);
        Collections.reverse(orderedIds);
        for (long id : orderedIds) {
            PhotoItem item = findPhotoById(id);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    public long getBinTotalBytes() {
        long total = 0L;
        for (long id : binIds) {
            PhotoItem item = findPhotoById(id);
            if (item != null) {
                total += item.sizeBytes;
            }
        }
        return total;
    }

    public List<Long> getOrderedBinIds() {
        return new ArrayList<>(binIds);
    }

    public Set<Long> getKeptIds() {
        return new HashSet<>(keptIds);
    }

    public List<AlbumBucket> buildAlbumBuckets() {
        List<AlbumBucket> buckets = new ArrayList<>();
        int totalUnreviewed = 0;
        long totalUnreviewedBytes = 0L;
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Long> bytesByBucket = new HashMap<>();
        Map<String, String> names = new HashMap<>();

        for (PhotoItem item : allPhotos) {
            boolean unreviewed = !binIds.contains(item.id) && !keptIds.contains(item.id);
            if (unreviewed) {
                totalUnreviewed++;
                totalUnreviewedBytes += item.sizeBytes;
            }
            int[] pair = counts.get(item.bucketId);
            if (pair == null) {
                pair = new int[2];
                counts.put(item.bucketId, pair);
                names.put(item.bucketId, item.bucketName);
                bytesByBucket.put(item.bucketId, 0L);
            }
            if (unreviewed) {
                pair[0]++;
                bytesByBucket.put(item.bucketId, bytesByBucket.get(item.bucketId) + item.sizeBytes);
            }
            pair[1]++;
        }

        buckets.add(new AlbumBucket(
                AlbumBucket.ALL_ID,
                "All Photos",
                totalUnreviewed,
                allPhotos.size(),
                totalUnreviewedBytes));
        List<AlbumBucket> folderBuckets = new ArrayList<>();
        for (String bucketId : counts.keySet()) {
            int[] pair = counts.get(bucketId);
            long bytes = bytesByBucket.getOrDefault(bucketId, 0L);
            folderBuckets.add(new AlbumBucket(bucketId, names.get(bucketId), pair[0], pair[1], bytes));
        }
        folderBuckets.sort((a, b) -> Integer.compare(b.unreviewedCount, a.unreviewedCount));
        buckets.addAll(folderBuckets);
        return buckets;
    }

    private PhotoItem findPhotoById(long id) {
        for (PhotoItem item : allPhotos) {
            if (item.id == id) {
                return item;
            }
        }
        return null;
    }

    private boolean matchesActiveBucket(PhotoItem item) {
        return AlbumBucket.ALL_ID.equals(activeBucketId) || activeBucketId.equals(item.bucketId);
    }

    private void removeFromUndoStack(long photoId) {
        Iterator<SwipeAction> it = undoStack.iterator();
        while (it.hasNext()) {
            if (it.next().photo.id == photoId) {
                it.remove();
            }
        }
    }

    private void pruneUndoStackToExisting(Set<Long> existingIds) {
        Iterator<SwipeAction> it = undoStack.iterator();
        while (it.hasNext()) {
            if (!existingIds.contains(it.next().photo.id)) {
                it.remove();
            }
        }
    }
}
