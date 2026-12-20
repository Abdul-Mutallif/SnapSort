package com.swipeclean.gallery.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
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
import com.swipeclean.gallery.util.FormatUtils;

import java.util.List;

/**
 * Edge-to-edge bottom-sheet dialog for switching gallery folders, choosing sort order,
 * resetting kept history, and displaying the shimmering developer signature.
 */
public final class AlbumPickerDialog {
    public interface Listener {
        void onAlbumSelected(AlbumBucket bucket);
        void onSortModeSelected(SwipeSession.SortMode sortMode);
        void onResetKeptRequested();
    }

    private AlbumPickerDialog() {}

    public static void show(
            Context context,
            List<AlbumBucket> buckets,
            String activeBucketId,
            SwipeSession.SortMode activeSortMode,
            Listener listener) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View backdrop = LayoutInflater.from(context).inflate(R.layout.dialog_albums, null);
        View sheetRoot = backdrop.findViewById(R.id.sheet_root);
        dialog.setContentView(backdrop);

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
            w.setDimAmount(0.58f);
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        // Extend sheet surface smoothly behind the transparent system navigation bar
        final int baseBottom = sheetRoot.getPaddingBottom();
        final int baseLeft = sheetRoot.getPaddingLeft();
        final int baseTop = sheetRoot.getPaddingTop();
        final int baseRight = sheetRoot.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(sheetRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    baseLeft + bars.left,
                    baseTop,
                    baseRight + bars.right,
                    baseBottom + bars.bottom);
            return insets;
        });

        backdrop.setOnClickListener(v -> dialog.dismiss());

        sheetRoot.setTranslationY(280f);
        sheetRoot.setAlpha(0.6f);
        sheetRoot.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(230L)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .start();

        View devCredit = sheetRoot.findViewById(R.id.sheet_dev_credit);
        devCredit.setAlpha(0f);
        devCredit.setTranslationY(12f);
        devCredit.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(110L)
                .setDuration(240L)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        sheetRoot.findViewById(R.id.btn_reset_kept).setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onResetKeptRequested();
            }
        });

        setupSortChips(context, sheetRoot, activeSortMode, mode -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onSortModeSelected(mode);
            }
        });

        RecyclerView recycler = sheetRoot.findViewById(R.id.album_recycler);
        recycler.setLayoutManager(new LinearLayoutManager(context));

        int screenHeight = context.getResources().getDisplayMetrics().heightPixels;
        int estimatedItemPx = Math.round(68f * context.getResources().getDisplayMetrics().density);
        int maxListHeight = Math.round(screenHeight * 0.44f);
        int desiredHeight = Math.min(maxListHeight, Math.max(estimatedItemPx, buckets.size() * estimatedItemPx));
        ViewGroup.LayoutParams lp = recycler.getLayoutParams();
        lp.height = desiredHeight;
        recycler.setLayoutParams(lp);

        recycler.setAdapter(new FolderAdapter(context, buckets, activeBucketId, bucket -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onAlbumSelected(bucket);
            }
        }));

        dialog.show();
    }

    private interface BucketClick {
        void onClick(AlbumBucket bucket);
    }

    private interface SortClick {
        void onPick(SwipeSession.SortMode mode);
    }

    private static void setupSortChips(
            Context context,
            View root,
            SwipeSession.SortMode activeMode,
            SortClick onClick) {
        TextView chipNewest = root.findViewById(R.id.chip_sort_newest);
        TextView chipOldest = root.findViewById(R.id.chip_sort_oldest);
        TextView chipLargest = root.findViewById(R.id.chip_sort_largest);
        TextView chipBlurry = root.findViewById(R.id.chip_sort_blurry);
        TextView chipDuplicates = root.findViewById(R.id.chip_sort_duplicates);

        int emerald = context.getColor(R.color.keep_emerald);
        int secondary = context.getColor(R.color.text_secondary);

        styleChip(chipNewest, activeMode == SwipeSession.SortMode.NEWEST, emerald, secondary);
        styleChip(chipOldest, activeMode == SwipeSession.SortMode.OLDEST, emerald, secondary);
        styleChip(chipLargest, activeMode == SwipeSession.SortMode.LARGEST, emerald, secondary);
        styleChip(chipBlurry, activeMode == SwipeSession.SortMode.BLURRY_FIRST, emerald, secondary);
        styleChip(chipDuplicates, activeMode == SwipeSession.SortMode.DUPLICATES, emerald, secondary);

        chipNewest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.NEWEST));
        chipOldest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.OLDEST));
        chipLargest.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.LARGEST));
        chipBlurry.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.BLURRY_FIRST));
        chipDuplicates.setOnClickListener(v -> onClick.onPick(SwipeSession.SortMode.DUPLICATES));
    }

    private static void styleChip(TextView chip, boolean selected, int selectedColor, int normalColor) {
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        chip.setTextColor(selected ? selectedColor : normalColor);
    }

    private static final class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.Holder> {
        private final Context context;
        private final List<AlbumBucket> buckets;
        private final String activeBucketId;
        private final BucketClick onClick;
        private final int emerald;
        private final int textPrimary;
        private final int textSecondary;

        FolderAdapter(
                Context context,
                List<AlbumBucket> buckets,
                String activeBucketId,
                BucketClick onClick) {
            this.context = context;
            this.buckets = buckets;
            this.activeBucketId = activeBucketId;
            this.onClick = onClick;
            this.emerald = context.getColor(R.color.keep_emerald);
            this.textPrimary = context.getColor(R.color.text_primary);
            this.textSecondary = context.getColor(R.color.text_secondary);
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

            holder.rowContainer.setBackgroundResource(
                    selected ? R.drawable.bg_album_row_selected : R.drawable.bg_album_row);
            holder.iconBox.setBackgroundResource(
                    selected ? R.drawable.bg_folder_badge_selected : R.drawable.bg_folder_badge);
            holder.icon.setImageResource(
                    bucket.isAll() ? R.drawable.ic_photo_empty : R.drawable.ic_folder);
            holder.icon.setColorFilter(selected ? emerald : textSecondary);

            holder.name.setText(bucket.name);
            holder.name.setTextColor(selected ? emerald : textPrimary);

            if (bucket.unreviewedCount > 0) {
                holder.subtitle.setText(FormatUtils.formatBytes(bucket.unreviewedBytes)
                        + " · " + bucket.totalCount + " total");
            } else {
                holder.subtitle.setText("All reviewed · " + bucket.totalCount + " total");
            }

            holder.count.setText(bucket.unreviewedCount + " left");
            holder.count.setTextColor(selected ? emerald : textSecondary);
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);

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

            Holder(View itemView) {
                super(itemView);
                rowContainer = itemView.findViewById(R.id.album_row_container);
                iconBox = itemView.findViewById(R.id.album_icon_box);
                icon = itemView.findViewById(R.id.album_icon);
                name = itemView.findViewById(R.id.album_name);
                subtitle = itemView.findViewById(R.id.album_subtitle);
                count = itemView.findViewById(R.id.album_count);
                check = itemView.findViewById(R.id.album_check);
            }
        }
    }
}
