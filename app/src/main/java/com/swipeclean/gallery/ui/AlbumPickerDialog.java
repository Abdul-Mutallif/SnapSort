package com.swipeclean.gallery.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.model.AlbumBucket;
import com.swipeclean.gallery.model.SwipeSession;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Liquid Glass sheet dialog for switching Homes (Photos | Videos | Documents),
 * choosing Document file type filters (All, PDF, Docs & Office, APKs),
 * choosing workspace-tailored sort modes, and filtering folders.
 * Selections apply live while keeping the sheet open until the user taps back,
 * swipes back/down, or taps outside.
 */
public final class AlbumPickerDialog {
    public interface Listener {
        void onWorkspaceSelected(WorkspaceMode workspace);
        void onDocTypeSelected(SwipeSession.DocTypeFilter docTypeFilter);
        void onAlbumSelected(AlbumBucket bucket);
        void onSortModeSelected(SwipeSession.SortMode sortMode);
        void onResetKeptRequested();
        void onRequestPermissionRequested();
        void onFeedbackRequested();
        void onFolderSortToggled(boolean sortBySize);
        void onSheetDismissed();
    }

    /**
     * Live handle to an open Folders & Sort sheet so workspace loads, filter changes,
     * and reset-kept counts refresh in place without closing the sheet prematurely.
     */
    public static final class Controller {
        private final Dialog dialog;
        private final Context context;
        private final View sheetRoot;
        private final boolean isTabletMode;
        private final RecyclerView recycler;
        private final FolderAdapter adapter;

        private final View headerBadge;
        private final ImageView headerIcon;
        private final TextView resetBtn;
        private final TextView feedbackBtn;
        private final TextView folderSortBtn;

        private final View segBar;
        private final View thumb;
        private final View tabPhotos;
        private final View tabVideos;
        private final View tabDocs;
        private final ImageView icPhotos;
        private final ImageView icVideos;
        private final ImageView icDocs;
        private final TextView txtPhotos;
        private final TextView txtVideos;
        private final TextView txtDocs;

        private final View docTypeLabel;
        private final HorizontalScrollView docTypeScroll;
        private final HorizontalScrollView sortScroll;
        private final TextView chipDocAll;
        private final TextView chipDocPdf;
        private final TextView chipDocOffice;
        private final TextView chipDocApk;

        private final TextView chipNewest;
        private final TextView chipOldest;
        private final TextView chipLargest;
        private final TextView chipBlurry;
        private final TextView chipLongest;
        private final TextView chipShortClips;
        private final TextView chipOldApks;
        private final TextView chipDuplicates;

        private WorkspaceMode workspace;
        private SwipeSession.DocTypeFilter docType;
        private SwipeSession.SortMode sortMode;
        private String activeBucketId;
        private boolean sortFoldersBySize;
        private int slotWidth;
        private boolean dismissing;

        private Controller(
                Dialog dialog,
                Context context,
                View sheetRoot,
                boolean isTabletMode,
                WorkspaceMode workspace,
                SwipeSession.DocTypeFilter docType,
                List<AlbumBucket> buckets,
                String activeBucketId,
                SwipeSession.SortMode sortMode,
                boolean sortFoldersBySize,
                boolean hasAccess,
                Listener listener) {
            this.dialog = dialog;
            this.context = context;
            this.sheetRoot = sheetRoot;
            this.isTabletMode = isTabletMode;
            this.workspace = workspace != null ? workspace : WorkspaceMode.IMAGES;
            this.docType = docType != null ? docType : SwipeSession.DocTypeFilter.ALL;
            this.activeBucketId = activeBucketId != null ? activeBucketId : AlbumBucket.ALL_ID;
            this.sortMode = SwipeSession.normalizeSortForWorkspace(sortMode, this.workspace);
            this.sortFoldersBySize = sortFoldersBySize;

            this.headerBadge = sheetRoot.findViewById(R.id.sheet_header_badge);
            this.headerIcon = sheetRoot.findViewById(R.id.sheet_header_icon);
            this.resetBtn = sheetRoot.findViewById(R.id.btn_reset_kept);
            this.feedbackBtn = sheetRoot.findViewById(R.id.btn_sheet_feedback);
            this.folderSortBtn = sheetRoot.findViewById(R.id.btn_folder_sort);

            this.segBar = sheetRoot.findViewById(R.id.workspace_segmented_bar);
            this.thumb = sheetRoot.findViewById(R.id.segment_thumb);
            this.tabPhotos = sheetRoot.findViewById(R.id.tab_workspace_photos);
            this.tabVideos = sheetRoot.findViewById(R.id.tab_workspace_videos);
            this.tabDocs = sheetRoot.findViewById(R.id.tab_workspace_docs);
            this.icPhotos = sheetRoot.findViewById(R.id.ic_tab_photos);
            this.icVideos = sheetRoot.findViewById(R.id.ic_tab_videos);
            this.icDocs = sheetRoot.findViewById(R.id.ic_tab_docs);
            this.txtPhotos = sheetRoot.findViewById(R.id.txt_tab_photos);
            this.txtVideos = sheetRoot.findViewById(R.id.txt_tab_videos);
            this.txtDocs = sheetRoot.findViewById(R.id.txt_tab_docs);

            this.docTypeLabel = sheetRoot.findViewById(R.id.doc_type_section_label);
            this.docTypeScroll = sheetRoot.findViewById(R.id.doc_type_scroll);
            this.sortScroll = sheetRoot.findViewById(R.id.sort_scroll);
            this.chipDocAll = sheetRoot.findViewById(R.id.chip_doc_all);
            this.chipDocPdf = sheetRoot.findViewById(R.id.chip_doc_pdf);
            this.chipDocOffice = sheetRoot.findViewById(R.id.chip_doc_office);
            this.chipDocApk = sheetRoot.findViewById(R.id.chip_doc_apk);

            this.chipNewest = sheetRoot.findViewById(R.id.chip_sort_newest);
            this.chipOldest = sheetRoot.findViewById(R.id.chip_sort_oldest);
            this.chipLargest = sheetRoot.findViewById(R.id.chip_sort_largest);
            this.chipBlurry = sheetRoot.findViewById(R.id.chip_sort_blurry);
            this.chipLongest = sheetRoot.findViewById(R.id.chip_sort_longest);
            this.chipShortClips = sheetRoot.findViewById(R.id.chip_sort_short_clips);
            this.chipOldApks = sheetRoot.findViewById(R.id.chip_sort_old_apks);
            this.chipDuplicates = sheetRoot.findViewById(R.id.chip_sort_duplicates);

            this.recycler = sheetRoot.findViewById(R.id.album_recycler);
            this.recycler.setLayoutManager(new LinearLayoutManager(context));
            this.adapter = new FolderAdapter(
                    context,
                    this.workspace,
                    buckets,
                    this.activeBucketId,
                    this.sortFoldersBySize,
                    hasAccess,
                    false,
                    bucket -> selectBucket(bucket, listener),
                    () -> {
                        if (!dismissing && listener != null) {
                            listener.onRequestPermissionRequested();
                        }
                    });
            this.recycler.setAdapter(this.adapter);

            bindInteractions(listener);
            updateRecyclerHeight();
            renderHeader();
            renderFolderSortButton();
            renderWorkspaceTabs(false);
            renderDocTypeChips();
            renderSortChips();
            scrollSortChipIntoView();
            scrollActiveFolderIntoView();
        }

        public boolean isShowing() {
            return dialog.isShowing();
        }

        public void dismissImmediate() {
            dismissing = true;
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        }

        public void dismissAnimated() {
            if (dismissing || !dialog.isShowing()) {
                return;
            }
            dismissing = true;
            sheetRoot.animate().cancel();
            if (isTabletMode) {
                sheetRoot.animate()
                        .scaleX(0.94f)
                        .scaleY(0.94f)
                        .alpha(0f)
                        .setDuration(170L)
                        .setInterpolator(new DecelerateInterpolator(1.3f))
                        .withEndAction(this::safeDismiss)
                        .start();
            } else {
                float slideDist = Math.max(sheetRoot.getHeight(), 320f);
                sheetRoot.animate()
                        .translationY(slideDist)
                        .alpha(0f)
                        .setDuration(190L)
                        .setInterpolator(new DecelerateInterpolator(1.3f))
                        .withEndAction(this::safeDismiss)
                        .start();
            }
        }

        public void updateState(
                WorkspaceMode nextWorkspace,
                SwipeSession.DocTypeFilter nextDocType,
                List<AlbumBucket> buckets,
                String nextBucketId,
                SwipeSession.SortMode nextSortMode,
                boolean hasAccess,
                boolean isLoading) {
            if (dismissing || !dialog.isShowing()) {
                return;
            }
            WorkspaceMode resolvedWs = nextWorkspace != null ? nextWorkspace : WorkspaceMode.IMAGES;
            boolean wsChanged = resolvedWs != this.workspace;
            if (wsChanged) {
                beginSheetTransition();
            }
            this.workspace = resolvedWs;
            this.docType = nextDocType != null ? nextDocType : SwipeSession.DocTypeFilter.ALL;
            this.activeBucketId = nextBucketId != null ? nextBucketId : AlbumBucket.ALL_ID;
            this.sortMode = SwipeSession.normalizeSortForWorkspace(nextSortMode, this.workspace);

            renderHeader();
            renderFolderSortButton();
            renderWorkspaceTabs(wsChanged);
            renderDocTypeChips();
            renderSortChips();
            this.adapter.update(
                    this.workspace,
                    buckets,
                    this.activeBucketId,
                    this.sortFoldersBySize,
                    hasAccess,
                    isLoading);
            updateRecyclerHeight();
            if (wsChanged) {
                scrollSortChipIntoView();
            }
            if (!isLoading && hasAccess) {
                scrollActiveFolderIntoView();
            }
        }

        private void selectBucket(AlbumBucket bucket, Listener listener) {
            if (dismissing || bucket == null) {
                return;
            }
            this.activeBucketId = bucket.id;
            this.adapter.setSelectedBucketId(bucket.id);
            if (listener != null) {
                listener.onAlbumSelected(bucket);
            }
        }

        private void safeDismiss() {
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        }

        private void bindInteractions(Listener listener) {
            GlassEffectHelper.attachMorphingPress(resetBtn, 10f, 8f);
            resetBtn.setOnClickListener(v -> {
                if (!dismissing && listener != null) {
                    listener.onResetKeptRequested();
                }
            });
            if (feedbackBtn != null) {
                GlassEffectHelper.attachMorphingPress(feedbackBtn, 10f, 8f);
                feedbackBtn.setOnClickListener(v -> {
                    if (dismissing) return;
                    dismissAnimated();
                    if (listener != null) {
                        listener.onFeedbackRequested();
                    }
                });
            }
            if (folderSortBtn != null) {
                GlassEffectHelper.attachMorphingPress(folderSortBtn, 10f, 8f);
                folderSortBtn.setOnClickListener(v -> {
                    if (dismissing) return;
                    this.sortFoldersBySize = !this.sortFoldersBySize;
                    renderFolderSortButton();
                    this.adapter.setSortBySize(this.sortFoldersBySize);
                    scrollActiveFolderIntoView();
                    if (listener != null) {
                        listener.onFolderSortToggled(this.sortFoldersBySize);
                    }
                });
            }

            GlassEffectHelper.applyDarkGloss(segBar, 12f, Color.WHITE, false);
            GlassEffectHelper.attachLiquidPress(tabPhotos);
            GlassEffectHelper.attachLiquidPress(tabVideos);
            GlassEffectHelper.attachLiquidPress(tabDocs);

            segBar.post(() -> {
                int usable = Math.max(90, segBar.getWidth() - segBar.getPaddingLeft() - segBar.getPaddingRight());
                slotWidth = usable / 3;
                ViewGroup.LayoutParams lp = thumb.getLayoutParams();
                lp.width = slotWidth;
                thumb.setLayoutParams(lp);
                thumb.setTranslationX(workspaceIndex(workspace) * slotWidth);
                thumb.setVisibility(View.VISIBLE);
            });

            WorkspaceClick onWorkspaceClick = target -> {
                if (dismissing || target == workspace) {
                    return;
                }
                beginSheetTransition();
                this.workspace = target;
                this.sortMode = SwipeSession.normalizeSortForWorkspace(this.sortMode, target);
                renderHeader();
                renderFolderSortButton();
                renderWorkspaceTabs(true);
                renderDocTypeChips();
                renderSortChips();
                this.adapter.update(
                        target,
                        Collections.emptyList(),
                        AlbumBucket.ALL_ID,
                        this.sortFoldersBySize,
                        true,
                        true);
                updateRecyclerHeight();
                scrollSortChipIntoView();
                if (listener != null) {
                    listener.onWorkspaceSelected(target);
                }
            };
            tabPhotos.setOnClickListener(v -> onWorkspaceClick.onPick(WorkspaceMode.IMAGES));
            tabVideos.setOnClickListener(v -> onWorkspaceClick.onPick(WorkspaceMode.VIDEOS));
            tabDocs.setOnClickListener(v -> onWorkspaceClick.onPick(WorkspaceMode.DOCUMENTS));

            DocTypeClick onDocTypeClick = filter -> {
                if (dismissing || filter == docType) {
                    return;
                }
                this.docType = filter;
                renderDocTypeChips();
                if (listener != null) {
                    listener.onDocTypeSelected(filter);
                }
            };
            chipDocAll.setOnClickListener(v -> onDocTypeClick.onPick(SwipeSession.DocTypeFilter.ALL));
            chipDocPdf.setOnClickListener(v -> onDocTypeClick.onPick(SwipeSession.DocTypeFilter.PDF));
            chipDocOffice.setOnClickListener(v -> onDocTypeClick.onPick(SwipeSession.DocTypeFilter.OFFICE));
            chipDocApk.setOnClickListener(v -> onDocTypeClick.onPick(SwipeSession.DocTypeFilter.APK));

            SortClick onSortClick = mode -> {
                if (dismissing) {
                    return;
                }
                SwipeSession.SortMode normalized = SwipeSession.normalizeSortForWorkspace(mode, workspace);
                if (normalized == sortMode) {
                    return;
                }
                this.sortMode = normalized;
                renderSortChips();
                if (listener != null) {
                    listener.onSortModeSelected(normalized);
                }
            };
            chipNewest.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.NEWEST));
            chipOldest.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.OLDEST));
            chipLargest.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.LARGEST));
            chipBlurry.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.BLURRY_FIRST));
            chipLongest.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.LONGEST));
            chipShortClips.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.SHORT_CLIPS));
            chipOldApks.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.OLD_APKS));
            chipDuplicates.setOnClickListener(v -> onSortClick.onPick(SwipeSession.SortMode.DUPLICATES));

            if (!isTabletMode) {
                attachSwipeDownDismiss(sheetRoot);
                View sheetHeader = sheetRoot.findViewById(R.id.sheet_header);
                if (sheetHeader != null) {
                    attachSwipeDownDismiss(sheetHeader);
                }
            }
        }

        private void attachSwipeDownDismiss(View targetView) {
            final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            final float dismissThresholdPx = 84f * context.getResources().getDisplayMetrics().density;
            targetView.setOnTouchListener(new View.OnTouchListener() {
                private float startRawY;
                private float startRawX;
                private boolean dragging;

                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if (dismissing) {
                        return false;
                    }
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            startRawY = event.getRawY();
                            startRawX = event.getRawX();
                            dragging = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dy = event.getRawY() - startRawY;
                            float dx = event.getRawX() - startRawX;
                            if (!dragging && dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                                dragging = true;
                            }
                            if (dragging) {
                                float clamped = Math.max(0f, dy);
                                sheetRoot.setTranslationY(clamped);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            if (dragging) {
                                if (sheetRoot.getTranslationY() >= dismissThresholdPx
                                        && event.getActionMasked() == MotionEvent.ACTION_UP) {
                                    dismissAnimated();
                                } else {
                                    sheetRoot.animate()
                                            .translationY(0f)
                                            .setDuration(180L)
                                            .setInterpolator(new DecelerateInterpolator(1.6f))
                                            .start();
                                }
                                dragging = false;
                                return true;
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
        }

        private void renderHeader() {
            int activeAccent = resolveWorkspaceAccent(context, workspace);
            if (headerBadge != null && headerIcon != null) {
                GradientDrawable badgeBg = new GradientDrawable();
                badgeBg.setCornerRadius(9f * context.getResources().getDisplayMetrics().density);
                badgeBg.setColor(Color.argb(
                        38, Color.red(activeAccent), Color.green(activeAccent), Color.blue(activeAccent)));
                headerBadge.setBackground(badgeBg);
                headerIcon.setColorFilter(activeAccent);
            }
            GlassEffectHelper.applyTonalChip(resetBtn, false, activeAccent);
            if (feedbackBtn != null) {
                GlassEffectHelper.applyTonalChip(feedbackBtn, false, activeAccent);
            }
        }

        private void renderFolderSortButton() {
            if (folderSortBtn == null) {
                return;
            }
            int activeAccent = resolveWorkspaceAccent(context, workspace);
            folderSortBtn.setText(sortFoldersBySize ? R.string.folder_sort_size : R.string.folder_sort_count);
            GlassEffectHelper.applyTonalChip(folderSortBtn, sortFoldersBySize, activeAccent);
            folderSortBtn.setTextColor(sortFoldersBySize
                    ? activeAccent
                    : context.getColor(R.color.text_secondary));
        }

        private void beginSheetTransition() {
            if (sheetRoot instanceof ViewGroup && dialog.isShowing()) {
                TransitionManager.beginDelayedTransition(
                        (ViewGroup) sheetRoot,
                        new AutoTransition().setDuration(170L));
            }
        }

        private void renderWorkspaceTabs(boolean animateThumb) {
            int muted = context.getColor(R.color.text_secondary);
            int violet = context.getColor(R.color.accent_violet);
            int cyan = context.getColor(R.color.accent_cyan);
            int amber = context.getColor(R.color.accent_amber);

            styleWorkspaceTab(tabPhotos, icPhotos, txtPhotos, workspace == WorkspaceMode.IMAGES, violet, muted);
            styleWorkspaceTab(tabVideos, icVideos, txtVideos, workspace == WorkspaceMode.VIDEOS, cyan, muted);
            styleWorkspaceTab(tabDocs, icDocs, txtDocs, workspace == WorkspaceMode.DOCUMENTS, amber, muted);
            GlassEffectHelper.applyTintedDarkGloss(
                    thumb, 10f, resolveWorkspaceAccent(context, workspace), false);

            if (slotWidth > 0) {
                float targetX = workspaceIndex(workspace) * slotWidth;
                if (animateThumb) {
                    GlassEffectHelper.animateSpringTranslationX(thumb, targetX, 0.78f, 520f);
                } else {
                    thumb.setTranslationX(targetX);
                }
            }
        }

        private void renderDocTypeChips() {
            if (workspace != WorkspaceMode.DOCUMENTS) {
                docTypeLabel.setVisibility(View.GONE);
                docTypeScroll.setVisibility(View.GONE);
                return;
            }
            docTypeLabel.setVisibility(View.VISIBLE);
            docTypeScroll.setVisibility(View.VISIBLE);

            int amber = context.getColor(R.color.accent_amber);
            int secondary = context.getColor(R.color.text_secondary);

            styleChip(chipDocAll, docType == SwipeSession.DocTypeFilter.ALL, amber, secondary, 0);
            styleChip(chipDocPdf, docType == SwipeSession.DocTypeFilter.PDF, amber, secondary, R.drawable.ic_document);
            styleChip(chipDocOffice, docType == SwipeSession.DocTypeFilter.OFFICE, amber, secondary, R.drawable.ic_doc_word);
            styleChip(chipDocApk, docType == SwipeSession.DocTypeFilter.APK, amber, secondary, R.drawable.ic_doc_apk);
        }

        private void renderSortChips() {
            chipBlurry.setVisibility(workspace == WorkspaceMode.IMAGES ? View.VISIBLE : View.GONE);
            chipLongest.setVisibility(workspace == WorkspaceMode.VIDEOS ? View.VISIBLE : View.GONE);
            chipShortClips.setVisibility(workspace == WorkspaceMode.VIDEOS ? View.VISIBLE : View.GONE);
            chipOldApks.setVisibility(workspace == WorkspaceMode.DOCUMENTS ? View.VISIBLE : View.GONE);

            int accentColor = resolveWorkspaceAccent(context, workspace);
            int secondary = context.getColor(R.color.text_secondary);

            styleChip(chipNewest, sortMode == SwipeSession.SortMode.NEWEST, accentColor, secondary, 0);
            styleChip(chipOldest, sortMode == SwipeSession.SortMode.OLDEST, accentColor, secondary, 0);
            styleChip(chipLargest, sortMode == SwipeSession.SortMode.LARGEST, accentColor, secondary, 0);
            styleChip(chipBlurry, sortMode == SwipeSession.SortMode.BLURRY_FIRST, accentColor, secondary, 0);
            styleChip(chipLongest, sortMode == SwipeSession.SortMode.LONGEST, accentColor, secondary, R.drawable.ic_play);
            styleChip(chipShortClips, sortMode == SwipeSession.SortMode.SHORT_CLIPS, accentColor, secondary, R.drawable.ic_play);
            styleChip(chipOldApks, sortMode == SwipeSession.SortMode.OLD_APKS, accentColor, secondary, R.drawable.ic_doc_apk);
            styleChip(chipDuplicates, sortMode == SwipeSession.SortMode.DUPLICATES, accentColor, secondary, R.drawable.ic_compare);
        }

        private void updateRecyclerHeight() {
            int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
            float density = context.getResources().getDisplayMetrics().density;
            float frac = workspace == WorkspaceMode.DOCUMENTS ? 0.28f : 0.35f;
            int minHeight = Math.round(Math.min(180f * density, screenHeight * 0.24f));
            int maxHeight = Math.round(screenHeight * 0.38f);
            int desiredHeight = Math.max(minHeight, Math.min(maxHeight, Math.round(screenHeight * frac)));
            ViewGroup.LayoutParams lp = recycler.getLayoutParams();
            if (lp.height != desiredHeight) {
                lp.height = desiredHeight;
                recycler.setLayoutParams(lp);
            }
        }

        private void scrollSortChipIntoView() {
            View activeChip = resolveActiveSortChip();
            if (sortScroll == null || activeChip == null || activeChip.getVisibility() != View.VISIBLE) {
                return;
            }
            sortScroll.post(() -> {
                if (!dialog.isShowing() || activeChip.getVisibility() != View.VISIBLE) {
                    return;
                }
                int targetX = activeChip.getLeft()
                        - Math.max(0, (sortScroll.getWidth() - activeChip.getWidth()) / 2);
                sortScroll.smoothScrollTo(Math.max(0, targetX), 0);
            });
        }

        private View resolveActiveSortChip() {
            switch (sortMode) {
                case OLDEST:
                    return chipOldest;
                case LARGEST:
                    return chipLargest;
                case BLURRY_FIRST:
                    return chipBlurry;
                case LONGEST:
                    return chipLongest;
                case SHORT_CLIPS:
                    return chipShortClips;
                case OLD_APKS:
                    return chipOldApks;
                case DUPLICATES:
                    return chipDuplicates;
                case NEWEST:
                default:
                    return chipNewest;
            }
        }

        private void scrollActiveFolderIntoView() {
            int pos = adapter.positionOfBucket(activeBucketId);
            if (pos > 0 && recycler.getLayoutManager() instanceof LinearLayoutManager) {
                int offsetPx = Math.round(48f * context.getResources().getDisplayMetrics().density);
                recycler.post(() -> {
                    if (dialog.isShowing() && recycler.getLayoutManager() instanceof LinearLayoutManager) {
                        ((LinearLayoutManager) recycler.getLayoutManager())
                                .scrollToPositionWithOffset(pos, offsetPx);
                    }
                });
            }
        }
    }

    private AlbumPickerDialog() {}

    public static Controller show(
            Context context,
            View blurBackdropTarget,
            WorkspaceMode activeWorkspace,
            SwipeSession.DocTypeFilter activeDocType,
            List<AlbumBucket> buckets,
            String activeBucketId,
            SwipeSession.SortMode activeSortMode,
            boolean sortFoldersBySize,
            boolean hasAccess,
            boolean privacyScreenEnabled,
            Listener listener) {
        final Controller[] holder = new Controller[1];
        Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @SuppressWarnings("deprecation")
            @Override
            public void onBackPressed() {
                if (holder[0] != null) {
                    holder[0].dismissAnimated();
                } else {
                    super.onBackPressed();
                }
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View backdrop = LayoutInflater.from(context).inflate(R.layout.dialog_albums, null);
        View sheetRoot = backdrop.findViewById(R.id.sheet_root);
        dialog.setContentView(backdrop);

        int sheetMaxW = context.getResources().getDimensionPixelSize(R.dimen.sheet_max_width);
        boolean isTabletMode = sheetMaxW > 0;
        GlassEffectHelper.applySheetGloss(sheetRoot, 20f, !isTabletMode);
        if (isTabletMode) {
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) sheetRoot.getLayoutParams();
            slp.width = Math.min(sheetMaxW, context.getResources().getDisplayMetrics().widthPixels
                    - Math.round(32f * context.getResources().getDisplayMetrics().density));
            slp.gravity = Gravity.CENTER;
            sheetRoot.setLayoutParams(slp);
        }

        Window w = dialog.getWindow();
        if (w != null) {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (privacyScreenEnabled) {
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                w.setNavigationBarContrastEnforced(false);
                w.setStatusBarContrastEnforced(false);
            }
            w.setDimAmount(0.56f);
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        final int baseBottom = sheetRoot.getPaddingBottom();
        final int baseLeft = sheetRoot.getPaddingLeft();
        final int baseTop = sheetRoot.getPaddingTop();
        final int baseRight = sheetRoot.getPaddingRight();
        if (!isTabletMode) {
            ViewCompat.setOnApplyWindowInsetsListener(sheetRoot, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(
                        baseLeft + bars.left,
                        baseTop,
                        baseRight + bars.right,
                        baseBottom + bars.bottom);
                return insets;
            });
        }

        Controller controller = new Controller(
                dialog,
                context,
                sheetRoot,
                isTabletMode,
                activeWorkspace,
                activeDocType,
                buckets,
                activeBucketId,
                activeSortMode,
                sortFoldersBySize,
                hasAccess,
                listener);
        holder[0] = controller;

        backdrop.setOnClickListener(v -> controller.dismissAnimated());
        final OnBackInvokedCallback predictiveBackCallback;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            predictiveBackCallback = controller::dismissAnimated;
            dialog.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    predictiveBackCallback);
        } else {
            predictiveBackCallback = null;
        }
        dialog.setOnDismissListener(d -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && predictiveBackCallback != null) {
                dialog.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(predictiveBackCallback);
            }
            if (listener != null) {
                listener.onSheetDismissed();
            }
        });

        if (isTabletMode) {
            sheetRoot.setScaleX(0.93f);
            sheetRoot.setScaleY(0.93f);
            sheetRoot.setAlpha(0f);
            sheetRoot.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        } else {
            sheetRoot.setTranslationY(280f);
            sheetRoot.setAlpha(0.6f);
            sheetRoot.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(230L)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }

        View devCredit = sheetRoot.findViewById(R.id.sheet_dev_credit);
        devCredit.setAlpha(0f);
        devCredit.setTranslationY(12f);
        devCredit.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(100L)
                .setDuration(220L)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.workspace_segmented_bar), 0);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.doc_type_scroll), 1);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.sort_scroll), 2);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.album_recycler), 3);

        dialog.show();
        return controller;
    }

    private interface WorkspaceClick {
        void onPick(WorkspaceMode mode);
    }

    private interface DocTypeClick {
        void onPick(SwipeSession.DocTypeFilter filter);
    }

    private interface BucketClick {
        void onClick(AlbumBucket bucket);
    }

    private interface SortClick {
        void onPick(SwipeSession.SortMode mode);
    }

    private static int workspaceIndex(WorkspaceMode mode) {
        if (mode == WorkspaceMode.VIDEOS) return 1;
        if (mode == WorkspaceMode.DOCUMENTS) return 2;
        return 0;
    }

    private static void styleWorkspaceTab(
            View tab, ImageView icon, TextView label, boolean selected, int accentColor, int mutedColor) {
        tab.setBackgroundResource(0);
        icon.setColorFilter(selected ? accentColor : mutedColor);
        label.setTextColor(selected ? Color.WHITE : mutedColor);
    }

    private static int resolveWorkspaceAccent(Context context, WorkspaceMode mode) {
        if (mode == WorkspaceMode.VIDEOS) return context.getColor(R.color.accent_cyan);
        if (mode == WorkspaceMode.DOCUMENTS) return context.getColor(R.color.accent_amber);
        return context.getColor(R.color.accent_violet);
    }

    private static void styleChip(
            TextView chip, boolean selected, int accentColor, int normalColor, int iconRes) {
        GlassEffectHelper.attachMorphingPress(chip, 10f, 8f);
        GlassEffectHelper.applyTonalChip(chip, selected, accentColor);
        int inkColor = selected ? accentColor : normalColor;
        chip.setTextColor(inkColor);
        if (iconRes != 0) {
            float density = chip.getResources().getDisplayMetrics().density;
            Drawable icon = chip.getContext().getDrawable(iconRes);
            if (icon != null) {
                Drawable wrapped = icon.mutate();
                int sizePx = Math.round(14f * density);
                wrapped.setBounds(0, 0, sizePx, sizePx);
                wrapped.setTint(inkColor);
                chip.setCompoundDrawablesRelative(wrapped, null, null, null);
                chip.setCompoundDrawablePadding(Math.round(5f * density));
            }
        } else {
            chip.setCompoundDrawablesRelative(null, null, null, null);
        }
    }

    private static final class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.Holder> {
        private final Context context;
        private WorkspaceMode workspace;
        private final List<AlbumBucket> buckets = new ArrayList<>();
        private String activeBucketId;
        private boolean sortBySize;
        private boolean hasAccess;
        private boolean isLoading;
        private final BucketClick onClick;
        private final Runnable onRequestAccess;
        private int accent;
        private final int textPrimary;
        private final int textSecondary;
        private long maxFolderBytes = 1L;

        FolderAdapter(
                Context context,
                WorkspaceMode workspace,
                List<AlbumBucket> initialBuckets,
                String activeBucketId,
                boolean sortBySize,
                boolean hasAccess,
                boolean isLoading,
                BucketClick onClick,
                Runnable onRequestAccess) {
            this.context = context;
            this.onClick = onClick;
            this.onRequestAccess = onRequestAccess;
            this.textPrimary = context.getColor(R.color.text_primary);
            this.textSecondary = context.getColor(R.color.text_secondary);
            applyData(workspace, initialBuckets, activeBucketId, sortBySize, hasAccess, isLoading);
        }

        void update(
                WorkspaceMode nextWorkspace,
                List<AlbumBucket> nextBuckets,
                String nextBucketId,
                boolean nextSortBySize,
                boolean nextHasAccess,
                boolean nextLoading) {
            applyData(nextWorkspace, nextBuckets, nextBucketId, nextSortBySize, nextHasAccess, nextLoading);
            notifyDataSetChanged();
        }

        void setSortBySize(boolean nextSortBySize) {
            this.sortBySize = nextSortBySize;
            sortFolderBuckets();
            notifyDataSetChanged();
        }

        void setSelectedBucketId(String bucketId) {
            this.activeBucketId = bucketId != null ? bucketId : AlbumBucket.ALL_ID;
            notifyDataSetChanged();
        }

        int positionOfBucket(String bucketId) {
            if (isLoading || !hasAccess || bucketId == null) {
                return -1;
            }
            for (int i = 0; i < buckets.size(); i++) {
                if (bucketId.equals(buckets.get(i).id)) {
                    return i;
                }
            }
            return -1;
        }

        private void applyData(
                WorkspaceMode nextWorkspace,
                List<AlbumBucket> nextBuckets,
                String nextBucketId,
                boolean nextSortBySize,
                boolean nextHasAccess,
                boolean nextLoading) {
            this.workspace = nextWorkspace != null ? nextWorkspace : WorkspaceMode.IMAGES;
            this.activeBucketId = nextBucketId != null ? nextBucketId : AlbumBucket.ALL_ID;
            this.sortBySize = nextSortBySize;
            this.hasAccess = nextHasAccess;
            this.isLoading = nextLoading;
            this.accent = resolveWorkspaceAccent(context, this.workspace);
            this.buckets.clear();
            if (nextBuckets != null) {
                this.buckets.addAll(nextBuckets);
                sortFolderBuckets();
            }
            long maxNonAll = 0L;
            long maxAny = 0L;
            for (AlbumBucket b : this.buckets) {
                if (b.unreviewedBytes > maxAny) maxAny = b.unreviewedBytes;
                if (!b.isAll() && b.unreviewedBytes > maxNonAll) maxNonAll = b.unreviewedBytes;
            }
            this.maxFolderBytes = Math.max(1L, maxNonAll > 0L ? maxNonAll : maxAny);
        }

        private void sortFolderBuckets() {
            this.buckets.sort((a, b) -> {
                if (a.isAll() != b.isAll()) {
                    return a.isAll() ? -1 : 1;
                }
                if (sortBySize) {
                    int byBytes = Long.compare(b.unreviewedBytes, a.unreviewedBytes);
                    return byBytes != 0 ? byBytes : Integer.compare(b.unreviewedCount, a.unreviewedCount);
                }
                int byCount = Integer.compare(b.unreviewedCount, a.unreviewedCount);
                return byCount != 0 ? byCount : Long.compare(b.unreviewedBytes, a.unreviewedBytes);
            });
        }

        @Override
        public int getItemCount() {
            if (isLoading || !hasAccess) {
                return 1;
            }
            return buckets.size();
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(context).inflate(R.layout.item_album, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(Holder holder, int position) {
            if (isLoading) {
                bindStatusRow(
                        holder,
                        context.getString(R.string.album_picker_loading_folders),
                        context.getString(R.string.album_picker_loading_subtitle),
                        null,
                        false,
                        null);
                return;
            }
            if (!hasAccess) {
                bindStatusRow(
                        holder,
                        context.getString(R.string.album_picker_access_title),
                        context.getString(R.string.album_picker_access_subtitle),
                        context.getString(R.string.album_picker_allow_chip),
                        true,
                        v -> {
                            if (onRequestAccess != null) {
                                onRequestAccess.run();
                            }
                        });
                return;
            }

            AlbumBucket bucket = buckets.get(position);
            boolean selected = bucket.id.equals(activeBucketId);

            GlassEffectHelper.applyTonalFolderRow(holder.rowContainer, selected, accent);
            int boxColor = (selected || bucket.isAll())
                    ? accent
                    : context.getColor(R.color.accent_amber);
            applyIconBadge(holder, boxColor, (selected || bucket.isAll()) ? 38 : 26);

            int allIcon = R.drawable.ic_photo_empty;
            if (workspace == WorkspaceMode.VIDEOS) allIcon = R.drawable.ic_video;
            else if (workspace == WorkspaceMode.DOCUMENTS) allIcon = R.drawable.ic_document;
            holder.icon.setImageResource(bucket.isAll() ? allIcon : R.drawable.ic_folder);
            holder.icon.setColorFilter(boxColor);

            holder.name.setText(bucket.name);
            holder.name.setTextColor(selected ? Color.WHITE : textPrimary);

            if (bucket.unreviewedCount > 0) {
                holder.subtitle.setText(FormatUtils.formatBytes(bucket.unreviewedBytes)
                        + " · " + bucket.totalCount + " total");
            } else {
                holder.subtitle.setText("All reviewed · " + bucket.totalCount + " total");
            }

            holder.count.setVisibility(View.VISIBLE);
            holder.count.setText(bucket.unreviewedCount + " left");
            holder.count.setTextColor(selected ? accent : textSecondary);
            holder.check.setColorFilter(accent);
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);

            if (bucket.unreviewedBytes > 0L) {
                float frac = bucket.isAll()
                        ? 1f
                        : Math.max(0.06f, Math.min(1f, (float) ((double) bucket.unreviewedBytes / (double) maxFolderBytes)));
                holder.heatTrack.setVisibility(View.VISIBLE);
                holder.heatFill.setPivotX(0f);
                holder.heatFill.setScaleX(frac);
                GradientDrawable fillBg = new GradientDrawable();
                fillBg.setCornerRadius(2f * context.getResources().getDisplayMetrics().density);
                fillBg.setColor(accent);
                holder.heatFill.setBackground(fillBg);
            } else {
                holder.heatTrack.setVisibility(View.GONE);
            }

            holder.itemView.setClickable(true);
            holder.itemView.setEnabled(true);
            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < buckets.size() && onClick != null) {
                    onClick.onClick(buckets.get(pos));
                }
            });
        }

        private void bindStatusRow(
                Holder holder,
                String title,
                String subtitle,
                String pillText,
                boolean clickable,
                View.OnClickListener clickListener) {
            GlassEffectHelper.applyTonalFolderRow(holder.rowContainer, false, accent);
            applyIconBadge(holder, accent, 32);
            holder.icon.setImageResource(R.drawable.ic_folder);
            holder.icon.setColorFilter(accent);
            holder.name.setText(title);
            holder.name.setTextColor(textPrimary);
            holder.subtitle.setText(subtitle);
            holder.check.setVisibility(View.GONE);
            holder.heatTrack.setVisibility(View.GONE);
            if (pillText != null) {
                holder.count.setVisibility(View.VISIBLE);
                holder.count.setText(pillText);
                holder.count.setTextColor(accent);
            } else {
                holder.count.setVisibility(View.GONE);
            }
            holder.itemView.setClickable(clickable);
            holder.itemView.setEnabled(clickable);
            holder.itemView.setOnClickListener(clickListener);
        }

        private void applyIconBadge(Holder holder, int tintColor, int alpha) {
            GradientDrawable iconBadge = new GradientDrawable();
            iconBadge.setCornerRadius(12f * context.getResources().getDisplayMetrics().density);
            iconBadge.setColor(Color.argb(
                    alpha, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)));
            holder.iconBox.setBackground(iconBadge);
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final View rowContainer;
            final View iconBox;
            final ImageView icon;
            final TextView name;
            final TextView subtitle;
            final TextView count;
            final ImageView check;
            final View heatTrack;
            final View heatFill;

            Holder(View itemView) {
                super(itemView);
                rowContainer = itemView.findViewById(R.id.album_row_container);
                iconBox = itemView.findViewById(R.id.album_icon_box);
                icon = itemView.findViewById(R.id.album_icon);
                name = itemView.findViewById(R.id.album_name);
                subtitle = itemView.findViewById(R.id.album_subtitle);
                count = itemView.findViewById(R.id.album_count);
                check = itemView.findViewById(R.id.album_check);
                heatTrack = itemView.findViewById(R.id.album_heat_track);
                heatFill = itemView.findViewById(R.id.album_heat_fill);
                GradientDrawable trackBg = new GradientDrawable();
                trackBg.setCornerRadius(2f * itemView.getResources().getDisplayMetrics().density);
                trackBg.setColor(Color.argb(30, 255, 255, 255));
                heatTrack.setBackground(trackBg);
                GlassEffectHelper.attachLiquidPress(rowContainer);
            }
        }
    }
}
