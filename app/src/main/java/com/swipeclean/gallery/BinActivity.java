package com.swipeclean.gallery;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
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
import com.swipeclean.gallery.ui.BinAdapter;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Displays all right-swiped photos safely queued in the Bin.
 * Extends edge-to-edge behind both status and navigation bars with zero black gaps.
 */
public final class BinActivity extends Activity implements BinAdapter.Listener {
    private static final int REQ_BATCH_DELETE = 2001;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<PhotoItem> binItems = new ArrayList<>();

    private SwipeStateStore store;
    private BinAdapter adapter;
    private MediaRepository.BatchDeleteRunner deleteRunner;

    private View binRoot;
    private View binTopBar;
    private View binSummaryCard;
    private RecyclerView recyclerView;
    private View emptyView;
    private View bottomBar;
    private TextView txtSubtitle;
    private TextView txtSummaryHeadline;
    private TextView btnRestoreAll;
    private TextView btnEmptyBin;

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

        store = new SwipeStateStore(this);
        bindViews();
        applyInsets();
        setupRecycler();
        setupActions();
        loadBinPhotos();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }

    private void bindViews() {
        binRoot = findViewById(R.id.bin_root);
        binTopBar = findViewById(R.id.bin_top_bar);
        binSummaryCard = findViewById(R.id.bin_summary_card);
        recyclerView = findViewById(R.id.bin_recycler);
        emptyView = findViewById(R.id.bin_empty_view);
        bottomBar = findViewById(R.id.bin_bottom_bar);
        txtSubtitle = findViewById(R.id.txt_bin_subtitle);
        txtSummaryHeadline = findViewById(R.id.txt_bin_summary_headline);
        btnRestoreAll = findViewById(R.id.btn_restore_all);
        btnEmptyBin = findViewById(R.id.btn_empty_bin);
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
            // Keep bin_root free of bottom padding so bottomBar's surface fills behind the nav bar cleanly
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
            return insets;
        });
    }

    private void setupRecycler() {
        int spanCount = getResources().getConfiguration().screenWidthDp >= 600 ? 4 : 3;
        int thumbEdgePx = Math.max(280, getResources().getDisplayMetrics().widthPixels / spanCount);
        adapter = new BinAdapter(this, thumbEdgePx);
        recyclerView.setLayoutManager(new GridLayoutManager(this, spanCount));
        recyclerView.setAdapter(adapter);
    }

    private void setupActions() {
        findViewById(R.id.btn_bin_back).setOnClickListener(v -> finish());

        btnRestoreAll.setOnClickListener(v -> {
            if (binItems.isEmpty()) return;
            int count = binItems.size();
            binItems.clear();
            store.saveSessionState(new ArrayList<>(), store.getKeptIds());
            adapter.submitList(binItems);
            updateUiState();
            Toast.makeText(this, getString(R.string.restored_all_toast, count), Toast.LENGTH_SHORT).show();
        });

        deleteRunner = new MediaRepository.BatchDeleteRunner(
                this,
                REQ_BATCH_DELETE,
                new MediaRepository.BatchDeleteRunner.Callback() {
                    @Override
                    public void onCompleted(List<Long> deletedIds, boolean cancelled) {
                        btnEmptyBin.setEnabled(true);
                        if (!deletedIds.isEmpty()) {
                            java.util.Set<Long> deletedSet = new java.util.HashSet<>(deletedIds);
                            List<Long> remainingBinIds = new ArrayList<>();
                            for (Long id : store.getBinIds()) {
                                if (!deletedSet.contains(id)) {
                                    remainingBinIds.add(id);
                                }
                            }
                            java.util.Set<Long> kept = store.getKeptIds();
                            kept.removeAll(deletedSet);
                            store.saveSessionState(remainingBinIds, kept);

                            for (Long id : deletedIds) {
                                PhotoBitmapLoader.getInstance().evictPhoto(id);
                            }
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

                    @Override
                    public void onError(String message) {
                        btnEmptyBin.setEnabled(true);
                        Toast.makeText(BinActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });

        btnEmptyBin.setOnClickListener(v -> {
            if (binItems.isEmpty()) return;
            btnEmptyBin.setEnabled(false);
            List<Long> ids = new ArrayList<>(binItems.size());
            for (PhotoItem item : binItems) {
                ids.add(item.id);
            }
            deleteRunner.start(ids);
        });
    }

    private void loadBinPhotos() {
        ioExecutor.execute(() -> {
            List<Long> binIds = store.getBinIds();
            List<PhotoItem> all = MediaRepository.loadAllPhotos(this);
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
                if (validOrderedIds.size() != binIds.size()) {
                    store.saveSessionState(validOrderedIds, store.getKeptIds());
                }
                binItems.clear();
                binItems.addAll(resolvedNewestFirst);
                adapter.submitList(binItems);
                updateUiState();
            });
        });
    }

    @Override
    public void onRestoreClicked(PhotoItem photo, int position) {
        if (photo == null) return;
        List<Long> updatedBin = store.getBinIds();
        updatedBin.remove(photo.id);
        java.util.Set<Long> kept = store.getKeptIds();
        kept.remove(photo.id);
        store.saveSessionState(updatedBin, kept);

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
        startActivity(intent);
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
        } else {
            String bytes = FormatUtils.formatBytes(totalBytes);
            txtSubtitle.setText(getString(R.string.bin_subtitle, count, bytes));
            txtSummaryHeadline.setText(count + (count == 1 ? " photo" : " photos") + " · " + bytes + " ready to free");
            btnEmptyBin.setText(getString(R.string.bin_empty_action, count) + " · " + bytes);
        }
    }
}
