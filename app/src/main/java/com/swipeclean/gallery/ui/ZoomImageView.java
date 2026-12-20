package com.swipeclean.gallery.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/**
 * Lightweight pinch-to-zoom, pan, and double-tap zoom ImageView for photo inspection.
 */
public final class ZoomImageView extends ImageView {
    public interface OnTapListener {
        void onSingleTap();
    }

    private static final float MIN_SCALE = 1f;
    private static final float MAX_SCALE = 4f;

    private final Matrix matrix = new Matrix();
    private final float[] matrixValues = new float[9];
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    private float currentScale = 1f;
    private int imageWidth;
    private int imageHeight;
    private OnTapListener tapListener;

    public ZoomImageView(Context context) {
        this(context, null);
    }

    public ZoomImageView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ZoomImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setScaleType(ScaleType.MATRIX);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float targetScale = currentScale * factor;
                if (targetScale < MIN_SCALE) {
                    factor = MIN_SCALE / currentScale;
                } else if (targetScale > MAX_SCALE) {
                    factor = MAX_SCALE / currentScale;
                }
                currentScale *= factor;
                matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                clampTranslation();
                setImageMatrix(matrix);
                return true;
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (currentScale > 1.02f) {
                    matrix.postTranslate(-distanceX, -distanceY);
                    clampTranslation();
                    setImageMatrix(matrix);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (currentScale > 1.5f) {
                    fitToView();
                } else {
                    float target = 2.5f;
                    float factor = target / currentScale;
                    currentScale = target;
                    matrix.postScale(factor, factor, e.getX(), e.getY());
                    clampTranslation();
                    setImageMatrix(matrix);
                }
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (tapListener != null) {
                    tapListener.onSingleTap();
                }
                return true;
            }
        });
    }

    public void setOnTapListener(OnTapListener listener) {
        this.tapListener = listener;
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        if (bm != null) {
            imageWidth = bm.getWidth();
            imageHeight = bm.getHeight();
            fitToView();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (imageWidth > 0 && imageHeight > 0) {
            fitToView();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        boolean handled = scaleDetector.onTouchEvent(event);
        handled = gestureDetector.onTouchEvent(event) || handled;
        return handled || super.onTouchEvent(event);
    }

    private void fitToView() {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0 || imageWidth <= 0 || imageHeight <= 0) {
            return;
        }
        matrix.reset();
        RectF src = new RectF(0, 0, imageWidth, imageHeight);
        RectF dst = new RectF(0, 0, viewW, viewH);
        matrix.setRectToRect(src, dst, Matrix.ScaleToFit.CENTER);
        currentScale = 1f;
        setImageMatrix(matrix);
    }

    private void clampTranslation() {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0 || imageWidth <= 0 || imageHeight <= 0) {
            return;
        }
        RectF bounds = new RectF(0, 0, imageWidth, imageHeight);
        matrix.mapRect(bounds);

        float dx = 0f;
        float dy = 0f;
        if (bounds.width() <= viewW) {
            dx = (viewW - bounds.width()) / 2f - bounds.left;
        } else if (bounds.left > 0) {
            dx = -bounds.left;
        } else if (bounds.right < viewW) {
            dx = viewW - bounds.right;
        }

        if (bounds.height() <= viewH) {
            dy = (viewH - bounds.height()) / 2f - bounds.top;
        } else if (bounds.top > 0) {
            dy = -bounds.top;
        } else if (bounds.bottom < viewH) {
            dy = viewH - bounds.bottom;
        }
        matrix.postTranslate(dx, dy);
        matrix.getValues(matrixValues);
    }
}
