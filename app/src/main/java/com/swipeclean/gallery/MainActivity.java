package com.swipeclean.gallery;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.swipeclean.gallery.data.BlurDetector;
import com.swipeclean.gallery.data.DocumentDetector;
import com.swipeclean.gallery.data.DuplicateDetector;
import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.data.SwipeStateStore;
import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.SwipeSession;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.ui.AlbumPickerDialog;
import com.swipeclean.gallery.ui.DocStyleHelper;
import com.swipeclean.gallery.ui.FeedbackDialog;
import com.swipeclean.gallery.ui.GlassEffectHelper;
import com.swipeclean.gallery.ui.ItemDetailsDialog;
import com.swipeclean.gallery.ui.SwipeDeckView;
import com.swipeclean.gallery.util.FormatUtils;
import com.swipeclean.gallery.util.OfflineCrashReporter;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Primary swipe deck Activity supporting three dedicated Homes:
 * - Photos Home (default on cold launch)
 * - Videos Home
 * - Documents Home
 * Wrapped in an iOS 26 / ColorOS 17 Liquid Glass theme responsive across phones & tablets.
 */
public final class MainActivity extends Activity implements SwipeDeckView.Listener {
    private static final int REQ_MEDIA_PERMISSION = 1001;
    private static final int REQ_OPEN_BIN = 1002;
    private static final int REQ_DOC_ALL_FILES = 1004;
    private static final int PREFETCH_LOOKAHEAD = 6;
    private static final String STATE_WORKSPACE_MODE = "state_workspace_mode";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SwipeSession session = new SwipeSession();

    private SwipeStateStore store;
    private BlurDetector.ScanHandle activeBlurScan;
    private DuplicateDetector.ScanHandle activeDuplicateScan;
    private DocumentDetector.ScanHandle activeDocScan;
    private int duplicateBuildGeneration = 0;

    private WorkspaceMode workspaceMode = WorkspaceMode.IMAGES;
    private boolean videoMuted = true;

    private View rootContainer;
    private ImageView ambientFrostedBackdrop;
    private View ambientGlowLeft;
    private View ambientAdaptiveGlow;
    private GradientDrawable adaptiveGlowDrawable;
    private ValueAnimator adaptiveColorAnimator;
    private int currentAdaptiveColor = 0;
    private LinearLayout mainContent;
    private View topBar;
    private View headerProgressTrack;
    private View headerProgressFill;
    private GradientDrawable headerProgressDrawable;
    private View stageContainer;
    private View edgeGlowLeft;
    private View edgeGlowRight;
    private View brandIntroOverlay;
    private SwipeDeckView deckView;
    private View permissionView;
    private View emptyView;
    private ProgressBar loadingSpinner;
    private LinearLayout hintStrip;
    private View btnCompareHold;
    private View btnVideoSound;
    private ImageView icVideoSound;
    private TextView txtVideoSound;
    private View bottomActions;
    private View bottomDockCapsule;
    private View btnAlbumPicker;
    private ImageButton btnPrivacyShield;
    private View btnOpenBin;
    private View btnEmptyReviewAgain;
    private TextView txtLimitedAccess;
    private TextView txtBlurScanStatus;

    private ImageView icWorkspaceHeader;
    private TextView txtAlbumTitle;
    private TextView txtRemainingCount;
    private TextView txtBinBadge;
    private TextView btnGrantPermission;
    private ImageView imgPermIcon;
    private TextView txtPermTitle;
    private TextView txtPermSubtitle;
    private View emptyCheckBadge;
    private ImageView imgEmptyCheck;
    private TextView txtEmptyRecapPill;
    private TextView txtEmptyFreedPill;
    private TextView txtEmptySubtitle;
    private TextView btnEmptyOpenBin;
    private ImageButton btnKeep;
    private ImageButton btnUndo;
    private ImageButton btnDelete;

    private boolean isLoadingWorkspace = false;
    private int loadGeneration = 0;
    private boolean hasRequestedPermissionOnce = false;
    private boolean introActive = false;
    private boolean introDismissed = false;
    private AlbumPickerDialog.Controller activeAlbumDialog;
    private ItemDetailsDialog.Handle activeDetailsDialog;
    private FeedbackDialog.Handle activeFeedbackDialog;
    private boolean sheetSelectionChanged = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_main);

        if (savedInstanceState != null) {
            String savedWs = savedInstanceState.getString(STATE_WORKSPACE_MODE);
            if (savedWs != null) {
                try {
                    workspaceMode = WorkspaceMode.valueOf(savedWs);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        OfflineCrashReporter.install(this);
        store = new SwipeStateStore(this);
        SafeSecurityHelper.cleanupTempCacheFiles(this);
        SafeSecurityHelper.applyPrivacyFlag(this, store.isPrivacyScreenEnabled());
        session.setWorkspaceMode(workspaceMode);
        loadCachesForWorkspace(workspaceMode);
        session.setActiveBucket(store.getActiveBucketId(workspaceMode));
        session.setSortMode(store.getSortMode(workspaceMode));
        session.setDocTypeFilter(store.getDocTypeFilter());

        bindViews();
        applyEdgeToEdgeInsets();
        applyResponsiveDimensions();
        setupListeners();
        updateWorkspaceChrome();
        updateHintAndCompareVisibility();

        if (savedInstanceState == null) {
            playColdStartIntro();
        } else {
            brandIntroOverlay.setVisibility(View.GONE);
            introActive = false;
        }

        if (hasWorkspaceAccess(workspaceMode)) {
            loadWorkspaceAsync();
            if (savedInstanceState != null) {
                mainHandler.post(this::maybeShowCrashRecoveryDialog);
            }
        } else if (savedInstanceState != null) {
            showPermissionState();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_WORKSPACE_MODE, workspaceMode.name());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyResponsiveDimensions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasWorkspaceAccess(workspaceMode)) {
            updateLimitedAccessBanner();
            if (!isLoadingWorkspace && session.getRemainingCount() == 0 && session.getBinCount() == 0) {
                loadWorkspaceAsync();
            } else if (!isAnyModalDialogShowing()) {
                deckView.resumeTopVideo();
            }
        } else if (!introActive) {
            showPermissionState();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        deckView.pauseTopVideo();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeAlbumDialog != null) {
            activeAlbumDialog.dismissImmediate();
            activeAlbumDialog = null;
        }
        if (activeDetailsDialog != null) {
            activeDetailsDialog.dismissImmediate();
            activeDetailsDialog = null;
        }
        if (activeFeedbackDialog != null) {
            activeFeedbackDialog.dismissImmediate();
            activeFeedbackDialog = null;
        }
        if (adaptiveColorAnimator != null) {
            adaptiveColorAnimator.cancel();
        }
        deckView.pauseTopVideo();
        cancelBackgroundScans();
        mainHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdownNow();
    }

    private void bindViews() {
        rootContainer = findViewById(R.id.root_container);
        ambientFrostedBackdrop = findViewById(R.id.ambient_frosted_backdrop);
        ambientGlowLeft = findViewById(R.id.ambient_glow_left);
        ambientAdaptiveGlow = findViewById(R.id.ambient_adaptive_glow);
        adaptiveGlowDrawable = new GradientDrawable();
        adaptiveGlowDrawable.setShape(GradientDrawable.OVAL);
        adaptiveGlowDrawable.setColors(new int[]{Color.TRANSPARENT, Color.TRANSPARENT});
        ambientAdaptiveGlow.setBackground(adaptiveGlowDrawable);
        mainContent = findViewById(R.id.main_content);
        topBar = findViewById(R.id.top_bar);
        headerProgressTrack = findViewById(R.id.header_progress_track);
        headerProgressFill = findViewById(R.id.header_progress_fill);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setShape(GradientDrawable.RECTANGLE);
        trackBg.setCornerRadius(3f * getResources().getDisplayMetrics().density);
        trackBg.setColor(Color.argb(255, 36, 35, 41));
        headerProgressTrack.setBackground(trackBg);
        headerProgressTrack.setClipToOutline(true);
        headerProgressDrawable = new GradientDrawable();
        headerProgressDrawable.setShape(GradientDrawable.RECTANGLE);
        headerProgressDrawable.setCornerRadius(3f * getResources().getDisplayMetrics().density);
        headerProgressDrawable.setColor(getColor(R.color.accent_violet));
        headerProgressFill.setBackground(headerProgressDrawable);
        headerProgressFill.setPivotX(0f);
        stageContainer = findViewById(R.id.stage_container);
        edgeGlowLeft = findViewById(R.id.edge_glow_left);
        edgeGlowRight = findViewById(R.id.edge_glow_right);
        brandIntroOverlay = findViewById(R.id.brand_intro_overlay);
        deckView = findViewById(R.id.swipe_deck);
        permissionView = findViewById(R.id.view_permission);
        emptyView = findViewById(R.id.view_empty);
        loadingSpinner = findViewById(R.id.loading_spinner);
        hintStrip = findViewById(R.id.hint_strip);
        btnCompareHold = findViewById(R.id.btn_compare_hold);
        btnVideoSound = findViewById(R.id.btn_video_sound);
        icVideoSound = findViewById(R.id.ic_video_sound);
        txtVideoSound = findViewById(R.id.txt_video_sound);
        bottomActions = findViewById(R.id.bottom_actions);
        bottomDockCapsule = findViewById(R.id.bottom_dock_capsule);
        txtLimitedAccess = findViewById(R.id.txt_limited_access);
        txtBlurScanStatus = findViewById(R.id.txt_blur_scan_status);

        icWorkspaceHeader = findViewById(R.id.ic_workspace_header);
        txtAlbumTitle = findViewById(R.id.txt_album_title);
        txtRemainingCount = findViewById(R.id.txt_remaining_count);
        txtBinBadge = findViewById(R.id.txt_bin_badge);
        btnGrantPermission = findViewById(R.id.btn_grant_permission);
        imgPermIcon = findViewById(R.id.img_perm_icon);
        txtPermTitle = findViewById(R.id.txt_perm_title);
        txtPermSubtitle = findViewById(R.id.txt_perm_subtitle);
        emptyCheckBadge = findViewById(R.id.empty_check_badge);
        imgEmptyCheck = findViewById(R.id.img_empty_check);
        txtEmptyRecapPill = findViewById(R.id.txt_empty_recap_pill);
        txtEmptyFreedPill = findViewById(R.id.txt_empty_freed_pill);
        txtEmptySubtitle = findViewById(R.id.txt_empty_subtitle);
        btnEmptyOpenBin = findViewById(R.id.btn_empty_open_bin);
        btnKeep = findViewById(R.id.btn_action_keep);
        btnUndo = findViewById(R.id.btn_action_undo);
        btnDelete = findViewById(R.id.btn_action_delete);

        btnAlbumPicker = findViewById(R.id.btn_album_picker);
        btnPrivacyShield = findViewById(R.id.btn_privacy_shield);
        btnOpenBin = findViewById(R.id.btn_open_bin);
        btnEmptyReviewAgain = findViewById(R.id.btn_empty_review_again);

        GlassEffectHelper.attachLiquidPress(btnAlbumPicker);
        GlassEffectHelper.attachMorphingPress(btnPrivacyShield, 12f, 9f);
        GlassEffectHelper.attachLiquidPress(btnOpenBin);
        GlassEffectHelper.attachLiquidPress(btnVideoSound);
        GlassEffectHelper.attachLiquidPress(btnCompareHold);
        GlassEffectHelper.attachLiquidPress(btnGrantPermission);
        GlassEffectHelper.attachLiquidPress(btnEmptyOpenBin);
        GlassEffectHelper.attachLiquidPress(btnEmptyReviewAgain);
        GlassEffectHelper.attachMorphingPress(btnKeep, 14f, 10f);
        GlassEffectHelper.attachMorphingPress(btnUndo, 14f, 10f);
        GlassEffectHelper.attachMorphingPress(btnDelete, 14f, 10f);

        GlassEffectHelper.applyDarkGloss(btnAlbumPicker, 14f, Color.WHITE, true);
        GlassEffectHelper.applyTintedDarkGloss(btnOpenBin, 14f, getColor(R.color.delete_coral), true);
        GlassEffectHelper.applyDarkGloss(txtLimitedAccess, 10f, Color.WHITE, true);
        GlassEffectHelper.applyTintedDarkGloss(txtEmptyRecapPill, 10f, getColor(R.color.keep_emerald), false);
        GlassEffectHelper.applyTintedDarkGloss(txtEmptyFreedPill, 10f, getColor(R.color.accent_violet), false);
        GlassEffectHelper.applyTintedDarkGloss(btnCompareHold, 12f, getColor(R.color.keep_emerald), true);
        GlassEffectHelper.applyDarkGloss(btnVideoSound, 12f, getColor(R.color.accent_cyan), true);
        GlassEffectHelper.applyGemCtaGloss(btnGrantPermission, 14f, getColor(R.color.accent_violet));
        GlassEffectHelper.applyGemCtaGloss(btnEmptyOpenBin, 12f, getColor(R.color.delete_coral));
        GlassEffectHelper.applyDarkGloss(btnEmptyReviewAgain, 12f, Color.WHITE, true);
        GlassEffectHelper.applyDarkGloss(bottomDockCapsule, 18f, 0, false);
        GlassEffectHelper.applyActionWellMatte(btnKeep, 14f, getColor(R.color.keep_emerald), true);
        GlassEffectHelper.applyActionWellMatte(btnUndo, 14f, Color.WHITE, false);
        GlassEffectHelper.applyActionWellMatte(btnDelete, 14f, getColor(R.color.delete_coral), true);
        syncPrivacyShieldButton();

        deckView.setListener(this);
        deckView.setVideoMuted(videoMuted);
        deckView.setClutterTagLookup(photoId -> {
            if (session.getSortMode() == SwipeSession.SortMode.DUPLICATES) {
                String dupBadge = session.getDuplicateBadge(photoId);
                if (dupBadge != null) {
                    return dupBadge;
                }
            }
            if (workspaceMode == WorkspaceMode.IMAGES
                    && BlurDetector.isBlurrySuspect(session.getBlurScore(photoId))) {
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

    private void applyResponsiveDimensions() {
        int maxHeaderW = getResources().getDimensionPixelSize(R.dimen.header_max_width);
        int maxDeckW = getResources().getDimensionPixelSize(R.dimen.deck_max_width);
        int stagePad = getResources().getDimensionPixelSize(R.dimen.stage_horizontal_padding);
        int hMargin = Math.round(20f * getResources().getDisplayMetrics().density);
        GlassEffectHelper.applyResponsiveMaxWidth(topBar, maxHeaderW, 0);
        GlassEffectHelper.applyResponsiveMaxWidth(headerProgressTrack, maxHeaderW, hMargin);
        GlassEffectHelper.applyResponsiveMaxWidth(deckView, maxDeckW, stagePad);
        GlassEffectHelper.applyResponsiveMaxWidth(permissionView, maxDeckW, stagePad);
        GlassEffectHelper.applyResponsiveMaxWidth(emptyView, maxDeckW, stagePad);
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
                        if (!hasWorkspaceAccess(workspaceMode)) {
                            showPermissionState();
                            requestWorkspaceAccess();
                        } else {
                            updateLimitedAccessBanner();
                            maybeShowCrashRecoveryDialog();
                        }
                    }
                })
                .start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupListeners() {
        GlassEffectHelper.attachLiquidPress(btnGrantPermission);
        btnGrantPermission.setOnClickListener(v -> {
            if (workspaceMode == WorkspaceMode.DOCUMENTS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                launchAllFilesPermissionSettings();
            } else if (hasRequestedPermissionOnce && !shouldShowWorkspaceRationale()) {
                openAppSettings();
            } else {
                requestWorkspaceAccess();
            }
        });

        txtLimitedAccess.setOnClickListener(v -> requestWorkspaceAccess());

        findViewById(R.id.btn_album_picker).setOnClickListener(v -> {
            if (activeAlbumDialog != null && activeAlbumDialog.isShowing()) {
                return;
            }
            deckView.pauseTopVideo();
            sheetSelectionChanged = false;
            List<AlbumBucket> buckets = session.buildAlbumBuckets();
            activeAlbumDialog = AlbumPickerDialog.show(
                    this,
                    mainContent,
                    workspaceMode,
                    session.getDocTypeFilter(),
                    buckets,
                    session.getActiveBucketId(),
                    session.getSortMode(),
                    store.isSortFoldersBySize(),
                    hasWorkspaceAccess(workspaceMode),
                    store.isPrivacyScreenEnabled(),
                    new AlbumPickerDialog.Listener() {
                        @Override
                        public void onWorkspaceSelected(WorkspaceMode workspace) {
                            sheetSelectionChanged = true;
                            switchWorkspace(workspace, true);
                            syncOpenAlbumSheet(hasWorkspaceAccess(workspaceMode));
                        }

                        @Override
                        public void onDocTypeSelected(SwipeSession.DocTypeFilter docTypeFilter) {
                            sheetSelectionChanged = true;
                            session.setDocTypeFilter(docTypeFilter);
                            store.setDocTypeFilter(docTypeFilter);
                            if (!isLoadingWorkspace) {
                                List<AlbumBucket> updatedBuckets = session.buildAlbumBuckets();
                                if (!containsBucket(updatedBuckets, session.getActiveBucketId())) {
                                    session.setActiveBucket(AlbumBucket.ALL_ID);
                                    store.setActiveBucketId(workspaceMode, AlbumBucket.ALL_ID);
                                }
                            }
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                            syncOpenAlbumSheet(isLoadingWorkspace);
                        }

                        @Override
                        public void onAlbumSelected(AlbumBucket bucket) {
                            sheetSelectionChanged = true;
                            session.setActiveBucket(bucket.id);
                            store.setActiveBucketId(workspaceMode, bucket.id);
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                        }

                        @Override
                        public void onSortModeSelected(SwipeSession.SortMode sortMode) {
                            sheetSelectionChanged = true;
                            session.setSortMode(sortMode);
                            store.setSortMode(workspaceMode, session.getSortMode());
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                        }

                        @Override
                        public void onResetKeptRequested() {
                            sheetSelectionChanged = true;
                            session.resetKeptForActiveBucket();
                            saveActiveSessionState();
                            refreshDeckAndUi();
                            maybeStartBlurScanIfNeeded();
                            Toast.makeText(MainActivity.this, R.string.reset_kept_done, Toast.LENGTH_SHORT).show();
                            syncOpenAlbumSheet(isLoadingWorkspace);
                        }

                        @Override
                        public void onRequestPermissionRequested() {
                            if (!hasWorkspaceAccess(workspaceMode)) {
                                requestWorkspaceAccess();
                            }
                        }

                        @Override
                        public void onFeedbackRequested() {
                            openFeedbackDialog(false);
                        }

                        @Override
                        public void onFolderSortToggled(boolean sortBySize) {
                            store.setSortFoldersBySize(sortBySize);
                        }

                        @Override
                        public void onSheetDismissed() {
                            activeAlbumDialog = null;
                            if (!hasWorkspaceAccess(workspaceMode)) {
                                showPermissionState();
                                requestWorkspaceAccess();
                                return;
                            }
                            if (!isAnyModalDialogShowing()) {
                                deckView.resumeTopVideo();
                            }
                            if (sheetSelectionChanged && !isLoadingWorkspace) {
                                playDeckRevealAnimation();
                            }
                        }
                    });
        });

        btnVideoSound.setOnClickListener(v -> {
            videoMuted = !videoMuted;
            deckView.setVideoMuted(videoMuted);
            syncVideoSoundButton();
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

        btnPrivacyShield.setOnClickListener(v -> {
            boolean next = !store.isPrivacyScreenEnabled();
            store.setPrivacyScreenEnabled(next);
            SafeSecurityHelper.applyPrivacyFlag(this, next);
            syncPrivacyShieldButton();
            Toast.makeText(
                    this,
                    next ? R.string.privacy_shield_enabled : R.string.privacy_shield_disabled,
                    Toast.LENGTH_SHORT).show();
        });

        View.OnClickListener openBinAction = v -> {
            deckView.pauseTopVideo();
            Intent intent = new Intent(this, BinActivity.class);
            intent.putExtra(BinActivity.EXTRA_WORKSPACE_MODE, workspaceMode.name());
            startActivityForResult(intent, REQ_OPEN_BIN);
        };
        findViewById(R.id.btn_open_bin).setOnClickListener(openBinAction);
        btnEmptyOpenBin.setOnClickListener(openBinAction);

        findViewById(R.id.btn_empty_review_again).setOnClickListener(v -> {
            session.resetKeptForActiveBucket();
            saveActiveSessionState();
            refreshDeckAndUi();
            maybeStartBlurScanIfNeeded();
        });

        btnKeep.setOnClickListener(v -> deckView.swipeTop(SwipeSession.Decision.KEEP));
        btnDelete.setOnClickListener(v -> deckView.swipeTop(SwipeSession.Decision.DELETE));
        btnUndo.setOnClickListener(v -> performUndo());
    }

    private void switchWorkspace(WorkspaceMode target, boolean deferPermissionPrompt) {
        if (target == null || target == workspaceMode) {
            return;
        }
        deckView.pauseTopVideo();
        cancelBackgroundScans();
        isLoadingWorkspace = false;
        loadGeneration++;

        workspaceMode = target;
        session.setWorkspaceMode(workspaceMode);
        loadCachesForWorkspace(workspaceMode);
        session.setActiveBucket(store.getActiveBucketId(workspaceMode));
        session.setSortMode(store.getSortMode(workspaceMode));
        session.setDocTypeFilter(store.getDocTypeFilter());

        updateWorkspaceChrome();
        if (!deferPermissionPrompt) {
            playDeckRevealAnimation();
        }

        if (hasWorkspaceAccess(workspaceMode)) {
            loadWorkspaceAsync();
        } else {
            showPermissionState();
            if (!deferPermissionPrompt) {
                requestWorkspaceAccess();
            }
        }
    }

    private void playDeckRevealAnimation() {
        stageContainer.setAlpha(0f);
        stageContainer.setScaleX(0.94f);
        stageContainer.setScaleY(0.94f);
        stageContainer.animate()
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .start();
        GlassEffectHelper.animateSpringScale(stageContainer, 1f, 0.78f, 420f);
    }

    private boolean containsBucket(List<AlbumBucket> buckets, String bucketId) {
        if (bucketId == null || AlbumBucket.ALL_ID.equals(bucketId)) {
            return true;
        }
        for (AlbumBucket bucket : buckets) {
            if (bucketId.equals(bucket.id)) {
                return true;
            }
        }
        return false;
    }

    private void loadCachesForWorkspace(WorkspaceMode mode) {
        if (mode == WorkspaceMode.IMAGES) {
            session.setBlurScores(store.loadBlurScores());
            session.setDHashes(store.loadDHashes(WorkspaceMode.IMAGES));
        } else if (mode == WorkspaceMode.VIDEOS) {
            session.setDHashes(store.loadDHashes(WorkspaceMode.VIDEOS));
        } else {
            session.setDocHashes(store.loadDocHashes());
        }
    }

    private void updateWorkspaceChrome() {
        final int activeAccent;
        final int headerIconRes;
        if (workspaceMode == WorkspaceMode.VIDEOS) {
            activeAccent = getColor(R.color.accent_cyan);
            headerIconRes = R.drawable.ic_video;
            imgPermIcon.setImageResource(R.drawable.ic_video);
            imgPermIcon.setColorFilter(activeAccent);
            txtPermTitle.setText(R.string.perm_videos_title);
            txtPermSubtitle.setText(R.string.perm_videos_subtitle);
            btnGrantPermission.setText(R.string.perm_videos_grant);
        } else if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            activeAccent = getColor(R.color.accent_amber);
            headerIconRes = R.drawable.ic_document;
            imgPermIcon.setImageResource(R.drawable.ic_document);
            imgPermIcon.setColorFilter(activeAccent);
            txtPermTitle.setText(R.string.perm_docs_title);
            txtPermSubtitle.setText(R.string.perm_docs_subtitle);
            btnGrantPermission.setText(R.string.perm_docs_grant);
        } else {
            activeAccent = getColor(R.color.accent_violet);
            headerIconRes = R.drawable.ic_folder;
            imgPermIcon.setImageResource(R.drawable.ic_photo_empty);
            imgPermIcon.setColorFilter(activeAccent);
            txtPermTitle.setText(R.string.perm_title);
            txtPermSubtitle.setText(R.string.perm_subtitle);
            btnGrantPermission.setText(R.string.perm_grant);
        }

        View permBadge = findViewById(R.id.perm_icon_badge);
        if (permBadge != null) {
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(26f * getResources().getDisplayMetrics().density);
            badgeBg.setColor(Color.argb(38, Color.red(activeAccent), Color.green(activeAccent), Color.blue(activeAccent)));
            permBadge.setBackground(badgeBg);
        }

        if (icWorkspaceHeader.isLaidOut()) {
            icWorkspaceHeader.animate().cancel();
            icWorkspaceHeader.animate()
                    .rotationY(90f)
                    .setDuration(95L)
                    .withEndAction(() -> {
                        icWorkspaceHeader.setImageResource(headerIconRes);
                        icWorkspaceHeader.setColorFilter(activeAccent);
                        icWorkspaceHeader.setRotationY(-90f);
                        icWorkspaceHeader.animate()
                                .rotationY(0f)
                                .setDuration(145L)
                                .setInterpolator(new DecelerateInterpolator(1.4f))
                                .start();
                    })
                    .start();
        } else {
            icWorkspaceHeader.setImageResource(headerIconRes);
            icWorkspaceHeader.setColorFilter(activeAccent);
        }

        if (headerProgressDrawable != null) {
            headerProgressDrawable.setColor(activeAccent);
        }
        GlassEffectHelper.applyDarkGloss(btnAlbumPicker, 14f, activeAccent, true);
        GlassEffectHelper.applyGemCtaGloss(btnGrantPermission, 14f, activeAccent);
        syncPrivacyShieldButton();
        syncVideoSoundButton();
        updateHeaderAndButtons();
    }

    private void syncPrivacyShieldButton() {
        if (btnPrivacyShield == null) {
            return;
        }
        boolean secured = store != null && store.isPrivacyScreenEnabled();
        if (secured) {
            int violet = getColor(R.color.accent_violet);
            GlassEffectHelper.applyTintedDarkGloss(btnPrivacyShield, 12f, violet, true);
            btnPrivacyShield.setColorFilter(violet);
        } else {
            GlassEffectHelper.applyDarkGloss(btnPrivacyShield, 12f, Color.WHITE, true);
            btnPrivacyShield.setColorFilter(getColor(R.color.text_muted));
        }
    }

    private void syncVideoSoundButton() {
        if (videoMuted) {
            icVideoSound.setImageResource(R.drawable.ic_volume_off);
            txtVideoSound.setText(R.string.video_sound_muted);
        } else {
            icVideoSound.setImageResource(R.drawable.ic_volume_on);
            txtVideoSound.setText(R.string.video_sound_on);
        }
    }

    private void performUndo() {
        SwipeSession.SwipeAction undone = session.undo();
        if (undone == null) {
            return;
        }
        saveActiveSessionState();
        emptyView.setVisibility(View.GONE);
        deckView.setVisibility(View.VISIBLE);
        bottomActions.setVisibility(View.VISIBLE);

        deckView.animateUndoIn(undone.photo, undone.decision);
        updateHeaderAndButtons();
        updateAdaptiveBackdropForTopCard();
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
        saveActiveSessionState();
        store.incrementTotalSwipes();

        List<PhotoItem> upcoming = session.peekUpcoming(PREFETCH_LOOKAHEAD);
        deckView.appendBackCardIfNeeded(upcoming);
        PhotoBitmapLoader.getInstance().prefetch(this, upcoming, deckView.getDecodeMaxEdgePx());

        updateHeaderAndButtons();
        resetDragFeedback();
        updateAdaptiveBackdropForTopCard();
        if (decision == SwipeSession.Decision.DELETE) {
            GlassEffectHelper.triggerGlossGleam(btnOpenBin);
            animateDropIntoBin();
        }
    }

    private void animateDropIntoBin() {
        ObjectAnimator wobble = ObjectAnimator.ofFloat(
                btnOpenBin, View.ROTATION, 0f, -6.5f, 5.5f, -3.5f, 2f, 0f);
        wobble.setDuration(380L);
        wobble.start();
        txtBinBadge.setScaleX(1.18f);
        txtBinBadge.setScaleY(1.18f);
        GlassEffectHelper.animateSpringScale(txtBinBadge, 1f, 0.56f, 440f);
    }

    @Override
    public void onCardTapped(PhotoItem photo) {
        if (photo == null) return;
        deckView.pauseTopVideo();
        String date = FormatUtils.formatPhotoDate(photo.dateAddedSeconds, System.currentTimeMillis());
        String meta = (date.isEmpty() ? "" : date + " · ")
                + FormatUtils.formatBytes(photo.sizeBytes)
                + " · " + photo.bucketName;
        Intent intent = new Intent(this, PhotoPreviewActivity.class);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_ID, photo.id);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_ORIENTATION, photo.orientationDegrees);
        intent.putExtra(PhotoPreviewActivity.EXTRA_PHOTO_META, meta);
        intent.putExtra(PhotoPreviewActivity.EXTRA_MEDIA_TYPE, photo.mediaType.name());
        intent.putExtra(PhotoPreviewActivity.EXTRA_CONTENT_URI, photo.contentUri);
        intent.putExtra(PhotoPreviewActivity.EXTRA_MIME_TYPE, photo.mimeType);
        intent.putExtra(PhotoPreviewActivity.EXTRA_DISPLAY_NAME, photo.displayName);
        if (deckView.getWidth() > 0 && deckView.getHeight() > 0) {
            ActivityOptions opts = ActivityOptions.makeScaleUpAnimation(
                    deckView, 0, 0, deckView.getWidth(), deckView.getHeight());
            startActivity(intent, opts.toBundle());
        } else {
            startActivity(intent);
        }
    }

    @Override
    public void onCardSwipeUp(PhotoItem photo) {
        if (photo == null || isAnyModalDialogShowing()) {
            return;
        }
        deckView.pauseTopVideo();
        activeDetailsDialog = ItemDetailsDialog.show(
                this,
                ioExecutor,
                mainHandler,
                workspaceMode,
                photo,
                store.isPrivacyScreenEnabled(),
                () -> onCardTapped(photo),
                () -> {
                    activeDetailsDialog = null;
                    if (!isAnyModalDialogShowing()) {
                        deckView.resumeTopVideo();
                    }
                });
    }

    private boolean isAnyModalDialogShowing() {
        return (activeAlbumDialog != null && activeAlbumDialog.isShowing())
                || (activeDetailsDialog != null && activeDetailsDialog.isShowing())
                || (activeFeedbackDialog != null && activeFeedbackDialog.isShowing());
    }

    private void maybeShowCrashRecoveryDialog() {
        if (isFinishing() || isDestroyed() || introActive) {
            return;
        }
        if (OfflineCrashReporter.hasPendingCrashReport(this) && !isAnyModalDialogShowing()) {
            openFeedbackDialog(true);
        }
    }

    private void openFeedbackDialog(boolean crashRecovery) {
        if (activeFeedbackDialog != null && activeFeedbackDialog.isShowing()) {
            return;
        }
        deckView.pauseTopVideo();
        String report = crashRecovery
                ? OfflineCrashReporter.getPendingCrashReport(this)
                : OfflineCrashReporter.buildHealthyDiagnostics(this, resolveActiveTitle(session.getActiveBucketId()));
        activeFeedbackDialog = FeedbackDialog.show(
                this,
                crashRecovery,
                workspaceMode,
                report,
                store.isPrivacyScreenEnabled(),
                () -> {
                    activeFeedbackDialog = null;
                    if (!isAnyModalDialogShowing()) {
                        deckView.resumeTopVideo();
                    }
                });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode == REQ_OPEN_BIN || requestCode == REQ_DOC_ALL_FILES)
                && hasWorkspaceAccess(workspaceMode)) {
            loadWorkspaceAsync();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MEDIA_PERMISSION) {
            return;
        }
        hasRequestedPermissionOnce = true;
        if (hasWorkspaceAccess(workspaceMode)) {
            loadWorkspaceAsync();
        } else {
            showPermissionState();
            if (!shouldShowWorkspaceRationale()) {
                btnGrantPermission.setText(R.string.perm_settings);
            }
            syncOpenAlbumSheet(false);
        }
    }

    private void loadWorkspaceAsync() {
        if (isLoadingWorkspace) {
            return;
        }
        isLoadingWorkspace = true;
        final WorkspaceMode requestedMode = workspaceMode;
        final int requestedGen = ++loadGeneration;

        permissionView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);
        loadingSpinner.setVisibility(View.VISIBLE);
        updateLimitedAccessBanner();

        final List<String> docTrees = store.getDocTreeUris();
        ioExecutor.execute(() -> {
            List<PhotoItem> items = MediaRepository.loadWorkspaceItems(this, requestedMode, docTrees);
            List<Long> savedBin = store.getBinIds(requestedMode);
            Set<Long> savedKept = store.getKeptIds(requestedMode);

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()
                        || requestedMode != workspaceMode
                        || requestedGen != loadGeneration) {
                    return;
                }
                isLoadingWorkspace = false;
                loadingSpinner.setVisibility(View.GONE);
                session.loadState(items, savedBin, savedKept);
                List<AlbumBucket> loadedBuckets = session.buildAlbumBuckets();
                if (!containsBucket(loadedBuckets, session.getActiveBucketId())) {
                    session.setActiveBucket(AlbumBucket.ALL_ID);
                    store.setActiveBucketId(workspaceMode, AlbumBucket.ALL_ID);
                }
                saveActiveSessionState();
                refreshDeckAndUi();
                maybeStartBlurScanIfNeeded();
                syncOpenAlbumSheet(false);
            });
        });
    }

    private void syncOpenAlbumSheet(boolean isLoading) {
        if (activeAlbumDialog == null || !activeAlbumDialog.isShowing()) {
            return;
        }
        boolean access = hasWorkspaceAccess(workspaceMode);
        List<AlbumBucket> buckets = (access && !isLoading)
                ? session.buildAlbumBuckets()
                : Collections.emptyList();
        activeAlbumDialog.updateState(
                workspaceMode,
                session.getDocTypeFilter(),
                buckets,
                session.getActiveBucketId(),
                session.getSortMode(),
                access,
                access && isLoading);
    }

    private void maybeStartBlurScanIfNeeded() {
        cancelBackgroundScans();
        if (session.needsDuplicateScan()) {
            startDuplicateScanOrRebuild();
            return;
        }
        if (!isLoadingWorkspace) {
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
        final WorkspaceMode targetMode = workspaceMode;
        List<PhotoItem> unscanned = session.getUnscannedDHashPhotosInActiveBucket();
        if (unscanned.isEmpty()) {
            if (!isLoadingWorkspace) {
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

        if (targetMode == WorkspaceMode.DOCUMENTS) {
            activeDocScan = DocumentDetector.scanBatch(this, unscanned, new DocumentDetector.ScanListener() {
                @Override
                public void onProgress(int completed, int totalCount) {
                    mainHandler.post(() -> {
                        if (!isDestroyed()
                                && generation == duplicateBuildGeneration
                                && workspaceMode == WorkspaceMode.DOCUMENTS
                                && session.needsDuplicateScan()) {
                            txtBlurScanStatus.setText(getString(R.string.dup_scanning_status, completed, totalCount));
                        }
                    });
                }

                @Override
                public void onFinished(Map<Long, String> newHashes, boolean cancelled) {
                    if (cancelled) return;
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()
                                || generation != duplicateBuildGeneration
                                || workspaceMode != WorkspaceMode.DOCUMENTS) {
                            return;
                        }
                        activeDocScan = null;
                        store.saveDocHashes(newHashes);
                        session.mergeDocHashes(newHashes);
                        rebuildDuplicateDeckAsync(generation, WorkspaceMode.DOCUMENTS);
                    });
                }
            });
            return;
        }

        activeDuplicateScan = DuplicateDetector.scanBatch(this, unscanned, new DuplicateDetector.ScanListener() {
            @Override
            public void onProgress(int completed, int totalCount) {
                mainHandler.post(() -> {
                    if (!isDestroyed()
                            && generation == duplicateBuildGeneration
                            && workspaceMode == targetMode
                            && session.needsDuplicateScan()) {
                        txtBlurScanStatus.setText(getString(R.string.dup_scanning_status, completed, totalCount));
                    }
                });
            }

            @Override
            public void onFinished(Map<Long, Long> newHashes, boolean cancelled) {
                if (cancelled) return;
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()
                            || generation != duplicateBuildGeneration
                            || workspaceMode != targetMode) {
                        return;
                    }
                    activeDuplicateScan = null;
                    store.saveDHashes(targetMode, newHashes);
                    session.mergeDHashes(newHashes);
                    rebuildDuplicateDeckAsync(generation, targetMode);
                });
            }
        });
    }

    private void rebuildDuplicateDeckAsync(int generation, WorkspaceMode targetMode) {
        if (!session.needsDuplicateScan() || workspaceMode != targetMode) {
            loadingSpinner.setVisibility(View.GONE);
            txtBlurScanStatus.setVisibility(View.GONE);
            return;
        }

        final List<PhotoItem> unreviewedSnap = session.snapshotUnreviewedInActiveBucket();
        final List<PhotoItem> keptSnap = session.snapshotKeptInActiveBucket();
        final Map<Long, Long> hashSnap = targetMode == WorkspaceMode.DOCUMENTS ? null : session.snapshotDHashes();
        final Map<Long, String> docHashSnap = targetMode == WorkspaceMode.DOCUMENTS ? session.snapshotDocHashes() : null;

        ioExecutor.execute(() -> {
            DuplicateDetector.DuplicateResult result = targetMode == WorkspaceMode.DOCUMENTS
                    ? DocumentDetector.buildDocumentDuplicateDeck(unreviewedSnap, keptSnap, docHashSnap)
                    : DuplicateDetector.buildDuplicateDeck(unreviewedSnap, keptSnap, hashSnap);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()
                        || generation != duplicateBuildGeneration
                        || workspaceMode != targetMode
                        || !session.needsDuplicateScan()) {
                    return;
                }
                loadingSpinner.setVisibility(View.GONE);
                txtBlurScanStatus.setVisibility(View.GONE);
                session.applyDuplicateResult(result);
                refreshDeckAndUi();
            });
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
        if (activeDocScan != null) {
            activeDocScan.cancel();
            activeDocScan = null;
        }
    }

    private void saveActiveSessionState() {
        store.saveSessionState(workspaceMode, session.getOrderedBinIds(), session.getKeptIds());
    }

    private void refreshDeckAndUi() {
        List<PhotoItem> initial = session.peekUpcoming(PREFETCH_LOOKAHEAD);
        deckView.setCards(initial);
        if (isAnyModalDialogShowing()) {
            deckView.pauseTopVideo();
        }
        PhotoBitmapLoader.getInstance().prefetch(this, initial, deckView.getDecodeMaxEdgePx());
        updateHeaderAndButtons();
        resetDragFeedback();
        updateAdaptiveBackdropForTopCard();
    }

    private void updateAdaptiveBackdropForTopCard() {
        // PdfReaderPro clean Material 3 style keeps calm solid #0A0A0F behind the deck.
        fadeOutAdaptiveGlow();
    }

    private void animateAdaptiveGlowTo(int targetRgb) {
        if (adaptiveColorAnimator != null) {
            adaptiveColorAnimator.cancel();
        }
        int start = currentAdaptiveColor != 0
                ? currentAdaptiveColor
                : Color.argb(0, Color.red(targetRgb), Color.green(targetRgb), Color.blue(targetRgb));
        int end = Color.argb(66, Color.red(targetRgb), Color.green(targetRgb), Color.blue(targetRgb));
        if (ambientAdaptiveGlow.getAlpha() < 0.05f) {
            ambientAdaptiveGlow.animate().alpha(1f).setDuration(300L).start();
        }
        adaptiveColorAnimator = ValueAnimator.ofArgb(start, end);
        adaptiveColorAnimator.setDuration(360L);
        adaptiveColorAnimator.setInterpolator(new DecelerateInterpolator());
        adaptiveColorAnimator.addUpdateListener(anim -> {
            int c = (int) anim.getAnimatedValue();
            currentAdaptiveColor = c;
            int center = Color.argb(Color.alpha(c) / 2, Color.red(c), Color.green(c), Color.blue(c));
            int edge = Color.argb(0, Color.red(c), Color.green(c), Color.blue(c));
            adaptiveGlowDrawable.setColors(new int[]{c, center, edge});
        });
        adaptiveColorAnimator.start();
    }

    private void fadeOutAdaptiveGlow() {
        if (adaptiveColorAnimator != null) {
            adaptiveColorAnimator.cancel();
        }
        currentAdaptiveColor = 0;
        ambientAdaptiveGlow.animate().alpha(0f).setDuration(240L).start();
        fadeOutFrostedBackdropBitmap();
    }

    private void fadeOutFrostedBackdropBitmap() {
        if (ambientFrostedBackdrop == null) {
            return;
        }
        ambientFrostedBackdrop.animate().cancel();
        ambientFrostedBackdrop.animate()
                .alpha(0f)
                .setDuration(220L)
                .withEndAction(() -> {
                    if (ambientFrostedBackdrop != null && ambientFrostedBackdrop.getAlpha() < 0.02f) {
                        ambientFrostedBackdrop.setImageDrawable(null);
                    }
                })
                .start();
    }

    private void updateHeaderAndButtons() {
        String activeId = session.getActiveBucketId();
        String albumTitle = resolveActiveTitle(activeId);
        String sortSuffix = sortLabelSuffix(session.getSortMode());
        txtAlbumTitle.setText(sortSuffix.isEmpty() ? albumTitle : (albumTitle + " · " + sortSuffix));

        int remaining = session.getRemainingCount();
        txtRemainingCount.setText(remaining > 0 ? ("· " + remaining) : "");

        int totalInBucket = session.getActiveBucketTotalCount();
        if (totalInBucket > 0 && hasWorkspaceAccess(workspaceMode)) {
            int reviewed = session.getActiveBucketReviewedCount();
            float frac = Math.max(0f, Math.min(1f, reviewed / (float) totalInBucket));
            headerProgressTrack.setVisibility(View.VISIBLE);
            headerProgressFill.animate()
                    .scaleX(frac)
                    .setDuration(240L)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        } else {
            headerProgressTrack.setVisibility(View.GONE);
        }

        int binCount = session.getBinCount();
        txtBinBadge.setText(binCount > 0 ? (getString(R.string.bin_label) + " (" + binCount + ")") : getString(R.string.bin_label));

        boolean hasCard = remaining > 0;
        boolean scanningDuplicates = (activeDuplicateScan != null || activeDocScan != null) && !hasCard;
        deckView.setVisibility(hasCard ? View.VISIBLE : View.GONE);
        boolean wasEmpty = emptyView.getVisibility() == View.VISIBLE;
        boolean shouldShowEmpty = !hasCard && !scanningDuplicates;
        emptyView.setVisibility(shouldShowEmpty ? View.VISIBLE : View.GONE);
        bottomActions.setVisibility(View.VISIBLE);

        btnKeep.setEnabled(hasCard);
        btnKeep.setAlpha(hasCard ? 1f : 0.28f);
        btnDelete.setEnabled(hasCard);
        btnDelete.setAlpha(hasCard ? 1f : 0.28f);
        btnUndo.setEnabled(session.canUndo());
        btnUndo.setAlpha(session.canUndo() ? 1f : 0.30f);

        if (shouldShowEmpty) {
            int keptCount = session.getKeptCount();
            if (keptCount > 0 && binCount > 0) {
                txtEmptyRecapPill.setText(getString(R.string.empty_recap_kept_and_bin, keptCount, binCount));
                txtEmptyRecapPill.setVisibility(View.VISIBLE);
            } else if (keptCount > 0) {
                txtEmptyRecapPill.setText(getString(R.string.empty_recap_kept_only, keptCount));
                txtEmptyRecapPill.setVisibility(View.VISIBLE);
            } else {
                txtEmptyRecapPill.setVisibility(View.GONE);
            }

            long totalFreed = store.getTotalBytesFreed();
            if (totalFreed > 0L) {
                txtEmptyFreedPill.setText(getString(
                        R.string.lifetime_freed_stat,
                        FormatUtils.formatBytes(totalFreed),
                        store.getTotalItemsDeleted()));
                txtEmptyFreedPill.setVisibility(View.VISIBLE);
            } else {
                txtEmptyFreedPill.setVisibility(View.GONE);
            }

            if (binCount > 0) {
                String bytes = FormatUtils.formatBytes(session.getBinTotalBytes());
                txtEmptySubtitle.setText(getString(R.string.empty_subtitle_bin, binCount, bytes));
                btnEmptyOpenBin.setVisibility(View.VISIBLE);
                btnEmptyOpenBin.setText(getString(R.string.action_open_bin) + " (" + binCount + ")");
            } else {
                if (workspaceMode == WorkspaceMode.DOCUMENTS && keptCount == 0) {
                    txtEmptySubtitle.setText(R.string.empty_subtitle_docs_empty);
                } else {
                    txtEmptySubtitle.setText(session.needsDuplicateScan()
                            ? R.string.empty_subtitle_duplicates
                            : R.string.empty_subtitle_clean);
                }
                btnEmptyOpenBin.setVisibility(View.GONE);
            }

            if (!wasEmpty && emptyCheckBadge != null) {
                emptyCheckBadge.setScaleX(0.72f);
                emptyCheckBadge.setScaleY(0.72f);
                GlassEffectHelper.animateSpringScale(emptyCheckBadge, 1f, 0.58f, 380f);
                if (imgEmptyCheck != null) {
                    imgEmptyCheck.setImageResource(R.drawable.avd_check_draw);
                    if (imgEmptyCheck.getDrawable() instanceof Animatable) {
                        ((Animatable) imgEmptyCheck.getDrawable()).start();
                    }
                }
                GlassEffectHelper.staggerSpringIn(txtEmptyRecapPill, 0);
            }
        }
        updateHintAndCompareVisibility();
    }

    private String resolveActiveTitle(String activeId) {
        for (AlbumBucket b : session.buildAlbumBuckets()) {
            if (b.id.equals(activeId)) {
                if (workspaceMode == WorkspaceMode.DOCUMENTS
                        && !AlbumBucket.ALL_ID.equals(activeId)
                        && session.getDocTypeFilter() != SwipeSession.DocTypeFilter.ALL) {
                    return b.name + " · " + docTypeLabel(session.getDocTypeFilter());
                }
                return b.name;
            }
        }
        if (workspaceMode == WorkspaceMode.VIDEOS) return getString(R.string.all_videos);
        if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            SwipeSession.DocTypeFilter f = session.getDocTypeFilter();
            return f == SwipeSession.DocTypeFilter.ALL
                    ? getString(R.string.all_documents)
                    : docTypeLabel(f);
        }
        return getString(R.string.all_photos);
    }

    private String docTypeLabel(SwipeSession.DocTypeFilter filter) {
        switch (filter) {
            case PDF:
                return getString(R.string.doc_type_pdf);
            case OFFICE:
                return getString(R.string.doc_type_office);
            case APK:
                return getString(R.string.doc_type_apk);
            case ALL:
            default:
                return getString(R.string.all_documents);
        }
    }

    private String sortLabelSuffix(SwipeSession.SortMode mode) {
        switch (mode) {
            case DUPLICATES:
                return getString(R.string.sort_duplicates);
            case BLURRY_FIRST:
                return getString(R.string.sort_blurry);
            case LONGEST:
                return getString(R.string.sort_longest);
            case SHORT_CLIPS:
                return getString(R.string.sort_short_clips);
            case OLD_APKS:
                return getString(R.string.sort_old_apks);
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
        boolean hasCard = session.getRemainingCount() > 0 && hasWorkspaceAccess(workspaceMode);
        PhotoItem cmp = session.getComparePhoto();
        boolean visualCompareSupported = cmp != null && (!cmp.isDocument() || cmp.isPdf());
        boolean canCompare = hasCard && visualCompareSupported;
        boolean showVideoSound = hasCard && workspaceMode == WorkspaceMode.VIDEOS;
        boolean showHint = hasCard && !canCompare && !showVideoSound && store.getTotalSwipes() < 4;

        btnCompareHold.setVisibility(canCompare ? View.VISIBLE : View.GONE);
        btnVideoSound.setVisibility(showVideoSound ? View.VISIBLE : View.GONE);
        hintStrip.setVisibility(showHint ? View.VISIBLE : View.INVISIBLE);
    }

    private void showPermissionState() {
        loadingSpinner.setVisibility(View.GONE);
        deckView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);
        bottomActions.setVisibility(View.GONE);
        hintStrip.setVisibility(View.INVISIBLE);
        btnCompareHold.setVisibility(View.GONE);
        btnVideoSound.setVisibility(View.GONE);
        txtLimitedAccess.setVisibility(View.GONE);
        txtBlurScanStatus.setVisibility(View.GONE);
        headerProgressTrack.setVisibility(View.GONE);
        permissionView.setVisibility(View.VISIBLE);
        fadeOutAdaptiveGlow();
    }

    private void updateLimitedAccessBanner() {
        if (workspaceMode == WorkspaceMode.DOCUMENTS
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            txtLimitedAccess.setVisibility(View.GONE);
            return;
        }
        String perm = workspaceMode == WorkspaceMode.VIDEOS
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_MEDIA_IMAGES;
        boolean isPartial = checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        txtLimitedAccess.setVisibility(isPartial ? View.VISIBLE : View.GONE);
    }

    private boolean hasWorkspaceAccess(WorkspaceMode mode) {
        if (mode == WorkspaceMode.DOCUMENTS) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return Environment.isExternalStorageManager();
            }
            return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            String perm = mode == WorkspaceMode.VIDEOS
                    ? Manifest.permission.READ_MEDIA_VIDEO
                    : Manifest.permission.READ_MEDIA_IMAGES;
            return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            String perm = mode == WorkspaceMode.VIDEOS
                    ? Manifest.permission.READ_MEDIA_VIDEO
                    : Manifest.permission.READ_MEDIA_IMAGES;
            return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestWorkspaceAccess() {
        if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                launchAllFilesPermissionSettings();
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
            return;
        }

        String mediaPerm = workspaceMode == WorkspaceMode.VIDEOS
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_MEDIA_IMAGES;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            requestPermissions(new String[]{
                    mediaPerm,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }, REQ_MEDIA_PERMISSION);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(new String[]{mediaPerm}, REQ_MEDIA_PERMISSION);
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

    private void launchAllFilesPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQ_DOC_ALL_FILES);
        } catch (Throwable ignored) {
            try {
                Intent fallback = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                startActivityForResult(fallback, REQ_DOC_ALL_FILES);
            } catch (Throwable ignored2) {
            }
        }
    }

    private boolean shouldShowWorkspaceRationale() {
        if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            String perm = workspaceMode == WorkspaceMode.VIDEOS
                    ? Manifest.permission.READ_MEDIA_VIDEO
                    : Manifest.permission.READ_MEDIA_IMAGES;
            return shouldShowRequestPermissionRationale(perm);
        }
        return shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }
}
