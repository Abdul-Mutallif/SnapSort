package com.swipeclean.gallery.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Thumbnail grid adapter for the Bin screen across Photos, Videos, and Documents.
 * Tap restores an item immediately; long-press opens full-screen inspector/player.
 */
public final class BinAdapter extends RecyclerView.Adapter<BinAdapter.Holder> {
    public interface Listener {
        void onRestoreClicked(PhotoItem photo, int position);
        void onPreviewRequested(PhotoItem photo);
    }

    private final List<PhotoItem> items = new ArrayList<>();
    private final Listener listener;
    private final int thumbEdgePx;

    public BinAdapter(Listener listener, int thumbEdgePx) {
        this.listener = listener;
        this.thumbEdgePx = thumbEdgePx;
        setHasStableIds(true);
    }

    public void submitList(List<PhotoItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void removeAt(int position) {
        if (position >= 0 && position < items.size()) {
            items.remove(position);
            notifyItemRemoved(position);
        }
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @Override
    public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_bin_photo, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(Holder holder, int position) {
        PhotoItem item = items.get(position);
        Context ctx = holder.itemView.getContext();
        final String key = item.cacheKeyPrefix();
        holder.docIcon.setTag(key);
        holder.sizeText.setText(FormatUtils.formatBytes(item.sizeBytes));

        if (item.isDocument() && !item.isPdf()) {
            holder.thumb.setVisibility(View.GONE);
            holder.thumb.setImageDrawable(null);
            holder.itemTitle.setVisibility(View.GONE);
            holder.docPlaceholder.setVisibility(View.VISIBLE);
            holder.docName.setText(item.displayName);

            DocStyleHelper.DocVisualSpec spec = DocStyleHelper.resolve(ctx, item);
            holder.docIcon.setImageResource(spec.iconRes);
            holder.docIcon.setColorFilter(spec.accentColor);

            String ext = item.fileExtension().toUpperCase(Locale.US);
            if (!ext.isEmpty()) {
                holder.itemTag.setText(ext);
                holder.itemTag.setTextColor(spec.accentColor);
                holder.itemTag.setVisibility(View.VISIBLE);
            } else {
                holder.itemTag.setVisibility(View.GONE);
            }
            if (item.isApk()) {
                PhotoBitmapLoader.getInstance().loadApkInfoAsync(ctx, item, info -> {
                    if (key.equals(holder.docIcon.getTag()) && info.hasIcon()) {
                        holder.docIcon.clearColorFilter();
                        holder.docIcon.setImageBitmap(info.icon);
                    }
                });
            }
        } else {
            holder.docPlaceholder.setVisibility(View.GONE);
            holder.thumb.setVisibility(View.VISIBLE);
            if (item.isPdf()) {
                holder.itemTitle.setText(item.displayName);
                holder.itemTitle.setVisibility(View.VISIBLE);
                holder.itemTag.setText("PDF");
                holder.itemTag.setTextColor(ctx.getColor(R.color.delete_coral));
                holder.itemTag.setVisibility(View.VISIBLE);
            } else if (item.isVideo()) {
                holder.itemTitle.setVisibility(View.GONE);
                holder.itemTag.setText(FormatUtils.formatDurationMs(item.durationMs));
                holder.itemTag.setTextColor(ctx.getColor(R.color.accent_cyan));
                holder.itemTag.setVisibility(View.VISIBLE);
            } else {
                holder.itemTitle.setVisibility(View.GONE);
                holder.itemTag.setVisibility(View.GONE);
            }

            PhotoBitmapLoader.getInstance().loadInto(ctx, item, thumbEdgePx, holder.thumb, () -> {
                if (item.isPdf()
                        && key.equals(holder.docIcon.getTag())
                        && holder.thumb.getDrawable() == null) {
                    holder.thumb.setVisibility(View.GONE);
                    holder.itemTitle.setVisibility(View.GONE);
                    holder.docPlaceholder.setVisibility(View.VISIBLE);
                    DocStyleHelper.DocVisualSpec lockedSpec = DocStyleHelper.resolveLockedPdf(ctx);
                    holder.docIcon.setImageResource(lockedSpec.iconRes);
                    holder.docIcon.setColorFilter(lockedSpec.accentColor);
                    holder.docName.setText(item.displayName);
                    holder.itemTag.setText("LOCKED");
                    holder.itemTag.setTextColor(lockedSpec.accentColor);
                    holder.itemTag.setVisibility(View.VISIBLE);
                }
            });
        }

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onRestoreClicked(items.get(pos), pos);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onPreviewRequested(items.get(pos));
                return true;
            }
            return false;
        });
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final View docPlaceholder;
        final ImageView docIcon;
        final TextView docName;
        final TextView itemTag;
        final TextView itemTitle;
        final TextView sizeText;

        Holder(View itemView) {
            super(itemView);
            thumb = itemView.findViewById(R.id.bin_thumb);
            docPlaceholder = itemView.findViewById(R.id.bin_doc_placeholder);
            docIcon = itemView.findViewById(R.id.bin_doc_icon);
            docName = itemView.findViewById(R.id.bin_doc_name);
            itemTag = itemView.findViewById(R.id.bin_item_tag);
            itemTitle = itemView.findViewById(R.id.bin_item_title);
            sizeText = itemView.findViewById(R.id.bin_item_size);
            GlassEffectHelper.applyDarkGloss(itemView, 18f, Color.WHITE, false);
        }
    }
}
