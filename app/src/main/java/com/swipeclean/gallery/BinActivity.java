package com.swipeclean.gallery;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.data.SwipeStateStore;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.ui.BinAdapter;
import com.swipeclean.gallery.ui.GlassEffectHelper;
import com.swipeclean.gallery.util.FormatUtils;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Displays all right-swiped Photos, Videos, or Documents safely queued in that workspace's Bin.
 */
public final class BinActivity extends Activity implements BinAdapter.Listener {
    public static final String EXTRA_WORKSPACE_MODE = "workspace_mode";
    private static final int REQ_BATCH_DELETE = 2001;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<PhotoItem> binItems = new ArrayList<>();

    private WorkspaceMode workspaceMode = WorkspaceMode.IMAGES;
    private SwipeStateStore store;
    private BinAdapter adapter;
    private MediaRepository.BatchDeleteRunner deleteRunner;
    private GridLayoutManager gridLayoutManager;

    private View binRoot;
    private View binTopOverlay;
    private View binTopBar;
    private View binSummaryCard;
    private RecyclerView recyclerView;
    private View emptyView;
    private View bottomBar;
    private TextView txtBinTitle;
    private TextView txtSubtitle;
    private TextView txtSummaryHero;
    private TextView txtSummaryHeadline;
    private TextView txtLifetimeFreed;
    private TextView btnRestoreAll;
    private TextView btnEmptyBin;

    private int sysBarLeft = 0;
    private int sysBarRight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_bin);

        String wsExtra = getIntent().getStringExtra(EXTRA_WORKSPACE_MODE);
        if (wsExtra != null) {
            try {
                workspaceMode = WorkspaceMode.valueOf(wsExtra);
            } catch (IllegalArgumentException ignored) {
            }
        }

        store = new SwipeStateStore(this);
        SafeSecurityHelper.applyPrivacyFlag(this, store.isPrivacyScreenEnabled());
        bindViews();
        applyTitleForWorkspace();
        applyInsets();
        setupRecycler();
        applyResponsiveDimensions();
        setupActions();
        loadBinItems();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (gridLayoutManager != null) {
            gridLayoutManager.setSpanCount(resolveSpanCount());
        }
        applyResponsiveDimensions();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }

    private void bindViews() {
        binRoot = findViewById(R.id.bin_root);
        binTopOverlay = findViewById(R.id.bin_top_overlay);
        binTopBar = findViewById(R.id.bin_top_bar);
        binSummaryCard = findViewById(R.id.bin_summary_card);
        recyclerView = findViewById(R.id.bin_recycler);
        emptyView = findViewById(R.id.bin_empty_view);
        bottomBar = findViewById(R.id.bin_bottom_bar);
        txtBinTitle = findViewById(R.id.txt_bin_title);
        txtSubtitle = findViewById(R.id.txt_bin_subtitle);
        txtSummaryHero = findViewById(R.id.txt_bin_summary_hero);
        txtSummaryHeadline = findViewById(R.id.txt_bin_summary_headline);
        txtLifetimeFreed = findViewById(R.id.txt_bin_lifetime_freed);
        btnRestoreAll = findViewById(R.id.btn_restore_all);
        btnEmptyBin = findViewById(R.id.btn_empty_bin);
        View btnBinBack = findViewById(R.id.btn_bin_back);
        GlassEffectHelper.attachMorphingPress(btnBinBack, 12f, 9f);
        GlassEffectHelper.attachMorphingPress(btnRestoreAll, 12f, 9f);
        GlassEffectHelper.attachMorphingPress(btnEmptyBin, 12f, 9f);
        GlassEffectHelper.applyDarkGloss(btnBinBack, 12f, Color.WHITE, true);
        GlassEffectHelper.applyTintedDarkGloss(btnRestoreAll, 12f, getColor(R.color.keep_emerald), true);
        binSummaryCard.setBackgroundResource(R.drawable.bg_bin_summary);
        GlassEffectHelper.applyGemCtaGloss(btnEmptyBin, 12f, getColor(R.color.delete_coral));

        View.OnLayoutChangeListener padUpdater = (v, l, t, r, b, ol, ot, or, ob) -> syncRecyclerOverlayPadding();
        binTopOverlay.addOnLayoutChangeListener(padUpdater);
        bottomBar.addOnLayoutChangeListener(padUpdater);
    }

    private void syncRecyclerOverlayPadding() {
        int hPad = Math.round(9f * getResources().getDisplayMetrics().density);
        int topPad = Math.max(hPad, binTopOverlay.getHeight());
        int botPad = Math.max(hPad, bottomBar.getHeight());
        if (recyclerView.getPaddingTop() != topPad || recyclerView.getPaddingBottom() != botPad) {
            recyclerView.setPadding(
                    hPad + sysBarLeft,
                    topPad,
                    hPad + sysBarRight,
                    botPad);
        }
    }

    private void applyTitleForWorkspace() {
        if (workspaceMode == WorkspaceMode.VIDEOS) {
            txtBinTitle.setText(R.string.bin_videos_title);
        } else if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            txtBinTitle.setText(R.string.bin_docs_title);
        } else {
            txtBinTitle.setText(R.string.bin_title);
        }
    }

    private void applyInsets() {
        final int topBaseLeft = binTopBar.getPaddingLeft();
        final int topBaseTop = binTopBar.getPaddingTop();
        final int topBaseRight = binTopBar.getPaddingRight();
        final int topBaseBottom = binTopBar.getPaddingBottom();

        final int botBaseLeft = bottomBar.getPaddingLeft();
        final int botBaseTop = bottomBar.getPaddingTop();
        final int botBaseRight = bottomBar.getPaddingRight();
        final int botBaseBottom = bottomBar.getPaddingBottom();

        final int emptyBaseBottom = emptyView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(binRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            sysBarLeft = bars.left;
            sysBarRight = bars.right;
            binTopBar.setPadding(
                    topBaseLeft + bars.left,
                    topBaseTop + bars.top,
                    topBaseRight + bars.right,
                    topBaseBottom);
            bottomBar.setPadding(
                    botBaseLeft + bars.left,
                    botBaseTop,
                    botBaseRight + bars.right,
                    botBaseBottom + bars.bottom);
            emptyView.setPadding(
                    emptyView.getPaddingLeft(),
                    emptyView.getPaddingTop(),
                    emptyView.getPaddingRight(),
                    emptyBaseBottom + bars.bottom);
            binTopOverlay.post(this::syncRecyclerOverlayPadding);
            return insets;
        });
    }

    private int resolveSpanCount() {
        int resSpan = getResources().getInteger(R.integer.bin_grid_columns);
        int widthDp = getResources().getConfiguration().screenWidthDp;
        if (widthDp >= 840) {
            return Math.max(resSpan, 5);
        }
        if (widthDp >= 600) {
            return Math.max(resSpan, 4);
        }
        return resSpan;
    }

    private void setupRecycler() {
        int spanCount = resolveSpanCount();
        int thumbEdgePx = Math.max(280, getResources().getDisplayMetrics().widthPixels / spanCount);
        adapter = new BinAdapter(this, thumbEdgePx);
        gridLayoutManager = new GridLayoutManager(this, spanCount);
        recyclerView.setLayoutManager(gridLayoutManager);
        recyclerView.setAdapter(adapter);
    }

    private void applyResponsiveDimensions() {
        int maxBinW = getResources().getDimensionPixelSize(R.dimen.bin_max_width);
        int hMargin = Math.round(16f * getResources().getDisplayMetrics().density);
        GlassEffectHelper.applyResponsiveMaxWidth(binSummaryCard, maxBinW, hMargin);
        GlassEffectHelper.applyResponsiveMaxWidth(recyclerView, maxBinW, 0);
        GlassEffectHelper.applyResponsiveMaxWidth(btnEmptyBin, maxBinW, hMargin);
    }

    private void setupActions() {
        findViewById(R.id.btn_bin_back).setOnClickListener(v -> finish());

        btnRestoreAll.setOnClickListener(v -> {
            if (binItems.isEmpty()) return;
            int count = binItems.size();
            binItems.clear();
            store.saveSessionState(workspaceMode, new ArrayList<>(), store.getKeptIds(workspaceMode));
            adapter.submitList(binItems);
            updateUiState();
            Toast.makeText(this, getString(R.string.restored_all_toast, count), Toast.LENGTH_SHORT).show();
        });

        deleteRunner = new MediaRepository.BatchDeleteRunner(
                this,
                workspaceMode,
                REQ_BATCH_DELETE,
                new MediaRepository.BatchDeleteRunner.Callback() {
                    @Override
                    public void onCompleted(List<Long> deletedIds, boolean cancelled) {
                        btnEmptyBin.setEnabled(true);
                        handleDeletedItems(deletedIds, cancelled);
                    }

                    @Override
                    public void onError(String message) {
                        btnEmptyBin.setEnabled(true);
                        Toast.makeText(BinActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });

        btnEmptyBin.setOnClickListener(v -> {
            if (binItems.isEmpty()) return;
            confirmAndDeleteBinItems();
        });
    }

    private void confirmAndDeleteBinItems() {
        int count = binItems.size();
        if (count == 0) return;

        long totalBytes = 0L;
        for (PhotoItem item : binItems) {
            totalBytes += item.sizeBytes;
        }
        String bytesStr = FormatUtils.formatBytes(totalBytes);
        String noun = workspaceNoun(count);

        Dialog dialog = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View backdrop = LayoutInflater.from(this).inflate(R.layout.dialog_confirm_delete, null);
        View card = backdrop.findViewById(R.id.confirm_card);
        dialog.setContentView(backdrop);

        int sheetMaxW = getResources().getDimensionPixelSize(R.dimen.sheet_max_width);
        boolean isTabletMode = sheetMaxW > 0;
        float density = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        if (isTabletMode) {
            FrameLayout.LayoutParams clp = (FrameLayout.LayoutParams) card.getLayoutParams();
            clp.width = Math.min(Math.round(420f * density), screenW - Math.round(48f * density));
            clp.gravity = Gravity.CENTER;
            card.setLayoutParams(clp);
        }

        Window w = dialog.getWindow();
        if (w != null) {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                w.setNavigationBarContrastEnforced(false);
                w.setStatusBarContrastEnforced(false);
            }
            w.setDimAmount(0.55f);
            w.setGravity(isTabletMode ? Gravity.CENTER : Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            if (store.isPrivacyScreenEnabled()) {
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        }

        TextView txtTitle = backdrop.findViewById(R.id.txt_confirm_title);
        TextView txtMessage = backdrop.findViewById(R.id.txt_confirm_message);
        TextView btnDelete = backdrop.findViewById(R.id.btn_confirm_delete);
        TextView btnCancel = backdrop.findViewById(R.id.btn_confirm_cancel);

        txtTitle.setText(getString(R.string.doc_delete_confirm_title, count, noun));
        txtMessage.setText(workspaceMode == WorkspaceMode.DOCUMENTS
                ? getString(R.string.doc_delete_confirm_message, bytesStr)
                : getString(R.string.media_delete_confirm_message, count, noun, bytesStr));

        GlassEffectHelper.attachMorphingPress(btnDelete, 12f, 9f);
        GlassEffectHelper.attachMorphingPress(btnCancel, 12f, 9f);
        GlassEffectHelper.applySheetGloss(card, 20f, !isTabletMode);
        GlassEffectHelper.applyGemCtaGloss(btnDelete, 12f, getColor(R.color.delete_coral));
        GlassEffectHelper.applyDarkGloss(btnCancel, 12f, Color.WHITE, true);

        if (!isTabletMode) {
            final int cardPadBottom = card.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(card, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), cardPadBottom + bars.bottom);
                return insets;
            });
        }

        dialog.setOnCancelListener(d ->
                Toast.makeText(this, R.string.delete_cancelled_toast, Toast.LENGTH_SHORT).show());

        backdrop.setOnClickListener(v -> dialog.cancel());
        btnCancel.setOnClickListener(v -> dialog.cancel());

        btnDelete.setOnClickListener(v -> {
            dialog.dismiss();
            executePermanentDelete();
        });

        dialog.show();
        if (isTabletMode) {
            card.setScaleX(0.92f);
            card.setScaleY(0.92f);
            card.setAlpha(0f);
            card.animate()
                    .alpha(1f)
                    .setDuration(190L)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
            GlassEffectHelper.animateSpringScale(card, 1f, 0.78f, 440f);
        } else {
            card.setTranslationY(240f);
            card.setAlpha(0.6f);
            card.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }
    }

    private void executePermanentDelete() {
        if (binItems.isEmpty()) return;
        btnEmptyBin.setEnabled(false);

        if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            final List<PhotoItem> copy = new ArrayList<>(binItems);
            ioExecutor.execute(() -> {
                List<Long> deletedIds = MediaRepository.deleteDocumentsBlocking(this, copy);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    btnEmptyBin.setEnabled(true);
                    handleDeletedItems(deletedIds, false);
                });
            });
            return;
        }

        List<Long> ids = new ArrayList<>(binItems.size());
        for (PhotoItem item : binItems) {
            ids.add(item.id);
        }
        deleteRunner.start(ids);
    }

    private void handleDeletedItems(List<Long> deletedIds, boolean cancelled) {
        if (!deletedIds.isEmpty()) {
            Set<Long> deletedSet = new HashSet<>(deletedIds);
            List<Long> remainingBinIds = new ArrayList<>();
            for (Long id : store.getBinIds(workspaceMode)) {
                if (!deletedSet.contains(id)) {
                    remainingBinIds.add(id);
                }
            }
            Set<Long> kept = store.getKeptIds(workspaceMode);
            kept.removeAll(deletedSet);
            store.saveSessionState(workspaceMode, remainingBinIds, kept);

            for (Long id : deletedIds) {
                PhotoBitmapLoader.getInstance().evictItem(workspaceMode, id);
            }
            long freedBytes = 0L;
            for (PhotoItem item : binItems) {
                if (deletedSet.contains(item.id)) {
                    freedBytes += item.sizeBytes;
                }
            }
            store.recordPermanentDeletion(freedBytes, deletedIds.size());
            binItems.removeIf(item -> deletedSet.contains(item.id));
            adapter.submitList(binItems);
            updateUiState();

            Toast.makeText(
                    BinActivity.this,
                    getString(R.string.deleted_toast, deletedIds.size()),
                    Toast.LENGTH_SHORT).show();
        } else if (cancelled) {
            Toast.makeText(
                    BinActivity.this,
                    R.string.delete_cancelled_toast,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void loadBinItems() {
        ioExecutor.execute(() -> {
            List<Long> binIds = store.getBinIds(workspaceMode);
            List<PhotoItem> all = MediaRepository.loadWorkspaceItems(
                    this, workspaceMode, store.getDocTreeUris());
            Map<Long, PhotoItem> map = new HashMap<>(all.size());
            for (PhotoItem item : all) {
                map.put(item.id, item);
            }

            List<PhotoItem> resolvedNewestFirst = new ArrayList<>();
            List<Long> validOrderedIds = new ArrayList<>();
            for (int i = binIds.size() - 1; i >= 0; i--) {
                long id = binIds.get(i);
                PhotoItem item = map.get(id);
                if (item != null) {
                    resolvedNewestFirst.add(item);
                }
            }
            for (Long id : binIds) {
                if (map.containsKey(id)) {
                    validOrderedIds.add(id);
                }
            }

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (validOrderedIds.size() != binIds.size()) {
                    store.saveSessionState(workspaceMode, validOrderedIds, store.getKeptIds(workspaceMode));
                }
                binItems.clear();
                binItems.addAll(resolvedNewestFirst);
                adapter.submitList(binItems);
                updateUiState();
                GlassEffectHelper.staggerSpringIn(binSummaryCard, 0);
                GlassEffectHelper.staggerSpringIn(recyclerView, 1);
                GlassEffectHelper.staggerSpringIn(bottomBar, 2);
                GlassEffectHelper.staggerSpringIn(emptyView, 0);
            });
        });
    }

    @Override
    public void onRestoreClicked(PhotoItem photo, int position) {
        if (photo == null) return;
        List<Long> updatedBin = store.getBinIds(workspaceMode);
        updatedBin.remove(photo.id);
        Set<Long> kept = store.getKeptIds(workspaceMode);
        kept.remove(photo.id);
        store.saveSessionState(workspaceMode, updatedBin, kept);

        binItems.remove(position);
        adapter.removeAt(position);
        updateUiState();
        Toast.makeText(this, R.string.restored_toast, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onPreviewRequested(PhotoItem photo) {
        if (photo == null) return;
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
        int idx = binItems.indexOf(photo);
        View anchor = idx >= 0 && gridLayoutManager != null ? gridLayoutManager.findViewByPosition(idx) : null;
        if (anchor == null) anchor = recyclerView;
        if (anchor != null && anchor.getWidth() > 0 && anchor.getHeight() > 0) {
            ActivityOptions opts = ActivityOptions.makeScaleUpAnimation(
                    anchor, 0, 0, anchor.getWidth(), anchor.getHeight());
            startActivity(intent, opts.toBundle());
        } else {
            startActivity(intent);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_BATCH_DELETE && deleteRunner != null) {
            deleteRunner.handleActivityResult(requestCode, resultCode);
        }
    }

    private void updateUiState() {
        int count = binItems.size();
        long totalBytes = 0L;
        for (PhotoItem item : binItems) {
            totalBytes += item.sizeBytes;
        }
        boolean isEmpty = count == 0;
        recyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        binSummaryCard.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        btnRestoreAll.setVisibility(isEmpty ? View.GONE : View.VISIBLE);

        if (isEmpty) {
            txtSubtitle.setText(R.string.bin_empty_title);
            long totalFreed = store.getTotalBytesFreed();
            int totalDeleted = store.getTotalItemsDeleted();
            if (txtLifetimeFreed != null) {
                if (totalFreed > 0L) {
                    txtLifetimeFreed.setText(getString(
                            R.string.lifetime_freed_stat,
                            FormatUtils.formatBytes(totalFreed),
                            totalDeleted));
                    GlassEffectHelper.applyTonalChip(
                            txtLifetimeFreed, true, getColor(R.color.keep_emerald));
                    txtLifetimeFreed.setVisibility(View.VISIBLE);
                } else {
                    txtLifetimeFreed.setVisibility(View.GONE);
                }
            }
        } else {
            String bytes = FormatUtils.formatBytes(totalBytes);
            txtSubtitle.setText(getString(R.string.bin_subtitle, count, bytes));
            String noun = workspaceNoun(count);
            txtSummaryHero.setText(bytes);
            txtSummaryHeadline.setText(count + " " + noun + " ready to free");
            btnEmptyBin.setText(getString(R.string.bin_empty_action, count) + " · " + bytes);
        }
    }

    private String workspaceNoun(int count) {
        if (workspaceMode == WorkspaceMode.VIDEOS) {
            return count == 1 ? "video" : "videos";
        }
        if (workspaceMode == WorkspaceMode.DOCUMENTS) {
            return count == 1 ? "document" : "documents";
        }
        return count == 1 ? "photo" : "photos";
    }
}
