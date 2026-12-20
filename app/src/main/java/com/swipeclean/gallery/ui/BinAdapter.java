package com.swipeclean.gallery.ui;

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

/**
 * Thumbnail grid adapter for the Bin screen.
 * Tap restores a photo immediately; long-press opens full-screen zoom preview.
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
        holder.sizeText.setText(FormatUtils.formatBytes(item.sizeBytes));
        PhotoBitmapLoader.getInstance().loadInto(
                holder.itemView.getContext(), item, thumbEdgePx, holder.thumb, null);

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
        final TextView sizeText;

        Holder(View itemView) {
            super(itemView);
            thumb = itemView.findViewById(R.id.bin_thumb);
            sizeText = itemView.findViewById(R.id.bin_item_size);
        }
    }
}
