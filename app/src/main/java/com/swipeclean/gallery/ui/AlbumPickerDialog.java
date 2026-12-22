package com.swipeclean.gallery.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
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

import java.util.List;

/**
 * Liquid Glass sheet dialog for switching Homes (Photos | Videos | Documents),
 * choosing Document file type filters (All, PDF, Docs & Office, APKs, Archives, Text),
 * choosing workspace-tailored sort modes, and filtering folders.
 */
public final class AlbumPickerDialog {
    public interface Listener {
        void onWorkspaceSelected(WorkspaceMode workspace);
        void onDocTypeSelected(SwipeSession.DocTypeFilter docTypeFilter);
        void onAlbumSelected(AlbumBucket bucket);
        void onSortModeSelected(SwipeSession.SortMode sortMode);
        void onResetKeptRequested();
    }

    private AlbumPickerDialog() {}

    public static void show(
            Context context,
            View blurBackdropTarget,
            WorkspaceMode activeWorkspace,
            SwipeSession.DocTypeFilter activeDocType,
            List<AlbumBucket> buckets,
            String activeBucketId,
            SwipeSession.SortMode activeSortMode,
            Listener listener) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View backdrop = LayoutInflater.from(context).inflate(R.layout.dialog_albums, null);
        View sheetRoot = backdrop.findViewById(R.id.sheet_root);
        dialog.setContentView(backdrop);

        int sheetMaxW = context.getResources().getDimensionPixelSize(R.dimen.sheet_max_width);
        boolean isTabletMode = sheetMaxW > 0;
        GlassEffectHelper.applySheetGloss(sheetRoot, 32f, !isTabletMode);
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
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                w.setNavigationBarContrastEnforced(false);
                w.setStatusBarContrastEnforced(false);
            }
            w.setDimAmount(isTabletMode ? 0.48f : 0.44f);
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            GlassEffectHelper.enableWindowBlurIfSupported(w, 24);
        }

        GlassEffectHelper.animateBackdropBlur(blurBackdropTarget, true, 18f);
        dialog.setOnDismissListener(d -> GlassEffectHelper.animateBackdropBlur(blurBackdropTarget, false, 18f));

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

        backdrop.setOnClickListener(v -> dialog.dismiss());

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

        View resetBtn = sheetRoot.findViewById(R.id.btn_reset_kept);
        GlassEffectHelper.attachLiquidPress(resetBtn);
        GlassEffectHelper.applyDarkGloss(resetBtn, 17f, Color.WHITE, true);
        resetBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onResetKeptRequested();
            }
        });

        setupWorkspaceSwitcher(context, sheetRoot, activeWorkspace, ws -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onWorkspaceSelected(ws);
            }
        });

        setupDocTypeChips(context, sheetRoot, activeWorkspace, activeDocType, filter -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onDocTypeSelected(filter);
            }
        });

        setupSortChips(context, sheetRoot, activeWorkspace, activeSortMode, mode -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onSortModeSelected(mode);
            }
        });

        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.workspace_segmented_bar), 0);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.doc_type_scroll), 1);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.sort_scroll), 2);
        GlassEffectHelper.staggerSpringIn(sheetRoot.findViewById(R.id.album_recycler), 3);

        RecyclerView recycler = sheetRoot.findViewById(R.id.album_recycler);
        recycler.setLayoutManager(new LinearLayoutManager(context));

        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int estimatedItemPx = Math.round(68f * context.getResources().getDisplayMetrics().density);
        float maxFrac = activeWorkspace == WorkspaceMode.DOCUMENTS ? 0.30f : 0.38f;
        int maxListHeight = Math.round(screenHeight * maxFrac);
        int rowCount = Math.max(1, buckets.size());
        int desiredHeight = Math.min(maxListHeight, rowCount * estimatedItemPx);
        ViewGroup.LayoutParams lp = recycler.getLayoutParams();
        lp.height = desiredHeight;
        recycler.setLayoutParams(lp);

        recycler.setAdapter(new FolderAdapter(context, activeWorkspace, buckets, activeBucketId, bucket -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onAlbumSelected(bucket);
            }
        }));

        dialog.show();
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

    private static void setupWorkspaceSwitcher(
            Context context,
            View root,
            WorkspaceMode active,
            WorkspaceClick onPick) {
        View segBar = root.findViewById(R.id.workspace_segmented_bar);
        View thumb = root.findViewById(R.id.segment_thumb);
        View tabPhotos = root.findViewById(R.id.tab_workspace_photos);
        View tabVideos = root.findViewById(R.id.tab_workspace_videos);
        View tabDocs = root.findViewById(R.id.tab_workspace_docs);

        ImageView icPhotos = root.findViewById(R.id.ic_tab_photos);
        ImageView icVideos = root.findViewById(R.id.ic_tab_videos);
        ImageView icDocs = root.findViewById(R.id.ic_tab_docs);

        TextView txtPhotos = root.findViewById(R.id.txt_tab_photos);
        TextView txtVideos = root.findViewById(R.id.txt_tab_videos);
        TextView txtDocs = root.findViewById(R.id.txt_tab_docs);

        int muted = context.getColor(R.color.text_secondary);
        int emerald = context.getColor(R.color.keep_emerald);
        int cyan = context.getColor(R.color.accent_cyan);
        int amber = context.getColor(R.color.accent_amber);

        styleWorkspaceTab(tabPhotos, icPhotos, txtPhotos, active == WorkspaceMode.IMAGES, emerald, muted);
        styleWorkspaceTab(tabVideos, icVideos, txtVideos, active == WorkspaceMode.VIDEOS, cyan, muted);
        styleWorkspaceTab(tabDocs, icDocs, txtDocs, active == WorkspaceMode.DOCUMENTS, amber, muted);
        GlassEffectHelper.applyDarkGloss(segBar, 23f, Color.WHITE, false);
        GlassEffectHelper.applyDarkGloss(thumb, 19f, resolveWorkspaceAccent(context, active), false);

        final int[] slotWidth = new int[]{0};
        final boolean[] picking = new boolean[]{false};
        segBar.post(() -> {
            int usable = Math.max(90, segBar.getWidth() - segBar.getPaddingLeft() - segBar.getPaddingRight());
            slotWidth[0] = usable / 3;
            ViewGroup.LayoutParams lp = thumb.getLayoutParams();
            lp.width = slotWidth[0];
            thumb.setLayoutParams(lp);
            thumb.setTranslationX(workspaceIndex(active) * slotWidth[0]);
            thumb.setVisibility(View.VISIBLE);
        });

        GlassEffectHelper.attachLiquidPress(tabPhotos);
        GlassEffectHelper.attachLiquidPress(tabVideos);
        GlassEffectHelper.attachLiquidPress(tabDocs);

        WorkspaceClick selectAnimated = target -> {
            if (picking[0]) return;
            picking[0] = true;
            if (target == active || slotWidth[0] <= 0) {
                onPick.onPick(target);
                return;
            }
            styleWorkspaceTab(tabPhotos, icPhotos, txtPhotos, target == WorkspaceMode.IMAGES, emerald, muted);
            styleWorkspaceTab(tabVideos, icVideos, txtVideos, target == WorkspaceMode.VIDEOS, cyan, muted);
            styleWorkspaceTab(tabDocs, icDocs, txtDocs, target == WorkspaceMode.DOCUMENTS, amber, muted);
            GlassEffectHelper.animateSpringTranslationX(
                    thumb, workspaceIndex(target) * slotWidth[0], 0.78f, 520f);
            segBar.postDelayed(() -> onPick.onPick(target), 175L);
        };

        tabPhotos.setOnClickListener(v -> selectAnimated.onPick(WorkspaceMode.IMAGES));
        tabVideos.setOnClickListener(v -> selectAnimated.onPick(WorkspaceMode.VIDEOS));
        tabDocs.setOnClickListener(v -> selectAnimated.onPick(WorkspaceMode.DOCUMENTS));
    }

    private static void styleWorkspaceTab(
            View tab, ImageView icon, TextView label, boolean selected, int accentColor, int mutedColor) {
        tab.setBackgroundResource(0);
        icon.setColorFilter(selected ? accentColor : mutedColor);
        label.setTextColor(selected ? Color.WHITE : mutedColor);
    }

    private static void setupDocTypeChips(
            Context context,
            View root,
            WorkspaceMode workspace,
            SwipeSession.DocTypeFilter activeFilter,
            DocTypeClick onPick) {
        View label = root.findViewById(R.id.doc_type_section_label);
        View scroll = root.findViewById(R.id.doc_type_scroll);
        if (workspace != WorkspaceMode.DOCUMENTS) {
            label.setVisibility(View.GONE);
            scroll.setVisibility(View.GONE);
            return;
        }
        label.setVisibility(View.VISIBLE);
        scroll.setVisibility(View.VISIBLE);

        TextView chipAll = root.findViewById(R.id.chip_doc_all);
        TextView chipPdf = root.findViewById(R.id.chip_doc_pdf);
        TextView chipOffice = root.findViewById(R.id.chip_doc_office);
        TextView chipApk = root.findViewById(R.id.chip_doc_apk);
        TextView chipArchive = root.findViewById(R.id.chip_doc_archive);
        TextView chipText = root.findViewById(R.id.chip_doc_text);

        int amber = context.getColor(R.color.accent_amber);
        int secondary = context.getColor(R.color.text_secondary);

        styleChip(chipAll, activeFilter == SwipeSession.DocTypeFilter.ALL, amber, secondary, 0);
        styleChip(chipPdf, activeFilter == SwipeSession.DocTypeFilter.PDF, amber, secondary, R.drawable.ic_document);
        styleChip(chipOffice, activeFilter == SwipeSession.DocTypeFilter.OFFICE, amber, secondary, R.drawable.ic_doc_word);
        styleChip(chipApk, activeFilter == SwipeSession.DocTypeFilter.APK, amber, secondary, R.drawable.ic_doc_apk);
        styleChip(chipArchive, activeFilter == SwipeSession.DocTypeFilter.ARCHIVE, amber, secondary, R.drawable.ic_doc_archive);
        styleChip(chipText, activeFilter == SwipeSession.DocTypeFilter.TEXT, amber, secondary, R.drawable.ic_doc_text);

        chipAll.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.ALL));
        chipPdf.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.PDF));
        chipOffice.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.OFFICE));
        chipApk.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.APK));
        chipArchive.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.ARCHIVE));
        chipText.setOnClickListener(v -> onPick.onPick(SwipeSession.DocTypeFilter.TEXT));
    }

    private static void setupSortChips(
            Context context,
            View root,
            WorkspaceMode workspace,
            SwipeSession.SortMode activeMode,
            SortClick onClick) {
        TextView chipNewest = root.findViewById(R.id.chip_sort_newest);
        TextView chipOldest = root.findViewById(R.id.chip_sort_oldest);
        TextView chipLargest = root.findViewById(R.id.chip_sort_largest);
        TextView chipBlurry = root.findViewById(R.id.chip_sort_blurry);
        TextView chipLongest = root.findViewById(R.id.chip_sort_longest);
        TextView chipShortClips = root.findViewById(R.id.chip_sort_short_clips);
        TextView chipOldApks = root.findViewById(R.id.chip_sort_old_apks);
        TextView chipDuplicates = root.findViewById(R.id.chip_sort_duplicates);

        chipBlurry.setVisibility(workspace == WorkspaceMode.IMAGES ? View.VISIBLE : View.GONE);
        chipLongest.setVisibility(workspace == WorkspaceMode.VIDEOS ? View.VISIBLE : View.GONE);
        chipShortClips.setVisibility(workspace == WorkspaceMode.VIDEOS ? View.VISIBLE : View.GONE);
        chipOldApks.setVisibility(workspace == WorkspaceMode.DOCUMENTS ? View.VISIBLE : View.GONE);

        int accentColor = resolveWorkspaceAccent(context, workspace);
        int secondary = context.getColor(R.color.text_secondary);

        styleChip(chipNewest, activeMode == SwipeSession.SortMode.NEWEST, accentColor, secondary, 0);
        styleChip(chipOldest, activeMode == SwipeSession.SortMode.OLDEST, accentColor, secondary, 0);
        styleChip(chipLargest, activeMode == SwipeSession.SortMode.LARGEST, accentColor, secondary, 0);
        styleChip(chipBlurry, activeMode == SwipeSession.SortMode.BLURRY_FIRST, accentColor, secondary, R.drawable.ic_blur);
        styleChip(chipLongest, activeMode == SwipeSession.SortMode.LONGEST, accentColor, secondary, R.drawable.ic_play);
        styleChip(chipShortClips, activeMode == SwipeSession.SortMode.SHORT_CLIPS, accentColor, secondary, R.drawable.ic_play);
        styleChip(chipOldApks, activeMode == SwipeSession.SortMode.OLD_APKS, accentColor, secondary, R.drawable.ic_doc_apk);
        styleChip(chipDuplicates, activeMode == SwipeSession.SortMode.DUPLICATES, accentColor, secondary, R.drawable.ic_compare);

        chipNewest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.NEWEST));
        chipOldest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.OLDEST));
        chipLargest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.LARGEST));
        chipBlurry.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.BLURRY_FIRST));
        chipLongest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.LONGEST));
        chipShortClips.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.SHORT_CLIPS));
        chipOldApks.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.OLD_APKS));
        chipDuplicates.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.DUPLICATES));
    }

    private static int resolveWorkspaceAccent(Context context, WorkspaceMode mode) {
        if (mode == WorkspaceMode.VIDEOS) return context.getColor(R.color.accent_cyan);
        if (mode == WorkspaceMode.DOCUMENTS) return context.getColor(R.color.accent_amber);
        return context.getColor(R.color.keep_emerald);
    }

    private static void styleChip(
            TextView chip, boolean selected, int accentColor, int normalColor, int iconRes) {
        GlassEffectHelper.attachLiquidPress(chip);
        if (selected) {
            float density = chip.getResources().getDisplayMetrics().density;
            chip.setBackground(GlassEffectHelper.createTintedGlassBackground(density, accentColor, 19f));
            chip.setTextColor(Color.WHITE);
        } else {
            GlassEffectHelper.applyDarkGloss(chip, 19f, Color.WHITE, true);
            chip.setTextColor(normalColor);
        }
        if (iconRes != 0) {
            float density = chip.getResources().getDisplayMetrics().density;
            Drawable icon = chip.getContext().getDrawable(iconRes);
            if (icon != null) {
                Drawable wrapped = icon.mutate();
                int sizePx = Math.round(14f * density);
                wrapped.setBounds(0, 0, sizePx, sizePx);
                wrapped.setTint(selected ? Color.WHITE : normalColor);
                chip.setCompoundDrawablesRelative(wrapped, null, null, null);
                chip.setCompoundDrawablePadding(Math.round(5f * density));
            }
        } else {
            chip.setCompoundDrawablesRelative(null, null, null, null);
        }
    }

    private static final class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.Holder> {
        private final Context context;
        private final WorkspaceMode workspace;
        private final List<AlbumBucket> buckets;
        private final String activeBucketId;
        private final BucketClick onClick;
        private final int accent;
        private final int textPrimary;
        private final int textSecondary;
        private final long maxFolderBytes;

        FolderAdapter(
                Context context,
                WorkspaceMode workspace,
                List<AlbumBucket> buckets,
                String activeBucketId,
                BucketClick onClick) {
            this.context = context;
            this.workspace = workspace;
            this.buckets = buckets;
            this.activeBucketId = activeBucketId;
            this.onClick = onClick;
            this.accent = resolveWorkspaceAccent(context, workspace);
            this.textPrimary = context.getColor(R.color.text_primary);
            this.textSecondary = context.getColor(R.color.text_secondary);
            long maxNonAll = 0L;
            long maxAny = 0L;
            for (AlbumBucket b : buckets) {
                if (b.unreviewedBytes > maxAny) maxAny = b.unreviewedBytes;
                if (!b.isAll() && b.unreviewedBytes > maxNonAll) maxNonAll = b.unreviewedBytes;
            }
            this.maxFolderBytes = Math.max(1L, maxNonAll > 0L ? maxNonAll : maxAny);
        }

        @Override
        public int getItemCount() {
            return buckets.size();
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(context).inflate(R.layout.item_album, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(Holder holder, int position) {
            AlbumBucket bucket = buckets.get(position);
            boolean selected = bucket.id.equals(activeBucketId);

            if (selected) {
                float density = context.getResources().getDisplayMetrics().density;
                holder.rowContainer.setBackground(
                        GlassEffectHelper.createTintedGlassBackground(density, accent, 20f));
            } else {
                GlassEffectHelper.applyDarkGloss(holder.rowContainer, 20f, Color.WHITE, true);
            }
            holder.iconBox.setBackgroundResource(
                    selected ? R.drawable.bg_folder_badge_selected : R.drawable.bg_folder_badge);

            int allIcon = R.drawable.ic_photo_empty;
            if (workspace == WorkspaceMode.VIDEOS) allIcon = R.drawable.ic_video;
            else if (workspace == WorkspaceMode.DOCUMENTS) allIcon = R.drawable.ic_document;
            holder.icon.setImageResource(bucket.isAll() ? allIcon : R.drawable.ic_folder);
            holder.icon.setColorFilter(selected ? accent : textSecondary);

            holder.name.setText(bucket.name);
            holder.name.setTextColor(selected ? Color.WHITE : textPrimary);

            if (bucket.unreviewedCount > 0) {
                holder.subtitle.setText(FormatUtils.formatBytes(bucket.unreviewedBytes)
                        + " · " + bucket.totalCount + " total");
            } else {
                holder.subtitle.setText("All reviewed · " + bucket.totalCount + " total");
            }

            holder.count.setText(bucket.unreviewedCount + " left");
            holder.count.setTextColor(selected ? Color.WHITE : textSecondary);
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
                fillBg.setColor(selected ? Color.argb(230, 255, 255, 255) : accent);
                holder.heatFill.setBackground(fillBg);
            } else {
                holder.heatTrack.setVisibility(View.GONE);
            }

            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && onClick != null) {
                    onClick.onClick(buckets.get(pos));
                }
            });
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
