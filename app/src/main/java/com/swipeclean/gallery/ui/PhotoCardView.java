package com.swipeclean.gallery.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.util.FormatUtils;

/**
 * Single photo card inside the swipe stack, with blurred ambient background fill,
 * directional KEEP/DELETE stamps, blurry badge, direct pinch/double-tap zoom,
 * and hold-to-flip compare overlay.
 */
public final class PhotoCardView extends FrameLayout {
    private static final float MIN_ZOOM = 1f;
    private static final float MAX_ZOOM = 4f;

    private final ImageView bgBlurView;
    private final ImageView imageView;
    private final View metaScrim;
    private final TextView metaPrimary;
    private final TextView metaSecondary;
    private final TextView badgeBlurry;
    private final View compareContainer;
    private final ImageView compareBgBlur;
    private final ImageView compareImage;
    private final TextView compareMeta;
    private final View overlayKeep;
    private final View overlayDelete;
    private final TextView stampKeep;
    private final TextView stampDelete;

    private PhotoItem boundPhoto;
    private float zoomScale = 1f;
    private float zoomTx = 0f;
    private float zoomTy = 0f;

    public PhotoCardView(Context context) {
        super(context);
        LayoutInflater.from(context).inflate(R.layout.view_photo_card, this, true);
        bgBlurView = findViewById(R.id.card_bg_blur);
        imageView = findViewById(R.id.card_image);
        metaScrim = findViewById(R.id.card_meta_scrim);
        metaPrimary = findViewById(R.id.card_meta_primary);
        metaSecondary = findViewById(R.id.card_meta_secondary);
        badgeBlurry = findViewById(R.id.badge_blurry);
        compareContainer = findViewById(R.id.compare_container);
        compareBgBlur = findViewById(R.id.compare_bg_blur);
        compareImage = findViewById(R.id.compare_image);
        compareMeta = findViewById(R.id.compare_meta);
        overlayKeep = findViewById(R.id.overlay_keep);
        overlayDelete = findViewById(R.id.overlay_delete);
        stampKeep = findViewById(R.id.stamp_keep);
        stampDelete = findViewById(R.id.stamp_delete);
    }

    public void bind(PhotoItem item, int decodeMaxEdgePx, String clutterTag) {
        this.boundPhoto = item;
        resetZoomImmediate();
        hideCompare();
        resetOverlays();
        if (item == null) {
            imageView.setImageDrawable(null);
            bgBlurView.setImageDrawable(null);
            metaPrimary.setText("");
            metaSecondary.setText("");
            badgeBlurry.setVisibility(View.GONE);
            return;
        }
        String date = FormatUtils.formatPhotoDate(item.dateAddedSeconds, System.currentTimeMillis());
        String size = FormatUtils.formatBytes(item.sizeBytes);
        metaPrimary.setText(date.isEmpty() ? size : (date + " · " + size));
        metaSecondary.setText(item.bucketName);
        setClutterBadge(clutterTag);
        PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                getContext(), item, decodeMaxEdgePx, imageView, bgBlurView, null);
    }

    public void setClutterBadge(String label) {
        if (label != null && !label.isEmpty()) {
            badgeBlurry.setText(label);
            badgeBlurry.setVisibility(View.VISIBLE);
        } else {
            badgeBlurry.setVisibility(View.GONE);
        }
    }

    public void showCompare(PhotoItem comparePhoto, int decodeMaxEdgePx) {
        if (comparePhoto == null) {
            return;
        }
        String date = FormatUtils.formatPhotoDate(comparePhoto.dateAddedSeconds, System.currentTimeMillis());
        String size = FormatUtils.formatBytes(comparePhoto.sizeBytes);
        compareMeta.setText(date.isEmpty() ? size : (date + " · " + size));
        compareContainer.setVisibility(View.VISIBLE);
        PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                getContext(), comparePhoto, decodeMaxEdgePx, compareImage, compareBgBlur, null);
    }

    public void hideCompare() {
        compareContainer.setVisibility(View.GONE);
    }

    public PhotoItem getBoundPhoto() {
        return boundPhoto;
    }

    public float getZoomScale() {
        return zoomScale;
    }

    public void resetAll() {
        setTranslationX(0f);
        setTranslationY(0f);
        setRotation(0f);
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(1f);
        resetZoomImmediate();
        hideCompare();
        resetOverlays();
    }

    public void resetOverlays() {
        overlayKeep.setAlpha(0f);
        overlayDelete.setAlpha(0f);
        stampKeep.setAlpha(0f);
        stampDelete.setAlpha(0f);
        stampKeep.setScaleX(0.85f);
        stampKeep.setScaleY(0.85f);
        stampDelete.setScaleX(0.85f);
        stampDelete.setScaleY(0.85f);
    }

    public void resetZoomImmediate() {
        imageView.animate().cancel();
        metaScrim.animate().cancel();
        zoomScale = 1f;
        zoomTx = 0f;
        zoomTy = 0f;
        imageView.setScaleX(1f);
        imageView.setScaleY(1f);
        imageView.setTranslationX(0f);
        imageView.setTranslationY(0f);
        metaScrim.setAlpha(1f);
    }

    public void applyPinch(float scaleFactor, float fx, float fy, float panDx, float panDy) {
        imageView.animate().cancel();
        float targetScale = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoomScale * scaleFactor));
        float appliedFactor = targetScale / zoomScale;

        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float relFx = fx - cx;
        float relFy = fy - cy;

        zoomScale = targetScale;
        zoomTx = zoomTx * appliedFactor + relFx * (1f - appliedFactor) + panDx;
        zoomTy = zoomTy * appliedFactor + relFy * (1f - appliedFactor) + panDy;
        clampZoomTranslation();
        syncZoomViews();
    }

    public void panZoomBy(float dx, float dy) {
        if (zoomScale <= 1.02f) {
            return;
        }
        zoomTx += dx;
        zoomTy += dy;
        clampZoomTranslation();
        syncZoomViews();
    }

    public void animateZoomTo(float targetScale, float focusX, float focusY) {
        float clamped = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, targetScale));
        if (clamped <= 1.02f) {
            animateZoomReset();
            return;
        }
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float factor = clamped / zoomScale;
        float relFx = focusX - cx;
        float relFy = focusY - cy;

        zoomScale = clamped;
        zoomTx = zoomTx * factor + relFx * (1f - factor);
        zoomTy = zoomTy * factor + relFy * (1f - factor);
        clampZoomTranslation();

        imageView.animate().cancel();
        imageView.animate()
                .scaleX(zoomScale)
                .scaleY(zoomScale)
                .translationX(zoomTx)
                .translationY(zoomTy)
                .setDuration(190L)
                .setInterpolator(new DecelerateInterpolator(1.3f))
                .start();
        metaScrim.animate().alpha(0f).setDuration(140L).start();
    }

    public void animateZoomReset() {
        zoomScale = 1f;
        zoomTx = 0f;
        zoomTy = 0f;
        imageView.animate().cancel();
        imageView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
        metaScrim.animate().alpha(1f).setDuration(160L).start();
    }

    private void clampZoomTranslation() {
        float maxX = Math.max(0f, (zoomScale - 1f) * getWidth() * 0.5f);
        float maxY = Math.max(0f, (zoomScale - 1f) * getHeight() * 0.5f);
        zoomTx = Math.max(-maxX, Math.min(maxX, zoomTx));
        zoomTy = Math.max(-maxY, Math.min(maxY, zoomTy));
    }

    private void syncZoomViews() {
        imageView.setScaleX(zoomScale);
        imageView.setScaleY(zoomScale);
        imageView.setTranslationX(zoomTx);
        imageView.setTranslationY(zoomTy);
        metaScrim.setAlpha(zoomScale > 1.03f ? 0f : 1f);
    }

    public void applySwipeProgress(float signedRatio) {
        float abs = Math.min(1f, Math.abs(signedRatio));
        float stampAlpha = Math.max(0f, Math.min(1f, (abs - 0.10f) / 0.65f));
        float stampScale = 0.85f + 0.15f * stampAlpha;

        if (signedRatio > 0f) {
            overlayDelete.setAlpha(abs * 0.88f);
            stampDelete.setAlpha(stampAlpha);
            stampDelete.setScaleX(stampScale);
            stampDelete.setScaleY(stampScale);

            overlayKeep.setAlpha(0f);
            stampKeep.setAlpha(0f);
        } else if (signedRatio < 0f) {
            overlayKeep.setAlpha(abs * 0.88f);
            stampKeep.setAlpha(stampAlpha);
            stampKeep.setScaleX(stampScale);
            stampKeep.setScaleY(stampScale);

            overlayDelete.setAlpha(0f);
            stampDelete.setAlpha(0f);
        } else {
            resetOverlays();
        }
    }
}
