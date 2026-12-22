package com.swipeclean.gallery.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.util.FormatUtils;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single card inside the swipe stack, supporting Images (with pinch zoom),
 * Videos (thumbnail + hardware inline preview on top card), and Documents
 * (native PDF Page-1 preview + Liquid Glass file/text cards).
 */
public final class PhotoCardView extends FrameLayout {
    private static final float MIN_ZOOM = 1f;
    private static final float MAX_ZOOM = 4f;
    private static final ExecutorService META_IO_POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private final ImageView bgBlurView;
    private final ImageView imageView;
    private final TextureView videoSurfaceView;
    private final View docCardPanel;
    private final View docTypeBadgeBox;
    private final ImageView docHeroGlow;
    private final ImageView docTypeIcon;
    private final TextView docExtPill;
    private final TextView docTitle;
    private final TextView docSnippet;
    private final View badgeMediaTop;
    private final ImageView icMediaTopBadge;
    private final TextView txtMediaTopBadge;
    private final View metaScrim;
    private final View videoProgressTrack;
    private final View videoProgressFill;
    private final TextView metaFilename;
    private final TextView metaPrimary;
    private final TextView metaSecondary;
    private final TextView badgeBlurry;
    private final View compareContainer;
    private final ImageView compareBgBlur;
    private final ImageView compareImage;
    private final TextView compareMeta;
    private final View glassSheen;
    private final View overlayKeep;
    private final View overlayDelete;
    private final TextView stampKeep;
    private final TextView stampDelete;

    private PhotoItem boundPhoto;
    private float zoomScale = 1f;
    private float zoomTx = 0f;
    private float zoomTy = 0f;
    private boolean stampKeepPopped = false;
    private boolean stampDeletePopped = false;

    private MediaPlayer activePlayer;
    private Surface activeSurface;
    private boolean pendingVideoPlayback = false;
    private boolean videoMuted = true;
    private String activeVideoTag = "";

    private final Runnable videoProgressTicker = new Runnable() {
        @Override
        public void run() {
            MediaPlayer mp = activePlayer;
            if (mp == null || !pendingVideoPlayback || boundPhoto == null || !boundPhoto.isVideo()) {
                return;
            }
            try {
                int dur = mp.getDuration();
                int pos = mp.getCurrentPosition();
                if (dur > 0 && mp.isPlaying()) {
                    float frac = Math.max(0f, Math.min(1f, (float) pos / (float) dur));
                    videoProgressFill.setPivotX(0f);
                    videoProgressFill.setScaleX(frac);
                }
            } catch (Throwable ignored) {
            }
            MAIN_HANDLER.postDelayed(this, 60L);
        }
    };

    public PhotoCardView(Context context) {
        super(context);
        LayoutInflater.from(context).inflate(R.layout.view_photo_card, this, true);
        bgBlurView = findViewById(R.id.card_bg_blur);
        imageView = findViewById(R.id.card_image);
        videoSurfaceView = findViewById(R.id.card_video_surface);
        docCardPanel = findViewById(R.id.doc_card_panel);
        docTypeBadgeBox = findViewById(R.id.doc_type_badge_box);
        docHeroGlow = findViewById(R.id.doc_hero_glow);
        docTypeIcon = findViewById(R.id.doc_type_icon);
        docExtPill = findViewById(R.id.doc_ext_pill);
        docTitle = findViewById(R.id.doc_title);
        docSnippet = findViewById(R.id.doc_snippet);
        badgeMediaTop = findViewById(R.id.badge_media_top);
        icMediaTopBadge = findViewById(R.id.ic_media_top_badge);
        txtMediaTopBadge = findViewById(R.id.txt_media_top_badge);

        float cardCornerDp = getResources().getDimension(R.dimen.card_corner_radius)
                / getResources().getDisplayMetrics().density;
        GlassEffectHelper.applyDarkGloss(this, cardCornerDp, Color.WHITE, false);
        GlassEffectHelper.applyDarkGloss(badgeMediaTop, 16f, Color.WHITE, false);
        GlassEffectHelper.applyDarkGloss(docExtPill, 16f, Color.WHITE, false);
        metaScrim = findViewById(R.id.card_meta_scrim);
        videoProgressTrack = findViewById(R.id.video_progress_track);
        videoProgressFill = findViewById(R.id.video_progress_fill);
        videoProgressFill.setPivotX(0f);
        videoProgressFill.setScaleX(0f);
        metaFilename = findViewById(R.id.card_meta_filename);
        metaPrimary = findViewById(R.id.card_meta_primary);
        metaSecondary = findViewById(R.id.card_meta_secondary);
        badgeBlurry = findViewById(R.id.badge_blurry);
        compareContainer = findViewById(R.id.compare_container);
        compareBgBlur = findViewById(R.id.compare_bg_blur);
        compareImage = findViewById(R.id.compare_image);
        compareMeta = findViewById(R.id.compare_meta);
        glassSheen = findViewById(R.id.card_glass_sheen);
        overlayKeep = findViewById(R.id.overlay_keep);
        overlayDelete = findViewById(R.id.overlay_delete);
        stampKeep = findViewById(R.id.stamp_keep);
        stampDelete = findViewById(R.id.stamp_delete);

        videoSurfaceView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                if (activeSurface != null) {
                    activeSurface.release();
                }
                activeSurface = new Surface(surface);
                if (pendingVideoPlayback && boundPhoto != null && boundPhoto.isVideo()) {
                    prepareAndStartMediaPlayer();
                }
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
                if (activePlayer != null) {
                    try {
                        applyVideoFitTransform(
                                activePlayer.getVideoWidth(),
                                activePlayer.getVideoHeight());
                    } catch (Throwable ignored) {
                    }
                }
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                releaseMediaPlayer();
                if (activeSurface != null) {
                    activeSurface.release();
                    activeSurface = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
        });
    }

    public void bind(PhotoItem item, int decodeMaxEdgePx, String clutterTag) {
        stopInlineVideo();
        this.boundPhoto = item;
        resetZoomImmediate();
        hideCompareImmediate();
        resetOverlays();

        if (item == null) {
            imageView.setImageDrawable(null);
            bgBlurView.setImageDrawable(null);
            docCardPanel.setVisibility(GONE);
            badgeMediaTop.setVisibility(GONE);
            showMetaFilename(null);
            metaPrimary.setText("");
            metaSecondary.setText("");
            badgeBlurry.setVisibility(GONE);
            return;
        }

        String date = FormatUtils.formatPhotoDate(item.dateAddedSeconds, System.currentTimeMillis());
        String size = FormatUtils.formatBytes(item.sizeBytes);
        metaPrimary.setText(date.isEmpty() ? size : (date + " · " + size));
        metaSecondary.setText(item.bucketName);
        setClutterBadge(clutterTag);

        if (item.isDocument()) {
            bindDocumentCard(item, decodeMaxEdgePx);
        } else if (item.isVideo()) {
            bindVideoCard(item, decodeMaxEdgePx);
        } else {
            bindPhotoCard(item, decodeMaxEdgePx);
        }
    }

    private void showMetaFilename(String filename) {
        if (filename != null && !filename.isEmpty()) {
            metaFilename.setText(filename);
            metaFilename.setVisibility(VISIBLE);
            metaPrimary.setTextSize(13f);
            metaPrimary.setTextColor(getResources().getColor(R.color.text_secondary, null));
        } else {
            metaFilename.setVisibility(GONE);
            metaPrimary.setTextSize(15f);
            metaPrimary.setTextColor(getResources().getColor(R.color.text_primary, null));
        }
    }

    private void bindPhotoCard(PhotoItem item, int decodeMaxEdgePx) {
        showMetaFilename(null);
        imageView.setVisibility(VISIBLE);
        docCardPanel.setVisibility(GONE);
        badgeMediaTop.setVisibility(GONE);
        videoSurfaceView.setVisibility(GONE);
        PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                getContext(), item, decodeMaxEdgePx, imageView, bgBlurView, null);
    }

    private void bindVideoCard(PhotoItem item, int decodeMaxEdgePx) {
        showMetaFilename(item.displayName);
        imageView.setVisibility(VISIBLE);
        docCardPanel.setVisibility(GONE);
        videoSurfaceView.setVisibility(GONE);

        String dur = FormatUtils.formatDurationMs(item.durationMs);
        String res = FormatUtils.formatResolutionTag(item.width, item.height);
        icMediaTopBadge.setImageResource(R.drawable.ic_play);
        icMediaTopBadge.setColorFilter(getResources().getColor(R.color.accent_cyan, null));
        txtMediaTopBadge.setText(res.isEmpty() ? dur : (dur + " · " + res));
        badgeMediaTop.setVisibility(VISIBLE);

        PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                getContext(), item, decodeMaxEdgePx, imageView, bgBlurView, null);
    }

    private void bindDocumentCard(PhotoItem item, int decodeMaxEdgePx) {
        videoSurfaceView.setVisibility(GONE);
        final String expectedKey = item.cacheKeyPrefix();
        docCardPanel.setTag(expectedKey);
        badgeMediaTop.setTag(expectedKey);
        docSnippet.setTag(expectedKey);

        if (item.isPdf()) {
            imageView.setVisibility(VISIBLE);
            docCardPanel.setVisibility(GONE);
            showMetaFilename(item.displayName);
            icMediaTopBadge.setImageResource(R.drawable.ic_document);
            icMediaTopBadge.setColorFilter(getResources().getColor(R.color.delete_coral, null));
            txtMediaTopBadge.setText("PDF");
            badgeMediaTop.setVisibility(VISIBLE);

            PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                    getContext(), item, decodeMaxEdgePx, imageView, bgBlurView, () -> {
                        if (expectedKey.equals(docCardPanel.getTag())
                                && boundPhoto != null
                                && boundPhoto.isPdf()
                                && imageView.getDrawable() == null) {
                            showLockedPdfHero(item, false);
                        }
                    });
            META_IO_POOL.execute(() -> {
                PhotoBitmapLoader.PdfInspectResult res =
                        PhotoBitmapLoader.inspectPdf(getContext(), item);
                MAIN_HANDLER.post(() -> {
                    if (!expectedKey.equals(badgeMediaTop.getTag())
                            || boundPhoto == null
                            || !boundPhoto.isPdf()) {
                        return;
                    }
                    if (res.locked) {
                        showLockedPdfHero(item, true);
                    } else if (res.pageCount > 0) {
                        txtMediaTopBadge.setText(
                                res.pageCount == 1
                                        ? "PDF · 1 page"
                                        : ("PDF · " + res.pageCount + " pages"));
                    }
                });
            });
            return;
        }

        imageView.setVisibility(GONE);
        imageView.setImageDrawable(null);
        bgBlurView.setImageDrawable(null);
        badgeMediaTop.setVisibility(GONE);
        showMetaFilename(null);
        docCardPanel.setVisibility(VISIBLE);

        DocStyleHelper.DocVisualSpec spec = DocStyleHelper.resolve(getContext(), item);
        applyDocSpec(spec, item.displayName);

        if (item.isApk()) {
            docSnippet.setText(spec.defaultHint);
            docSnippet.setVisibility(VISIBLE);
            PhotoBitmapLoader.getInstance().loadApkInfoAsync(getContext(), item, info -> {
                if (!expectedKey.equals(docCardPanel.getTag()) || boundPhoto == null) {
                    return;
                }
                if (info.hasIcon()) {
                    docTypeIcon.clearColorFilter();
                    docTypeIcon.setImageBitmap(info.icon);
                }
                StringBuilder label = new StringBuilder();
                if (!info.appLabel.isEmpty()) {
                    label.append(info.appLabel);
                }
                if (!info.versionName.isEmpty()) {
                    if (label.length() > 0) {
                        label.append(" · ");
                    }
                    label.append("v").append(info.versionName);
                }
                if (label.length() > 0) {
                    docSnippet.setText(label.toString());
                    docSnippet.setVisibility(VISIBLE);
                }
            });
        } else if (item.isTextReadable()) {
            docSnippet.setVisibility(GONE);
            META_IO_POOL.execute(() -> {
                String snippet = MediaRepository.readTextSnippet(getContext(), item);
                if (!snippet.isEmpty()) {
                    MAIN_HANDLER.post(() -> {
                        if (expectedKey.equals(docSnippet.getTag())) {
                            docSnippet.setText(snippet);
                            docSnippet.setVisibility(VISIBLE);
                        }
                    });
                }
            });
        } else if (!spec.defaultHint.isEmpty()) {
            docSnippet.setText(spec.defaultHint);
            docSnippet.setVisibility(VISIBLE);
        } else {
            docSnippet.setVisibility(GONE);
        }
    }

    private void showLockedPdfHero(PhotoItem item, boolean confirmedLocked) {
        imageView.setVisibility(GONE);
        imageView.setImageDrawable(null);
        bgBlurView.setImageDrawable(null);
        showMetaFilename(null);
        docCardPanel.setVisibility(VISIBLE);

        DocStyleHelper.DocVisualSpec spec = DocStyleHelper.resolveLockedPdf(getContext());
        applyDocSpec(spec, item.displayName);
        docSnippet.setText(spec.defaultHint);
        docSnippet.setVisibility(VISIBLE);

        icMediaTopBadge.setImageResource(R.drawable.ic_lock);
        icMediaTopBadge.setColorFilter(spec.accentColor);
        txtMediaTopBadge.setText(confirmedLocked ? "LOCKED" : "PDF");
        badgeMediaTop.setVisibility(VISIBLE);
    }

    private void applyDocSpec(DocStyleHelper.DocVisualSpec spec, String titleText) {
        docHeroGlow.setColorFilter(spec.accentColor);
        GlassEffectHelper.applyTintedDarkGloss(docTypeBadgeBox, 26f, spec.accentColor, false);
        GlassEffectHelper.applyTintedDarkGloss(docExtPill, 16f, spec.accentColor, false);
        docTypeIcon.setImageResource(spec.iconRes);
        docTypeIcon.setColorFilter(spec.accentColor);
        docExtPill.setText(spec.pillText);
        docExtPill.setTextColor(Color.WHITE);
        docTitle.setText(titleText);
        docTypeBadgeBox.post(() -> GlassEffectHelper.triggerGlossGleam(docTypeBadgeBox));
    }

    public void startInlineVideo(boolean muted) {
        this.videoMuted = muted;
        if (boundPhoto == null || !boundPhoto.isVideo()) {
            stopInlineVideo();
            return;
        }
        String key = boundPhoto.cacheKeyPrefix();
        if (activePlayer != null && key.equals(activeVideoTag)) {
            setVideoMuted(muted);
            try {
                if (!activePlayer.isPlaying()) {
                    activePlayer.start();
                }
            } catch (Throwable ignored) {
            }
            return;
        }
        activeVideoTag = key;
        pendingVideoPlayback = true;
        videoSurfaceView.setAlpha(0f);
        videoSurfaceView.setVisibility(VISIBLE);
        if (videoSurfaceView.isAvailable() && activeSurface != null) {
            prepareAndStartMediaPlayer();
        }
    }

    public void setVideoMuted(boolean muted) {
        this.videoMuted = muted;
        if (activePlayer != null) {
            try {
                float vol = muted ? 0f : 1f;
                activePlayer.setVolume(vol, vol);
            } catch (Throwable ignored) {
            }
        }
    }

    public void stopInlineVideo() {
        pendingVideoPlayback = false;
        activeVideoTag = "";
        MAIN_HANDLER.removeCallbacks(videoProgressTicker);
        videoProgressTrack.setVisibility(GONE);
        videoProgressFill.setScaleX(0f);
        releaseMediaPlayer();
        videoSurfaceView.setVisibility(GONE);
        videoSurfaceView.setAlpha(0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        MAIN_HANDLER.removeCallbacks(videoProgressTicker);
    }

    private void prepareAndStartMediaPlayer() {
        if (boundPhoto == null || !boundPhoto.isVideo() || activeSurface == null) {
            return;
        }
        releaseMediaPlayer();
        final String targetTag = boundPhoto.cacheKeyPrefix();
        MediaPlayer mp = new MediaPlayer();
        activePlayer = mp;
        try {
            mp.setDataSource(getContext(), Uri.parse(boundPhoto.contentUri));
            mp.setSurface(activeSurface);
            mp.setLooping(true);
            mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);
            mp.setOnVideoSizeChangedListener((player, w, h) -> {
                if (targetTag.equals(activeVideoTag)) {
                    applyVideoFitTransform(w, h);
                }
            });
            mp.setOnPreparedListener(player -> {
                if (!targetTag.equals(activeVideoTag) || !pendingVideoPlayback) {
                    releaseMediaPlayer();
                    return;
                }
                applyVideoFitTransform(player.getVideoWidth(), player.getVideoHeight());
                float vol = videoMuted ? 0f : 1f;
                player.setVolume(vol, vol);
                player.start();
                videoProgressFill.setPivotX(0f);
                videoProgressFill.setScaleX(0f);
                videoProgressTrack.setVisibility(VISIBLE);
                MAIN_HANDLER.removeCallbacks(videoProgressTicker);
                MAIN_HANDLER.post(videoProgressTicker);
                videoSurfaceView.animate().alpha(1f).setDuration(180L).start();
            });
            mp.setOnErrorListener((player, what, extra) -> {
                videoSurfaceView.setVisibility(GONE);
                releaseMediaPlayer();
                return true;
            });
            mp.prepareAsync();
        } catch (Throwable ignored) {
            videoSurfaceView.setVisibility(GONE);
            releaseMediaPlayer();
        }
    }

    private void releaseMediaPlayer() {
        if (activePlayer != null) {
            try {
                activePlayer.stop();
            } catch (Throwable ignored) {
            }
            try {
                activePlayer.reset();
            } catch (Throwable ignored) {
            }
            try {
                activePlayer.release();
            } catch (Throwable ignored) {
            }
            activePlayer = null;
        }
    }

    private void applyVideoFitTransform(int videoW, int videoH) {
        int viewW = videoSurfaceView.getWidth();
        int viewH = videoSurfaceView.getHeight();
        if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) {
            return;
        }
        float scaleX = 1f;
        float scaleY = 1f;
        float videoRatio = (float) videoW / (float) videoH;
        float viewRatio = (float) viewW / (float) viewH;
        if (videoRatio > viewRatio) {
            scaleY = viewRatio / videoRatio;
        } else {
            scaleX = videoRatio / viewRatio;
        }
        Matrix m = new Matrix();
        m.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f);
        videoSurfaceView.setTransform(m);
    }

    public void setClutterBadge(String label) {
        if (label != null && !label.isEmpty()) {
            badgeBlurry.setText(label);
            badgeBlurry.setVisibility(VISIBLE);
        } else {
            badgeBlurry.setVisibility(GONE);
        }
    }

    public void showCompare(PhotoItem comparePhoto, int decodeMaxEdgePx) {
        if (comparePhoto == null) {
            return;
        }
        String date = FormatUtils.formatPhotoDate(comparePhoto.dateAddedSeconds, System.currentTimeMillis());
        String size = FormatUtils.formatBytes(comparePhoto.sizeBytes);
        compareMeta.setText(date.isEmpty() ? size : (date + " · " + size));
        compareContainer.animate().cancel();
        if (compareContainer.getVisibility() != VISIBLE) {
            compareContainer.setAlpha(0f);
            compareContainer.setScaleX(1.03f);
            compareContainer.setScaleY(1.03f);
            compareContainer.setVisibility(VISIBLE);
        }
        compareContainer.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(165L)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
        PhotoBitmapLoader.getInstance().loadIntoWithAmbient(
                getContext(), comparePhoto, decodeMaxEdgePx, compareImage, compareBgBlur, null);
    }

    public void hideCompare() {
        if (compareContainer.getVisibility() != VISIBLE) {
            return;
        }
        compareContainer.animate().cancel();
        compareContainer.animate()
                .alpha(0f)
                .scaleX(1.02f)
                .scaleY(1.02f)
                .setDuration(140L)
                .withEndAction(() -> {
                    compareContainer.setVisibility(GONE);
                    compareContainer.setScaleX(1f);
                    compareContainer.setScaleY(1f);
                })
                .start();
    }

    private void hideCompareImmediate() {
        compareContainer.animate().cancel();
        compareContainer.setVisibility(GONE);
        compareContainer.setAlpha(0f);
        compareContainer.setScaleX(1f);
        compareContainer.setScaleY(1f);
    }

    public PhotoItem getBoundPhoto() {
        return boundPhoto;
    }

    public float getZoomScale() {
        return zoomScale;
    }

    public void resetAll() {
        stopInlineVideo();
        setTranslationX(0f);
        setTranslationY(0f);
        setRotation(0f);
        setRotationY(0f);
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(1f);
        resetZoomImmediate();
        hideCompareImmediate();
        resetOverlays();
    }

    public void resetOverlays() {
        stampKeepPopped = false;
        stampDeletePopped = false;
        overlayKeep.setAlpha(0f);
        overlayDelete.setAlpha(0f);
        glassSheen.setAlpha(0f);
        glassSheen.setTranslationX(0f);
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
        if (boundPhoto != null && boundPhoto.isDocument() && !boundPhoto.isPdf()) {
            return;
        }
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
        if (boundPhoto != null && boundPhoto.isDocument() && !boundPhoto.isPdf()) {
            return;
        }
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

        // Subtle Liquid Glass specular glare glides across card while dragging
        int cardW = getWidth() > 0 ? getWidth() : 600;
        glassSheen.setAlpha(abs * 0.65f);
        glassSheen.setTranslationX((cardW * 0.35f) + signedRatio * (cardW * 0.48f));

        if (signedRatio > 0f) {
            stampKeepPopped = false;
            overlayDelete.setAlpha(abs * 0.88f);
            stampDelete.setAlpha(stampAlpha);
            if (signedRatio >= 1f && !stampDeletePopped) {
                stampDeletePopped = true;
                stampDelete.setScaleX(1.12f);
                stampDelete.setScaleY(1.12f);
                GlassEffectHelper.animateSpringScale(stampDelete, 1f, 0.56f, 480f);
            } else if (!stampDeletePopped) {
                stampDelete.setScaleX(stampScale);
                stampDelete.setScaleY(stampScale);
                if (signedRatio < 0.85f) stampDeletePopped = false;
            } else if (signedRatio < 0.85f) {
                stampDeletePopped = false;
            }

            overlayKeep.setAlpha(0f);
            stampKeep.setAlpha(0f);
        } else if (signedRatio < 0f) {
            stampDeletePopped = false;
            overlayKeep.setAlpha(abs * 0.88f);
            stampKeep.setAlpha(stampAlpha);
            if (signedRatio <= -1f && !stampKeepPopped) {
                stampKeepPopped = true;
                stampKeep.setScaleX(1.12f);
                stampKeep.setScaleY(1.12f);
                GlassEffectHelper.animateSpringScale(stampKeep, 1f, 0.56f, 480f);
            } else if (!stampKeepPopped) {
                stampKeep.setScaleX(stampScale);
                stampKeep.setScaleY(stampScale);
            } else if (signedRatio > -0.85f) {
                stampKeepPopped = false;
            }

            overlayDelete.setAlpha(0f);
            stampDelete.setAlpha(0f);
        } else {
            resetOverlays();
        }
    }
}
