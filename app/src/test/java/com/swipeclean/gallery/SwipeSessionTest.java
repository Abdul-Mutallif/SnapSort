package com.swipeclean.gallery;

import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.SwipeSession;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SwipeSessionTest {

    private static PhotoItem photo(long id, String bucketId, String bucketName, long dateSec, long bytes) {
        return new PhotoItem(
                id,
                "content://media/external/images/media/" + id,
                "IMG_" + id + ".jpg",
                bucketId,
                bucketName,
                dateSec,
                bytes,
                0,
                1080,
                1920);
    }

    @Test
    public void swipeRightMovesToBinAndSwipeLeftKeepsAndTracksComparePhoto() {
        SwipeSession session = new SwipeSession();
        PhotoItem p1 = photo(1, "cam", "Camera", 1700000001L, 1000);
        PhotoItem p2 = photo(2, "cam", "Camera", 1700000002L, 2000);
        PhotoItem p3 = photo(3, "ss", "Screenshots", 1700000003L, 500);
        session.loadState(Arrays.asList(p1, p2, p3), Collections.emptyList(), Collections.emptySet());

        assertNull(session.getComparePhoto());

        // Swipe RIGHT -> DELETE (Bin) does not set compare photo
        SwipeSession.SwipeAction a1 = session.swipeCurrent(SwipeSession.Decision.DELETE);
        assertNotNull(a1);
        assertEquals(1, session.getBinCount());
        assertNull(session.getComparePhoto());

        // Swipe LEFT -> KEEP updates compare photo to p2
        SwipeSession.SwipeAction a2 = session.swipeCurrent(SwipeSession.Decision.KEEP);
        assertNotNull(a2);
        assertEquals(p2, session.getComparePhoto());
        assertEquals(p3, session.currentCard());

        // Undo KEEP restores compare photo back to null
        session.undo();
        assertNull(session.getComparePhoto());
        assertEquals(p2, session.currentCard());
    }

    @Test
    public void undoRestoresLastDeletedOrKeptCardToTop() {
        SwipeSession session = new SwipeSession();
        PhotoItem p1 = photo(10, "cam", "Camera", 1700000010L, 3000);
        PhotoItem p2 = photo(20, "cam", "Camera", 1700000020L, 4000);
        session.loadState(Arrays.asList(p1, p2), Collections.emptyList(), Collections.emptySet());

        session.swipeCurrent(SwipeSession.Decision.DELETE);
        session.swipeCurrent(SwipeSession.Decision.KEEP);
        assertEquals(0, session.getRemainingCount());
        assertEquals(p2, session.getComparePhoto());
        assertTrue(session.canUndo());

        session.undo();
        assertEquals(p2, session.currentCard());
        assertNull(session.getComparePhoto());

        session.undo();
        assertEquals(p1, session.currentCard());
        assertEquals(0, session.getBinCount());
        assertFalse(session.canUndo());
    }

    @Test
    public void activeBucketProgressTracksReviewedAndTotalAcrossSorts() {
        SwipeSession session = new SwipeSession();
        PhotoItem p1 = photo(1, "cam", "Camera", 100L, 1000);
        PhotoItem p2 = photo(2, "cam", "Camera", 200L, 2000);
        PhotoItem p3 = photo(3, "ss", "Screenshots", 300L, 3000);
        session.loadState(Arrays.asList(p3, p2, p1), Collections.emptyList(), Collections.emptySet());

        assertEquals(3, session.getActiveBucketTotalCount());
        assertEquals(0, session.getActiveBucketReviewedCount());

        session.swipeCurrent(SwipeSession.Decision.KEEP);
        assertEquals(3, session.getActiveBucketTotalCount());
        assertEquals(1, session.getActiveBucketReviewedCount());

        session.setActiveBucket("cam");
        assertEquals(2, session.getActiveBucketTotalCount());
        assertEquals(0, session.getActiveBucketReviewedCount());

        session.swipeCurrent(SwipeSession.Decision.DELETE);
        assertEquals(1, session.getActiveBucketReviewedCount());

        session.setSortMode(SwipeSession.SortMode.OLDEST);
        assertEquals(2, session.getActiveBucketTotalCount());
        assertEquals(1, session.getActiveBucketReviewedCount());
    }

    @Test
    public void albumFilterAndResetKeptPreservesBin() {
        SwipeSession session = new SwipeSession();
        PhotoItem c1 = photo(1, "cam", "Camera", 1700000001L, 500);
        PhotoItem s1 = photo(2, "ss", "Screenshots", 1700000002L, 700);
        PhotoItem c2 = photo(3, "cam", "Camera", 1700000003L, 900);
        session.loadState(
                Arrays.asList(c1, s1, c2),
                Collections.singletonList(1L),
                new HashSet<>(Arrays.asList(2L, 3L)));

        assertEquals(0, session.getRemainingCount());
        assertEquals(1, session.getBinCount());

        session.setActiveBucket("ss");
        session.resetKeptForActiveBucket();
        assertEquals(1, session.getRemainingCount());
        assertEquals(s1, session.currentCard());
        assertEquals(1, session.getBinCount());
        assertTrue(session.getKeptIds().contains(3L));

        List<AlbumBucket> buckets = session.buildAlbumBuckets();
        assertEquals(AlbumBucket.ALL_ID, buckets.get(0).id);
        assertEquals(1, buckets.get(0).unreviewedCount);
        assertEquals(700L, buckets.get(0).unreviewedBytes);
    }

    @Test
    public void binOrderingAndRestoreWorksCorrectly() {
        SwipeSession session = new SwipeSession();
        PhotoItem p1 = photo(1, "cam", "Camera", 1700000001L, 100);
        PhotoItem p2 = photo(2, "cam", "Camera", 1700000002L, 200);
        PhotoItem p3 = photo(3, "cam", "Camera", 1700000003L, 300);
        session.loadState(Arrays.asList(p1, p2, p3), Collections.emptyList(), Collections.emptySet());

        session.swipeCurrent(SwipeSession.Decision.DELETE);
        session.swipeCurrent(SwipeSession.Decision.DELETE);

        assertEquals(Arrays.asList(p2, p1), session.getBinPhotosNewestFirst());
        assertTrue(session.restoreFromBin(1));
        assertEquals(p1, session.currentCard());

        assertEquals(1, session.restoreAllFromBin());
        assertEquals(0, session.getBinCount());
        assertEquals(3, session.getRemainingCount());
    }

    @Test
    public void sortModesOrderOldestLargestAndBlurryFirst() {
        SwipeSession session = new SwipeSession();
        PhotoItem pNewSmall = photo(30, "cam", "Camera", 1700000030L, 100);
        PhotoItem pMidHuge = photo(20, "cam", "Camera", 1700000020L, 9000);
        PhotoItem pOldMid = photo(10, "cam", "Camera", 1700000010L, 500);
        session.loadState(Arrays.asList(pNewSmall, pMidHuge, pOldMid), Collections.emptyList(), Collections.emptySet());

        session.setSortMode(SwipeSession.SortMode.OLDEST);
        assertEquals(Arrays.asList(pOldMid, pMidHuge, pNewSmall), session.peekUpcoming(3));

        session.setSortMode(SwipeSession.SortMode.LARGEST);
        assertEquals(Arrays.asList(pMidHuge, pOldMid, pNewSmall), session.peekUpcoming(3));

        Map<Long, Float> scores = new HashMap<>();
        scores.put(30L, 420f);
        scores.put(10L, 35f);
        session.setBlurScores(scores);
        session.setSortMode(SwipeSession.SortMode.BLURRY_FIRST);

        assertEquals(Arrays.asList(pOldMid, pNewSmall, pMidHuge), session.peekUpcoming(3));
        assertEquals(Collections.singletonList(pMidHuge), session.getUnscannedPhotosInActiveBucket());
    }

    @Test
    public void duplicatesModeOrdersClustersAndResolvesCompareTargets() {
        SwipeSession session = new SwipeSession();
        PhotoItem pSmall = photo(1, "cam", "Camera", 1700000010L, 1200);
        PhotoItem pLarge = photo(2, "cam", "Camera", 1700000012L, 4800);
        PhotoItem pUnique = photo(3, "cam", "Camera", 1700000030L, 2500);
        PhotoItem pMatchesKept = photo(4, "cam", "Camera", 1700000050L, 2200);
        PhotoItem keptRef = photo(5, "cam", "Camera", 1700000048L, 3000);

        session.loadState(
                Arrays.asList(pSmall, pLarge, pUnique, pMatchesKept, keptRef),
                Collections.emptyList(),
                Collections.singleton(keptRef.id));

        Map<Long, Long> hashes = new HashMap<>();
        hashes.put(pSmall.id, 0x1111111111111111L);
        hashes.put(pLarge.id, 0x1111111111111110L);
        hashes.put(pUnique.id, 0xEEEEEEEEEEEEEEEEL);
        hashes.put(pMatchesKept.id, 0x00FF00FF00FF00FFL);
        hashes.put(keptRef.id, 0x00FF00FF00FF00FEL);

        session.setDHashes(hashes);
        session.setSortMode(SwipeSession.SortMode.DUPLICATES);

        assertTrue(session.needsDuplicateScan());
        assertFalse(session.needsBlurScan());
        assertTrue(session.getUnscannedDHashPhotosInActiveBucket().isEmpty());
        assertEquals(Arrays.asList(pLarge, pSmall, pMatchesKept), session.peekUpcoming(5));
        assertEquals("Match 1/2", session.getDuplicateBadge(pLarge.id));
        assertEquals("Match 2/2", session.getDuplicateBadge(pSmall.id));
        assertEquals("Similar to kept", session.getDuplicateBadge(pMatchesKept.id));

        session.swipeCurrent(SwipeSession.Decision.KEEP);
        assertEquals(pSmall, session.currentCard());
        assertEquals(pLarge, session.getComparePhoto());

        session.swipeCurrent(SwipeSession.Decision.DELETE);
        assertEquals(pMatchesKept, session.currentCard());
        assertEquals(keptRef, session.getComparePhoto());
    }

    @Test
    public void permanentlyDeletedPhotosRemovedEverywhere() {
        SwipeSession session = new SwipeSession();
        PhotoItem p1 = photo(11, "cam", "Camera", 1700000011L, 500);
        PhotoItem p2 = photo(22, "cam", "Camera", 1700000022L, 800);
        session.loadState(Arrays.asList(p1, p2), Collections.emptyList(), Collections.emptySet());

        session.swipeCurrent(SwipeSession.Decision.DELETE);
        session.removePermanentlyDeleted(Collections.singletonList(11L));
        assertEquals(0, session.getBinCount());
        assertFalse(session.canUndo());
        assertEquals(1, session.getRemainingCount());
        assertEquals(p2, session.currentCard());
    }

    @Test
    public void videosAndDocumentsWorkspacesSupportDedicatedSortsAndNormalization() {
        SwipeSession session = new SwipeSession();
        session.setWorkspaceMode(com.swipeclean.gallery.model.WorkspaceMode.VIDEOS);

        PhotoItem vShort = new PhotoItem(
                1, "content://v/1", "pocket.mp4", "cam", "Camera",
                1700000050L, 3_000_000L, 0, 1080, 1920,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 3200L, "video/mp4", 0, "");
        PhotoItem vLong = new PhotoItem(
                2, "content://v/2", "concert.mp4", "cam", "Camera",
                1700000040L, 280_000_000L, 0, 3840, 2160,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 195000L, "video/mp4", 0, "");
        PhotoItem vMid = new PhotoItem(
                3, "content://v/3", "clip.mp4", "cam", "Camera",
                1700000060L, 24_000_000L, 0, 1080, 1920,
                com.swipeclean.gallery.model.WorkspaceMode.VIDEOS, 18000L, "video/mp4", 0, "");

        session.loadState(Arrays.asList(vShort, vLong, vMid), Collections.emptyList(), Collections.emptySet());
        assertEquals("All Videos", session.buildAlbumBuckets().get(0).name);

        session.setSortMode(SwipeSession.SortMode.LONGEST);
        assertEquals(Arrays.asList(vLong, vMid, vShort), session.peekUpcoming(3));

        session.setSortMode(SwipeSession.SortMode.SHORT_CLIPS);
        assertEquals(vShort, session.currentCard());

        // Switching to Documents normalizes BLURRY_FIRST / SHORT_CLIPS cleanly to LARGEST
        session.setWorkspaceMode(com.swipeclean.gallery.model.WorkspaceMode.DOCUMENTS);
        PhotoItem apkOld = new PhotoItem(
                10, "content://d/10", "installer.apk", "dl", "Downloads",
                1700000001L, 45_000_000L, 0, 0, 0,
                com.swipeclean.gallery.model.WorkspaceMode.DOCUMENTS, 0L, "application/vnd.android.package-archive", 0, "");
        PhotoItem pdfHuge = new PhotoItem(
                11, "content://d/11", "book.pdf", "dl", "Downloads",
                1700000099L, 90_000_000L, 0, 0, 0,
                com.swipeclean.gallery.model.WorkspaceMode.DOCUMENTS, 0L, "application/pdf", 0, "");
        session.loadState(Arrays.asList(apkOld, pdfHuge), Collections.emptyList(), Collections.emptySet());
        assertEquals(SwipeSession.SortMode.LARGEST, session.getSortMode());
        assertEquals(pdfHuge, session.currentCard());

        session.setSortMode(SwipeSession.SortMode.OLD_APKS);
        assertEquals(apkOld, session.currentCard());

        // DocTypeFilter isolates PDFs cleanly and updates bucket counts
        session.setDocTypeFilter(SwipeSession.DocTypeFilter.PDF);
        assertEquals(Collections.singletonList(pdfHuge), session.peekUpcoming(5));
        assertEquals("All PDFs", session.buildAlbumBuckets().get(0).name);
        assertEquals(1, session.buildAlbumBuckets().get(0).unreviewedCount);

        // Switching workspace clears previous items & counts immediately
        session.setWorkspaceMode(com.swipeclean.gallery.model.WorkspaceMode.IMAGES);
        assertEquals(0, session.getRemainingCount());
        assertEquals(0, session.getBinCount());
    }
}
