package com.swipeclean.gallery.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.SwipeSession;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 60/120fps physics-driven swipe card stack with physical print-stack tilt,
 * direct on-card pinch-to-zoom, double-tap zoom, and hold-to-flip compare support.
 *
 * Swipe RIGHT -> DELETE (Bin), Swipe LEFT -> KEEP.
 */
public final class SwipeDeckView extends FrameLayout {
    public interface Listener {
        void onCardSwiped(PhotoItem photo, SwipeSession.Decision decision);
        void onCardTapped(PhotoItem photo);
        void onCardSwipeUp(PhotoItem photo);
        void onDragProgress(float signedRatio);
    }

    public interface ClutterTagLookup {
        String getTagForPhoto(long photoId);
    }

    private static final int MAX_VISIBLE_CARDS = 3;
    private static final float STACK_SCALE_STEP = 0.055f;
    private static final float STACK_ALPHA_MID = 0.86f;
    private static final float STACK_ALPHA_BACK = 0.58f;
    private static final float MID_REST_ROTATION = -2.2f;
    private static final float BACK_REST_ROTATION = 2.3f;

    private final FrameLayout stackLayer;
    private final FrameLayout flyingLayer;
    private final ArrayDeque<PhotoCardView> pool = new ArrayDeque<>();
    private final List<PhotoCardView> activeCards = new ArrayList<>(MAX_VISIBLE_CARDS);

    private final int touchSlop;
    private final float minFlingVelocityPx;
    private final float stackOffsetStepPx;
    private final float midRestShiftPx;
    private final float backRestShiftPx;
    private int decodeMaxEdgePx = 1440;

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector tapDetector;

    private Listener listener;
    private ClutterTagLookup clutterTagLookup;
    private boolean videoMuted = true;

    private VelocityTracker velocityTracker;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX;
    private float downY;
    private float lastDragDx;
    private float lastDragDy;
    private float lastPanX;
    private float lastPanY;
    private boolean isDragging;
    private boolean crossedThresholdHaptic;
    private boolean crossedUpHaptic;

    private boolean isPinchInCurrentGesture;
    private float lastFocusX;
    private float lastFocusY;
    private boolean hasLastFocus;

    private SpringAnimation springX;
    private SpringAnimation springY;
    private SpringAnimation springRot;
    private SpringAnimation springRotY;

    public SwipeDeckView(Context context) {
        this(context, null);
    }

    public SwipeDeckView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SwipeDeckView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClipChildren(false);
        setClipToPadding(false);

        stackLayer = new FrameLayout(context);
        stackLayer.setClipChildren(false);
        stackLayer.setClipToPadding(false);
        addView(stackLayer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        flyingLayer = new FrameLayout(context);
        flyingLayer.setClipChildren(false);
        flyingLayer.setClipToPadding(false);
        addView(flyingLayer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        float density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        minFlingVelocityPx = 720f * density;
        stackOffsetStepPx = 13f * density;
        midRestShiftPx = -4f * density;
        backRestShiftPx = 5f * density;

        int screenMax = Math.max(
                getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        decodeMaxEdgePx = Math.min(1600, Math.max(1080, screenMax));

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                if (activeCards.isEmpty()) return false;
                PhotoCardView top = activeCards.get(0);
                float fx = detector.getFocusX();
                float fy = detector.getFocusY();
                float panDx = hasLastFocus ? (fx - lastFocusX) : 0f;
                float panDy = hasLastFocus ? (fy - lastFocusY) : 0f;
                lastFocusX = fx;
                lastFocusY = fy;
                hasLastFocus = true;
                top.applyPinch(detector.getScaleFactor(), fx, fy, panDx, panDy);
                return true;
            }
        });

        tapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (activeCards.isEmpty() || isPinchInCurrentGesture) return false;
                PhotoCardView top = activeCards.get(0);
                if (top.getZoomScale() > 1.25f) {
                    top.animateZoomReset();
                } else {
                    top.animateZoomTo(2.4f, e.getX(), e.getY());
                }
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (activeCards.isEmpty() || isPinchInCurrentGesture) return false;
                PhotoCardView top = activeCards.get(0);
                if (top.getZoomScale() > 1.04f) {
                    top.animateZoomReset();
                    return true;
                }
                if (listener != null && top.getBoundPhoto() != null) {
                    listener.onCardTapped(top.getBoundPhoto());
                }
                return true;
            }
        });
    }

    public int getDecodeMaxEdgePx() {
        return decodeMaxEdgePx;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setClutterTagLookup(ClutterTagLookup lookup) {
        this.clutterTagLookup = lookup;
    }

    public void refreshTopBadges() {
        for (PhotoCardView card : activeCards) {
            PhotoItem item = card.getBoundPhoto();
            if (item != null) {
                card.setClutterBadge(tagFor(item.id));
            }
        }
    }

    public void showCompareOverlay(PhotoItem comparePhoto) {
        if (activeCards.isEmpty() || comparePhoto == null) {
            return;
        }
        activeCards.get(0).showCompare(comparePhoto, decodeMaxEdgePx);
    }

    public void hideCompareOverlay() {
        if (!activeCards.isEmpty()) {
            activeCards.get(0).hideCompare();
        }
    }

    public void setVideoMuted(boolean muted) {
        this.videoMuted = muted;
        if (!activeCards.isEmpty()) {
            activeCards.get(0).setVideoMuted(muted);
        }
    }

    public void pauseTopVideo() {
        for (PhotoCardView card : activeCards) {
            card.stopInlineVideo();
        }
    }

    public void resumeTopVideo() {
        syncTopVideoPlayback();
    }

    private void syncTopVideoPlayback() {
        for (int i = 0; i < activeCards.size(); i++) {
            PhotoCardView card = activeCards.get(i);
            if (i == 0 && card.getBoundPhoto() != null && card.getBoundPhoto().isVideo()) {
                card.startInlineVideo(videoMuted);
            } else {
                card.stopInlineVideo();
            }
        }
    }

    public void setCards(List<PhotoItem> upcoming) {
        cancelTopSprings();
        for (PhotoCardView card : activeCards) {
            card.stopInlineVideo();
            stackLayer.removeView(card);
            card.resetAll();
            pool.push(card);
        }
        activeCards.clear();

        if (upcoming == null || upcoming.isEmpty()) {
            notifyDragProgress(0f);
            return;
        }
        int count = Math.min(MAX_VISIBLE_CARDS, upcoming.size());
        for (int i = 0; i < count; i++) {
            PhotoItem item = upcoming.get(i);
            PhotoCardView card = obtainCard();
            card.bind(item, decodeMaxEdgePx, tagFor(item.id));
            activeCards.add(card);
        }
        layoutStackCards(0f);
        notifyDragProgress(0f);
        syncTopVideoPlayback();
    }

    public void animateUndoIn(PhotoItem restoredPhoto, SwipeSession.Decision fromDecision) {
        if (restoredPhoto == null) {
            return;
        }
        cancelTopSprings();

        PhotoCardView newTop = obtainCard();
        newTop.bind(restoredPhoto, decodeMaxEdgePx, tagFor(restoredPhoto.id));
        activeCards.add(0, newTop);

        while (activeCards.size() > MAX_VISIBLE_CARDS) {
            PhotoCardView tail = activeCards.remove(activeCards.size() - 1);
            tail.stopInlineVideo();
            stackLayer.removeView(tail);
            tail.resetAll();
            pool.push(tail);
        }
        layoutStackCards(0f);

        float width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float startX = (fromDecision == SwipeSession.Decision.DELETE ? 1f : -1f) * width * 1.1f;
        float startRot = (fromDecision == SwipeSession.Decision.DELETE ? 14f : -14f);
        newTop.setTranslationX(startX);
        newTop.setRotation(startRot);
        newTop.setRotationY(fromDecision == SwipeSession.Decision.DELETE ? 6f : -6f);
        newTop.applySwipeProgress(fromDecision == SwipeSession.Decision.DELETE ? 0.9f : -0.9f);
        springCardHome(newTop);
        syncTopVideoPlayback();
    }

    public void swipeTop(SwipeSession.Decision decision) {
        if (activeCards.isEmpty() || decision == null) {
            return;
        }
        PhotoCardView top = activeCards.get(0);
        top.resetZoomImmediate();
        top.hideCompare();
        cancelTopSprings();
        top.applySwipeProgress(decision == SwipeSession.Decision.DELETE ? 1f : -1f);
        commitTopCard(top, decision, 0f);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return !activeCards.isEmpty();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (activeCards.isEmpty()) {
            return false;
        }
        PhotoCardView top = activeCards.get(0);

        if (event.getPointerCount() >= 2 && !isPinchInCurrentGesture) {
            enterPinchMode(top, event);
        }

        scaleDetector.onTouchEvent(event);
        tapDetector.onTouchEvent(event);

        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
        velocityTracker.addMovement(event);

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                cancelTopSprings();
                activePointerId = event.getPointerId(0);
                downX = event.getX();
                downY = event.getY();
                lastDragDx = 0f;
                lastDragDy = 0f;
                lastPanX = downX;
                lastPanY = downY;
                isDragging = false;
                isPinchInCurrentGesture = false;
                hasLastFocus = false;
                crossedThresholdHaptic = false;
                crossedUpHaptic = false;
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (!isPinchInCurrentGesture) {
                    enterPinchMode(top, event);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (isPinchInCurrentGesture) {
                    if (event.getPointerCount() >= 2) {
                        float fx = computeFocusX(event);
                        float fy = computeFocusY(event);
                        if (!scaleDetector.isInProgress() && hasLastFocus) {
                            top.applyPinch(1f, fx, fy, fx - lastFocusX, fy - lastFocusY);
                        }
                        lastFocusX = fx;
                        lastFocusY = fy;
                        hasLastFocus = true;
                    }
                    return true;
                }

                int pointerIndex = event.findPointerIndex(activePointerId);
                if (pointerIndex < 0) {
                    return true;
                }
                float curX = event.getX(pointerIndex);
                float curY = event.getY(pointerIndex);

                if (top.getZoomScale() > 1.04f) {
                    float panDx = curX - lastPanX;
                    float panDy = curY - lastPanY;
                    lastPanX = curX;
                    lastPanY = curY;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    top.panZoomBy(panDx, panDy);
                    return true;
                }

                float dx = curX - downX;
                float dy = curY - downY;
                lastDragDx = dx;
                lastDragDy = dy;

                if (!isDragging) {
                    if (Math.hypot(dx, dy) > touchSlop) {
                        isDragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else {
                        return true;
                    }
                }

                float width = Math.max(1f, getWidth());
                float density = getResources().getDisplayMetrics().density;
                float threshold = getCommitThresholdPx();
                float upThreshold = 72f * density;
                boolean upwardInspect = dy < 0f
                        && -dy > Math.abs(dx) * 1.45f
                        && Math.abs(dx) < threshold * 0.45f;

                if (upwardInspect) {
                    top.setTranslationX(dx * 0.25f);
                    top.setTranslationY(dy * 0.45f);
                    top.setRotation(0f);
                    top.setRotationY(0f);
                    top.applySwipeProgress(0f);
                    updateBehindCardsProgress(0f);
                    notifyDragProgress(0f);
                    if (!crossedUpHaptic && -dy >= upThreshold) {
                        crossedUpHaptic = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (crossedUpHaptic && -dy < upThreshold * 0.8f) {
                        crossedUpHaptic = false;
                    }
                    crossedThresholdHaptic = false;
                    return true;
                }

                crossedUpHaptic = false;
                float signedRatio = dx / threshold;
                float rotation = Math.max(-16f, Math.min(16f, (dx / width) * 14f));
                float rotationY = Math.max(-6.5f, Math.min(6.5f, (dx / width) * 7f));

                top.setTranslationX(dx);
                top.setTranslationY(dy * 0.25f);
                top.setRotation(rotation);
                top.setRotationY(rotationY);
                top.applySwipeProgress(signedRatio);
                updateBehindCardsProgress(Math.min(1f, Math.abs(signedRatio)));
                notifyDragProgress(signedRatio);

                float absDx = Math.abs(dx);
                if (!crossedThresholdHaptic && absDx >= threshold) {
                    crossedThresholdHaptic = true;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (crossedThresholdHaptic && absDx < threshold * 0.85f) {
                    crossedThresholdHaptic = false;
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int pointerIndex = event.getActionIndex();
                int pointerId = event.getPointerId(pointerIndex);
                if (pointerId == activePointerId) {
                    int newIndex = pointerIndex == 0 ? 1 : 0;
                    if (newIndex < event.getPointerCount()) {
                        downX = event.getX(newIndex) - lastDragDx;
                        downY = event.getY(newIndex) - lastDragDy;
                        lastPanX = event.getX(newIndex);
                        lastPanY = event.getY(newIndex);
                        activePointerId = event.getPointerId(newIndex);
                    }
                }
                hasLastFocus = false;
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                float vx = 0f;
                float vy = 0f;
                if (velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = activePointerId != MotionEvent.INVALID_POINTER_ID
                            ? velocityTracker.getXVelocity(activePointerId) : 0f;
                    vy = activePointerId != MotionEvent.INVALID_POINTER_ID
                            ? velocityTracker.getYVelocity(activePointerId) : 0f;
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID;

                if (isPinchInCurrentGesture) {
                    isPinchInCurrentGesture = false;
                    hasLastFocus = false;
                    isDragging = false;
                    crossedUpHaptic = false;
                    top.animateZoomReset();
                    return true;
                }

                if (top.getZoomScale() > 1.04f) {
                    isDragging = false;
                    crossedUpHaptic = false;
                    return true;
                }

                if (!isDragging) {
                    crossedUpHaptic = false;
                    return true;
                }

                float dx = lastDragDx;
                float dy = lastDragDy;
                float density = getResources().getDisplayMetrics().density;
                float threshold = getCommitThresholdPx();
                float minFlickDist = 24f * density;
                float upThreshold = 72f * density;
                boolean upTriggered = (-dy >= upThreshold || (vy < -minFlingVelocityPx && -dy > 28f * density))
                        && -dy > Math.abs(dx) * 1.35f
                        && Math.abs(dx) < threshold * 0.45f;

                if (action == MotionEvent.ACTION_UP && (dx >= threshold || (vx > minFlingVelocityPx && dx > minFlickDist))) {
                    commitTopCard(top, SwipeSession.Decision.DELETE, vx);
                } else if (action == MotionEvent.ACTION_UP && (dx <= -threshold || (vx < -minFlingVelocityPx && dx < -minFlickDist))) {
                    commitTopCard(top, SwipeSession.Decision.KEEP, vx);
                } else if (action == MotionEvent.ACTION_UP && upTriggered) {
                    PhotoItem inspected = top.getBoundPhoto();
                    springCardHome(top);
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (listener != null && inspected != null) {
                        listener.onCardSwipeUp(inspected);
                    }
                } else {
                    springCardHome(top);
                }
                isDragging = false;
                crossedUpHaptic = false;
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    private void enterPinchMode(PhotoCardView top, MotionEvent event) {
        isPinchInCurrentGesture = true;
        isDragging = false;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (Math.abs(top.getTranslationX()) > 1f || Math.abs(top.getTranslationY()) > 1f) {
            springCardHome(top);
        }
        lastFocusX = computeFocusX(event);
        lastFocusY = computeFocusY(event);
        hasLastFocus = true;
    }

    private static float computeFocusX(MotionEvent ev) {
        int count = ev.getPointerCount();
        float sum = 0f;
        for (int i = 0; i < count; i++) sum += ev.getX(i);
        return count > 0 ? sum / count : 0f;
    }

    private static float computeFocusY(MotionEvent ev) {
        int count = ev.getPointerCount();
        float sum = 0f;
        for (int i = 0; i < count; i++) sum += ev.getY(i);
        return count > 0 ? sum / count : 0f;
    }

    private String tagFor(long photoId) {
        return clutterTagLookup != null ? clutterTagLookup.getTagForPhoto(photoId) : null;
    }

    private float getCommitThresholdPx() {
        int width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        return width * 0.27f;
    }

    private void commitTopCard(PhotoCardView card, SwipeSession.Decision decision, float velocityX) {
        PhotoItem swipedPhoto = card.getBoundPhoto();
        if (swipedPhoto == null) {
            return;
        }
        if (!crossedThresholdHaptic) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
        crossedThresholdHaptic = false;
        card.stopInlineVideo();
        cancelTopSprings();
        activeCards.remove(card);

        stackLayer.removeView(card);
        flyingLayer.addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        layoutStackCards(0f);
        syncTopVideoPlayback();
        notifyDragProgress(0f);

        float width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float dir = (decision == SwipeSession.Decision.DELETE) ? 1f : -1f;
        float targetX = dir * (width * 1.32f);
        float targetY = card.getTranslationY() + 36f;
        float targetRot = dir * 16f;

        long durationMs = Math.abs(velocityX) > minFlingVelocityPx ? 150L : 195L;
        card.animate()
                .translationX(targetX)
                .translationY(targetY)
                .rotation(targetRot)
                .alpha(0.2f)
                .setDuration(durationMs)
                .setInterpolator(new DecelerateInterpolator(1.3f))
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        card.animate().setListener(null);
                        flyingLayer.removeView(card);
                        card.resetAll();
                        pool.push(card);
                    }
                })
                .start();

        if (listener != null) {
            listener.onCardSwiped(swipedPhoto, decision);
        }
    }

    public void appendBackCardIfNeeded(List<PhotoItem> upcoming) {
        if (upcoming == null) {
            return;
        }
        while (activeCards.size() < MAX_VISIBLE_CARDS && activeCards.size() < upcoming.size()) {
            PhotoItem nextItem = upcoming.get(activeCards.size());
            PhotoCardView card = obtainCard();
            card.bind(nextItem, decodeMaxEdgePx, tagFor(nextItem.id));
            activeCards.add(card);
        }
        layoutStackCards(0f);
    }

    private void springCardHome(PhotoCardView card) {
        cancelTopSprings();

        SpringForce forceX = new SpringForce(0f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(0.72f);
        SpringForce forceY = new SpringForce(0f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(0.75f);
        SpringForce forceRot = new SpringForce(0f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(0.75f);
        SpringForce forceRotY = new SpringForce(0f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(0.75f);

        springX = new SpringAnimation(card, DynamicAnimation.TRANSLATION_X).setSpring(forceX);
        springY = new SpringAnimation(card, DynamicAnimation.TRANSLATION_Y).setSpring(forceY);
        springRot = new SpringAnimation(card, DynamicAnimation.ROTATION).setSpring(forceRot);
        springRotY = new SpringAnimation(card, DynamicAnimation.ROTATION_Y).setSpring(forceRotY);

        float threshold = getCommitThresholdPx();
        springX.addUpdateListener((animation, value, velocity) -> {
            float ratio = value / threshold;
            card.applySwipeProgress(ratio);
            updateBehindCardsProgress(Math.min(1f, Math.abs(ratio)));
            notifyDragProgress(ratio);
        });
        springX.addEndListener((animation, canceled, value, velocity) -> {
            if (!canceled) {
                card.resetOverlays();
                updateBehindCardsProgress(0f);
                notifyDragProgress(0f);
            }
        });

        springX.start();
        springY.start();
        springRot.start();
        springRotY.start();
    }

    private void cancelTopSprings() {
        if (springX != null) springX.cancel();
        if (springY != null) springY.cancel();
        if (springRot != null) springRot.cancel();
        if (springRotY != null) springRotY.cancel();
    }

    private void notifyDragProgress(float signedRatio) {
        if (listener != null) {
            listener.onDragProgress(signedRatio);
        }
    }

    private void layoutStackCards(float topDragProgress) {
        stackLayer.removeAllViews();
        for (int i = activeCards.size() - 1; i >= 0; i--) {
            PhotoCardView card = activeCards.get(i);
            if (i == 0) {
                card.setScaleX(1f);
                card.setScaleY(1f);
                card.setTranslationX(0f);
                card.setTranslationY(0f);
                card.setRotation(0f);
                card.setRotationY(0f);
                card.setAlpha(1f);
            } else {
                card.setRotationY(0f);
                applyDepthTransform(card, i, topDragProgress);
            }
            stackLayer.addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
    }

    private void updateBehindCardsProgress(float progress) {
        for (int i = 1; i < activeCards.size(); i++) {
            applyDepthTransform(activeCards.get(i), i, progress);
        }
    }

    /**
     * Applies physical print-stack depth: scale, vertical stagger, slight horizontal offset,
     * and subtle alternating rotation (-2.2° / +2.3°) that smoothly straightens as top card leaves.
     */
    private void applyDepthTransform(PhotoCardView card, int depthIndex, float topDragProgress) {
        float effectiveIndex = Math.max(0f, depthIndex - topDragProgress);
        float scale = 1f - effectiveIndex * STACK_SCALE_STEP;
        float ty = effectiveIndex * stackOffsetStepPx;

        float alpha;
        float rot;
        float tx;
        if (effectiveIndex <= 1f) {
            alpha = 1f - effectiveIndex * (1f - STACK_ALPHA_MID);
            rot = MID_REST_ROTATION * effectiveIndex;
            tx = midRestShiftPx * effectiveIndex;
        } else {
            float t = Math.min(1f, effectiveIndex - 1f);
            alpha = STACK_ALPHA_MID - t * (STACK_ALPHA_MID - STACK_ALPHA_BACK);
            rot = MID_REST_ROTATION + t * (BACK_REST_ROTATION - MID_REST_ROTATION);
            tx = midRestShiftPx + t * (backRestShiftPx - midRestShiftPx);
        }

        card.setScaleX(scale);
        card.setScaleY(scale);
        card.setTranslationX(tx);
        card.setTranslationY(ty);
        card.setRotation(rot);
        card.setAlpha(Math.max(0.4f, alpha));
    }

    private PhotoCardView obtainCard() {
        PhotoCardView recycled = pool.poll();
        if (recycled != null) {
            recycled.resetAll();
            return recycled;
        }
        PhotoCardView created = new PhotoCardView(getContext());
        created.setCameraDistance(created.getResources().getDisplayMetrics().density * 9000f);
        return created;
    }
}
