package com.swipeclean.gallery;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.swipeclean.gallery.data.BlurDetector;
import com.swipeclean.gallery.data.DuplicateDetector;
import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.data.SwipeStateStore;
import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.SwipeSession;
import com.swipeclean.gallery.ui.AlbumPickerDialog;
import com.swipeclean.gallery.ui.SwipeDeckView;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Focused single-screen gallery photo swiper ("SnapSort").
 * Swipe RIGHT -> Delete (move to Bin). Swipe LEFT -> Keep.
 * Includes blurred ambient card fill, reactive edge glows, synchronized dock feedback,
 * print-stack tilt, direct pinch/double-tap zoom, hold-to-flip compare, and gentle intro.
 */
public final class MainActivity extends Activity implements SwipeDeckView.Listener {
    private static final int REQ_MEDIA_PERMISSION = 1001;
    private static final int REQ_OPEN_BIN = 1002;
    private static final int PREFETCH_LOOKAHEAD = 5;

    private final SwipeSession session = new SwipeSession();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private SwipeStateStore store;
    private BlurDetector.ScanHandle activeBlurScan;
    private DuplicateDetector.ScanHandle activeDuplicateScan;
    private int duplicateBuildGeneration = 0;
    private boolean hasRequestedPermissionOnce = false;
    private boolean isLoadingGallery = false;
    private boolean introActive = false;
    private boolean introDismissed = false;

    private LinearLayout mainContent;
    private SwipeDeckView deckView;
    private View edgeGlowLeft;
    private View edgeGlowRight;
    private View permissionView;
    private View emptyView;
    private View hintStrip;
    private View btnCompareHold;
    private View bottomActions;
    private View brandIntroOverlay;
    private ProgressBar loadingSpinner;
    private TextView txtAlbumTitle;
    private TextView txtRemainingCount;
    private TextView txtBinBadge;
    private TextView txtLimitedAccess;
    private TextView txtBlurScanStatus;
    private TextView txtEmptySubtitle;
    private TextView btnEmptyOpenBin;
    private TextView btnGrantPermission;
    private ImageButton btnKeep;
    private ImageButton btnUndo;
    private ImageButton btnDelete;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        store = new SwipeStateStore(this);
        session.setActiveBucket(store.getActiveBucketId());
        session.setSortMode(store.getSortMode());
        session.setBlurScores(store.loadBlurScores());
        session.setDHashes(store.loadDHashes());

        bindViews();
        applyEdgeToEdgeInsets();
        setupListeners();
        updateHintAndCompareVisibility();

        if (savedInstanceState == null) {
            playColdStartIntro();
        }

        if (hasAnyPhotoAccess()) {
            loadGalleryAsync();
        } else {
            showPermissionState();
            if (!introActive) {
                requestPhotoPermissions();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (introActive) {
            return;
        }
        if (permissionView.getVisibility() == View.VISIBLE && hasAnyPhotoAccess()) {
            loadGalleryAsync();
        } else if (hasAnyPhotoAccess()) {
            updateLimitedAccessBanner();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelBackgroundScans();
        mainHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdownNow();
    }

    private void bindViews() {
        mainContent = findViewById(R.id.main_content);
        deckView = findViewById(R.id.swipe_deck);
        edgeGlowLeft = findViewById(R.id.edge_glow_left);
        edgeGlowRight = findViewById(R.id.edge_glow_right);
        permissionView = findViewById(R.id.view_permission);
        emptyView = findViewById(R.id.view_empty);
        hintStrip = findViewById(R.id.hint_strip);
        btnCompareHold = findViewById(R.id.btn_compare_hold);
        bottomActions = findViewById(R.id.bottom_actions);
        brandIntroOverlay = findViewById(R.id.brand_intro_overlay);
        loadingSpinner = findViewById(R.id.loading_spinner);
        txtAlbumTitle = findViewById(R.id.txt_album_title);
        txtRemainingCount = findViewById(R.id.txt_remaining_count);
        txtBinBadge = findViewById(R.id.txt_bin_badge);
        txtLimitedAccess = findViewById(R.id.txt_limited_access);
        txtBlurScanStatus = findViewById(R.id.txt_blur_scan_status);
        txtEmptySubtitle = findViewById(R.id.txt_empty_subtitle);
        btnEmptyOpenBin = findViewById(R.id.btn_empty_open_bin);
        btnGrantPermission = findViewById(R.id.btn_grant_permission);
        btnKeep = findViewById(R.id.btn_action_keep);
        btnUndo = findViewById(R.id.btn_action_undo);
        btnDelete = findViewById(R.id.btn_action_delete);

        deckView.setListener(this);
        deckView.setClutterTagLookup(photoId -> {
            if (session.getSortMode() == SwipeSession.SortMode.DUPLICATES) {
                String dupBadge = session.getDuplicateBadge(photoId);
                if (dupBadge != null) {
                    return dupBadge;
                }
            }
            if (BlurDetector.isBlurrySuspect(session.getBlurScore(photoId))) {
                return getString(R.string.badge_blurry);
            }
            return null;
        });
    }

    private void applyEdgeToEdgeInsets() {
        final int baseLeft = mainContent.getPaddingLeft();
        final int baseTop = mainContent.getPaddingTop();
        final int baseRight = mainContent.getPaddingRight();
        final int baseBottom = mainContent.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(mainContent, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom);
            return insets;
        });
    }

    private void playColdStartIntro() {
        introActive = true;
        introDismissed = false;
        brandIntroOverlay.setVisibility(View.VISIBLE);
        brandIntroOverlay.setAlpha(1f);
        brandIntroOverlay.setScaleX(1f);
        brandIntroOverlay.setScaleY(1f);

        View glowEmerald = findViewById(R.id.intro_glow_emerald);
        View glowCoral = findViewById(R.id.intro_glow_coral);
        View logo = findViewById(R.id.intro_logo);
        View title = findViewById(R.id.intro_title);
        View accent = findViewById(R.id.intro_accent);
        View dev = findViewById(R.id.intro_dev);

        glowEmerald.setAlpha(0f);
        glowEmerald.setScaleX(0.65f);
        glowEmerald.setScaleY(0.65f);
        glowCoral.setAlpha(0f);
        glowCoral.setScaleX(0.65f);
        glowCoral.setScaleY(0.65f);

        logo.setAlpha(0f);
        logo.setScaleX(0.68f);
        logo.setScaleY(0.68f);
        logo.setTranslationY(24f);

        title.setAlpha(0f);
        title.setTranslationY(28f);

        accent.setAlpha(0f);
        accent.setScaleX(0.15f);

        dev.setAlpha(0f);
        dev.setTranslationY(20f);

        DecelerateInterpolator smoothEase = new DecelerateInterpolator(1.7f);
        OvershootInterpolator gentleBounce = new OvershootInterpolator(1.05f);

        glowEmerald.animate().alpha(0.9f).scaleX(1.08f).scaleY(1.08f)
                .setDuration(1150L).setInterpolator(smoothEase).start();
        glowCoral.animate().alpha(0.85f).scaleX(1.06f).scaleY(1.06f)
                .setStartDelay(120L).setDuration(1150L).setInterpolator(smoothEase).start();

        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(520L).setInterpolator(gentleBounce).start();

        title.animate().alpha(1f).translationY(0f)
                .setStartDelay(200L).setDuration(500L).setInterpolator(smoothEase).start();

        accent.animate().alpha(1f).scaleX(1f)
                .setStartDelay(360L).setDuration(460L).setInterpolator(smoothEase).start();

        dev.animate().alpha(1f).translationY(0f)
                .setStartDelay(480L).setDuration(520L).setInterpolator(smoothEase).start();

        brandIntroOverlay.setOnClickListener(v -> dismissIntroOverlay());
        mainHandler.postDelayed(this::dismissIntroOverlay, 1680L);
    }

    private void dismissIntroOverlay() {
        if (introDismissed || brandIntroOverlay.getVisibility() != View.VISIBLE) {
            return;
        }
        introDismissed = true;
        brandIntroOverlay.animate()
                .alpha(0f)
                .scaleX(1.03f)
                .scaleY(1.03f)
                .setDuration(380L)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .withEndAction(() -> {
                    brandIntroOverlay.setVisibility(View.GONE);
                    introActive = false;
                    if (!isFinishing() && !isDestroyed()) {
                        if (!hasAnyPhotoAccess()) {
                            requestPhotoPermissions();
                        } else {
                            updateLimitedAccessBanner();
                        }
                    }
                })
                .start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupListeners() {
        btnGrantPermission.setOnClickListener(v -> {
            if (hasRequestedPermissionOnce && !shouldShowPhotoRationale()) {
                openAppSettings();
            } else {
                requestPhotoPermissions();
            }
        });

        txtLimitedAccess.setOnClickListener(v -> requestPhotoPermissions());

        findViewById(R.id.btn_album_picker).setOnClickListener(v -> {
            if (!hasAnyPhotoAccess()) return;
            List<AlbumBucket> buckets = session.buildAlbumBuckets();
            AlbumPickerDialog.show(
                    this,
                    buckets,
                    session.getActiveBucketId(),
                    session.getSortMode(),
                    new AlbumPickerDialog.Listener() {
                        @Override
                        public void onAlbumSelected(AlbumBucket bucket) {
                            session.setActiveBucket(bucket.id);
                            store.setActiveBucketId(bucket.id);
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                        }

                        @Override
                        public void onSortModeSelected(SwipeSession.SortMode sortMode) {
                            session.setSortMode(sortMode);
                            store.setSortMode(sortMode);
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                        }

                        @Override
                        public void onResetKeptRequested() {
                            session.resetKeptForActiveBucket();
                            store.saveSessionState(session.getOrderedBinIds(), session.getKeptIds());
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                        }
                    });
        });

        btnCompareHold.setOnTouchListener((v, event) -> {
            PhotoItem compareTarget = session.getComparePhoto();
            if (compareTarget == null) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    deckView.showCompareOverlay(compareTarget);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    deckView.hideCompareOverlay();
                    return true;
                default:
                    return false;
            }
        });

        View.OnClickListener openBinAction = v -> {
            Intent intent = new Intent(this, BinActivity.class);
            startActivityForResult(intent, REQ_OPEN_BIN);
        };
        findViewById(R.id.btn_open_bin).setOnClickListener(openBinAction);
        btnEmptyOpenBin.setOnClickListener(openBinAction);

        findViewById(R.id.btn_empty_review_again).setOnClickListener(v -> {
            session.resetKeptForActiveBucket();
            store.saveSessionState(session.getOrderedBinIds(), session.getKeptIds());
            refreshDeckAndUi();
            maybeStartBlurScanIfNeeded();
        });

        btnKeep.setOnClickListener(v -> deckView.swipeTop(SwipeSession.Decision.KEEP));
        btnDelete.setOnClickListener(v -> deckView.swipeTop(SwipeSession.Decision.DELETE));
        btnUndo.setOnClickListener(v -> performUndo());
    }

    private void performUndo() {
        SwipeSession.SwipeAction undone = session.undo();
        if (undone == null) {
            return;
        }
        store.saveSessionState(session.getOrderedBinIds(), session.getKeptIds());
        emptyView.setVisibility(View.GONE);
        deckView.setVisibility(View.VISIBLE);
        bottomActions.setVisibility(View.VISIBLE);

        deckView.animateUndoIn(undone.photo, undone.decision);
        updateHeaderAndButtons();
    }

    @Override
    public void onDragProgress(float signedRatio) {
        if (session.getRemainingCount() <= 0) {
            resetDragFeedback();
            return;
        }
        float abs = Math.min(1f, Math.abs(signedRatio));
        if (abs <= 0.01f) {
            resetDragFeedback();
            return;
        }
        edgeGlowLeft.animate().cancel();
        edgeGlowRight.animate().cancel();
        btnKeep.animate().cancel();
        btnDelete.animate().cancel();

        if (signedRatio < 0f) {
            // Dragging LEFT -> KEEP
            edgeGlowLeft.setAlpha(abs * 0.9f);
            edgeGlowRight.setAlpha(0f);
            float scale = 1f + 0.15f * abs;
            btnKeep.setScaleX(scale);
            btnKeep.setScaleY(scale);
            btnKeep.setAlpha(1f);
            btnDelete.setScaleX(1f - 0.08f * abs);
            btnDelete.setScaleY(1f - 0.08f * abs);
            btnDelete.setAlpha(1f - 0.45f * abs);
        } else {
            // Dragging RIGHT -> DELETE
            edgeGlowRight.setAlpha(abs * 0.9f);
            edgeGlowLeft.setAlpha(0f);
            float scale = 1f + 0.15f * abs;
            btnDelete.setScaleX(scale);
            btnDelete.setScaleY(scale);
            btnDelete.setAlpha(1f);
            btnKeep.setScaleX(1f - 0.08f * abs);
            btnKeep.setScaleY(1f - 0.08f * abs);
            btnKeep.setAlpha(1f - 0.45f * abs);
        }
    }

    private void resetDragFeedback() {
        boolean hasCard = session.getRemainingCount() > 0;
        float targetAlpha = hasCard ? 1f : 0.28f;
        edgeGlowLeft.animate().alpha(0f).setDuration(140L).start();
        edgeGlowRight.animate().alpha(0f).setDuration(140L).start();
        btnKeep.animate().scaleX(1f).scaleY(1f).alpha(targetAlpha).setDuration(140L).start();
        btnDelete.animate().scaleX(1f).scaleY(1f).alpha(targetAlpha).setDuration(140L).start();
    }

    @Override
    public void onCardSwiped(PhotoItem photo, SwipeSession.Decision decision) {
        session.swipeCurrent(decision);
        store.saveSessionState(session.getOrderedBinIds(), session.getKeptIds());
        store.incrementTotalSwipes();

        List<PhotoItem> upcoming = session.peekUpcoming(PREFETCH_LOOKAHEAD);
        deckView.appendBackCardIfNeeded(upcoming);
        PhotoBitmapLoader.getInstance().prefetch(this, upcoming, deckView.getDecodeMaxEdgePx());

        updateHeaderAndButtons();
        resetDragFeedback();
    }

    @Override
    public void onCardTapped(PhotoItem photo) {
        if (photo == null) return;
        String date = FormatUtils.formatPhotoDate(photo.dateAddedSeconds, System.currentTimeMillis());
        String meta = (date.isEmpty() ? "" : date + " · ")
                + FormatUtils.formatBytes(photo.sizeBytes)
                + " · " + photo.bucketName;
        Intent intent = new Intent(this, PhotoPreviewActivity.class);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_ID, photo.id);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_ORIENTATION, photo.orientationDegrees);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_META, meta);
        startActivity(intent);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OPEN_BIN && hasAnyPhotoAccess()) {
            loadGalleryAsync();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MEDIA_PERMISSION) {
            return;
        }
        hasRequestedPermissionOnce = true;
        if (hasAnyPhotoAccess()) {
            loadGalleryAsync();
        } else {
            showPermissionState();
            if (!shouldShowPhotoRationale()) {
                btnGrantPermission.setText(R.string.perm_settings);
            }
        }
    }

    private void loadGalleryAsync() {
        if (isLoadingGallery) {
            return;
        }
        isLoadingGallery = true;
        permissionView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);
        loadingSpinner.setVisibility(View.VISIBLE);
        updateLimitedAccessBanner();

        ioExecutor.execute(() -> {
            List<PhotoItem> photos = MediaRepository.loadAllPhotos(this);
            List<Long> savedBin = store.getBinIds();
            java.util.Set<Long> savedKept = store.getKeptIds();

            mainHandler.post(() -> {
                isLoadingGallery = false;
                loadingSpinner.setVisibility(View.GONE);
                session.loadState(photos, savedBin, savedKept);
                store.saveSessionState(session.getOrderedBinIds(), session.getKeptIds());
                refreshDeckAndUi();
                maybeStartBlurScanIfNeeded();
            });
        });
    }

    private void maybeStartBlurScanIfNeeded() {
        cancelBackgroundScans();
        if (session.needsDuplicateScan()) {
            startDuplicateScanOrRebuild();
            return;
        }
        if (!isLoadingGallery) {
            loadingSpinner.setVisibility(View.GONE);
        }
        if (!session.needsBlurScan()) {
            txtBlurScanStatus.setVisibility(View.GONE);
            return;
        }

        List<PhotoItem> unscanned = session.getUnscannedPhotosInActiveBucket();
        if (unscanned.isEmpty()) {
            txtBlurScanStatus.setVisibility(View.GONE);
            deckView.refreshTopBadges();
            return;
        }

        int total = unscanned.size();
        txtBlurScanStatus.setText(getString(R.string.blur_scanning_status, 0, total));
        txtBlurScanStatus.setVisibility(View.VISIBLE);

        activeBlurScan = BlurDetector.scanBatch(this, unscanned, new BlurDetector.ScanListener() {
            @Override
            public void onProgress(int completed, int totalCount) {
                mainHandler.post(() -> {
                    if (!isDestroyed() && session.needsBlurScan()) {
                        txtBlurScanStatus.setText(getString(R.string.blur_scanning_status, completed, totalCount));
                    }
                });
            }

            @Override
            public void onFinished(Map<Long, BlurDetector.ImageMetrics> newMetrics, boolean cancelled) {
                if (cancelled) {
                    return;
                }
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    activeBlurScan = null;
                    store.saveImageMetrics(newMetrics);
                    session.mergeImageMetrics(newMetrics);
                    txtBlurScanStatus.setVisibility(View.GONE);
                    if (session.needsBlurScan()) {
                        session.rebuildDeck();
                        refreshDeckAndUi();
                    }
                });
            }
        });
    }

    private void startDuplicateScanOrRebuild() {
        final int generation = duplicateBuildGeneration;
        List<PhotoItem> unscanned = session.getUnscannedDHashPhotosInActiveBucket();
        if (unscanned.isEmpty()) {
            if (!isLoadingGallery) {
                loadingSpinner.setVisibility(View.GONE);
            }
            txtBlurScanStatus.setVisibility(View.GONE);
            deckView.refreshTopBadges();
            updateHeaderAndButtons();
            return;
        }

        int total = unscanned.size();
        txtBlurScanStatus.setText(getString(R.string.dup_scanning_status, 0, total));
        txtBlurScanStatus.setVisibility(View.VISIBLE);
        if (session.getRemainingCount() == 0) {
            emptyView.setVisibility(View.GONE);
            loadingSpinner.setVisibility(View.VISIBLE);
        }

        activeDuplicateScan = DuplicateDetector.scanBatch(this, unscanned, new DuplicateDetector.ScanListener() {
            @Override
            public void onProgress(int completed, int totalCount) {
                mainHandler.post(() -> {
                    if (!isDestroyed() && generation == duplicateBuildGeneration && session.needsDuplicateScan()) {
                        txtBlurScanStatus.setText(getString(R.string.dup_scanning_status, completed, totalCount));
                    }
                });
            }

            @Override
            public void onFinished(Map<Long, Long> newHashes, boolean cancelled) {
                if (cancelled) {
                    return;
                }
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || generation != duplicateBuildGeneration) {
                        return;
                    }
                    activeDuplicateScan = null;
                    store.saveDHashes(newHashes);
                    session.mergeDHashes(newHashes);
                    if (!session.needsDuplicateScan()) {
                        loadingSpinner.setVisibility(View.GONE);
                        txtBlurScanStatus.setVisibility(View.GONE);
                        return;
                    }

                    final List<PhotoItem> unreviewedSnap = session.snapshotUnreviewedInActiveBucket();
                    final List<PhotoItem> keptSnap = session.snapshotKeptInActiveBucket();
                    final Map<Long, Long> hashSnap = session.snapshotDHashes();
                    ioExecutor.execute(() -> {
                        DuplicateDetector.DuplicateResult result =
                                DuplicateDetector.buildDuplicateDeck(unreviewedSnap, keptSnap, hashSnap);
                        mainHandler.post(() -> {
                            if (isFinishing() || isDestroyed()
                                    || generation != duplicateBuildGeneration
                                    || !session.needsDuplicateScan()) {
                                return;
                            }
                            loadingSpinner.setVisibility(View.GONE);
                            txtBlurScanStatus.setVisibility(View.GONE);
                            session.applyDuplicateResult(result);
                            refreshDeckAndUi();
                        });
                    });
                });
            }
        });
    }

    private void cancelBackgroundScans() {
        duplicateBuildGeneration++;
        if (activeBlurScan != null) {
            activeBlurScan.cancel();
            activeBlurScan = null;
        }
        if (activeDuplicateScan != null) {
            activeDuplicateScan.cancel();
            activeDuplicateScan = null;
        }
    }

    private void refreshDeckAndUi() {
        List<PhotoItem> upcoming = session.peekUpcoming(PREFETCH_LOOKAHEAD);
        deckView.setCards(upcoming);
        PhotoBitmapLoader.getInstance().prefetch(this, upcoming, deckView.getDecodeMaxEdgePx());
        updateHeaderAndButtons();
    }

    private void updateHeaderAndButtons() {
        String activeId = session.getActiveBucketId();
        String albumTitle = resolveActiveTitle(activeId);
        String sortSuffix = sortLabelSuffix(session.getSortMode());
        txtAlbumTitle.setText(sortSuffix.isEmpty() ? albumTitle : (albumTitle + " · " + sortSuffix));

        int remaining = session.getRemainingCount();
        txtRemainingCount.setText(remaining > 0 ? ("· " + remaining) : "");

        int binCount = session.getBinCount();
        txtBinBadge.setText(binCount > 0 ? (getString(R.string.bin_label) + " (" + binCount + ")") : getString(R.string.bin_label));

        boolean hasCard = remaining > 0;
        boolean scanningDuplicates = activeDuplicateScan != null && !hasCard;
        deckView.setVisibility(hasCard ? View.VISIBLE : View.GONE);
        emptyView.setVisibility((hasCard || scanningDuplicates) ? View.GONE : View.VISIBLE);
        bottomActions.setVisibility(View.VISIBLE);

        btnKeep.setEnabled(hasCard);
        btnKeep.setAlpha(hasCard ? 1f : 0.28f);
        btnDelete.setEnabled(hasCard);
        btnDelete.setAlpha(hasCard ? 1f : 0.28f);
        btnUndo.setEnabled(session.canUndo());
        btnUndo.setAlpha(session.canUndo() ? 1f : 0.30f);

        if (!hasCard && !scanningDuplicates) {
            if (binCount > 0) {
                String bytes = FormatUtils.formatBytes(session.getBinTotalBytes());
                txtEmptySubtitle.setText(getString(R.string.empty_subtitle_bin, binCount, bytes));
                btnEmptyOpenBin.setVisibility(View.VISIBLE);
                btnEmptyOpenBin.setText(getString(R.string.action_open_bin) + " (" + binCount + ")");
            } else {
                txtEmptySubtitle.setText(session.needsDuplicateScan()
                        ? R.string.empty_subtitle_duplicates
                        : R.string.empty_subtitle_clean);
                btnEmptyOpenBin.setVisibility(View.GONE);
            }
        }
        updateHintAndCompareVisibility();
    }

    private String resolveActiveTitle(String activeId) {
        for (AlbumBucket b : session.buildAlbumBuckets()) {
            if (b.id.equals(activeId)) {
                return b.name;
            }
        }
        return getString(R.string.all_photos);
    }

    private String sortLabelSuffix(SwipeSession.SortMode mode) {
        switch (mode) {
            case DUPLICATES:
                return getString(R.string.sort_duplicates);
            case BLURRY_FIRST:
                return getString(R.string.sort_blurry);
            case LARGEST:
                return getString(R.string.sort_largest);
            case OLDEST:
                return getString(R.string.sort_oldest);
            case NEWEST:
            default:
                return "";
        }
    }

    private void updateHintAndCompareVisibility() {
        boolean hasCard = session.getRemainingCount() > 0 && hasAnyPhotoAccess();
        boolean canCompare = hasCard && session.getComparePhoto() != null;
        boolean showHint = hasCard && !canCompare && store.getTotalSwipes() < 4;

        btnCompareHold.setVisibility(canCompare ? View.VISIBLE : View.GONE);
        hintStrip.setVisibility(showHint ? View.VISIBLE : View.INVISIBLE);
    }

    private void showPermissionState() {
        loadingSpinner.setVisibility(View.GONE);
        deckView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);
        bottomActions.setVisibility(View.GONE);
        hintStrip.setVisibility(View.INVISIBLE);
        btnCompareHold.setVisibility(View.GONE);
        txtLimitedAccess.setVisibility(View.GONE);
        txtBlurScanStatus.setVisibility(View.GONE);
        permissionView.setVisibility(View.VISIBLE);
    }

    private void updateLimitedAccessBanner() {
        boolean isPartial = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        txtLimitedAccess.setVisibility(isPartial ? View.VISIBLE : View.GONE);
    }

    private boolean hasAnyPhotoAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPhotoPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }, REQ_MEDIA_PERMISSION);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_IMAGES
            }, REQ_MEDIA_PERMISSION);
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQ_MEDIA_PERMISSION);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE
            }, REQ_MEDIA_PERMISSION);
        }
    }

    private boolean shouldShowPhotoRationale() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES);
        }
        return shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }
}
