package com.swipeclean.gallery.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;

/**
 * Lightweight zero-allocation shimmer TextView for subtle developer credit shine.
 */
public final class ShimmerTextView extends TextView {
    private static final int COLOR_BASE = 0xFF7B859A;
    private static final int COLOR_MID = 0xFFB8C4D8;
    private static final int COLOR_PEAK = 0xFFF4F6FA;

    private final Matrix shaderMatrix = new Matrix();
    private LinearGradient shimmerShader;
    private ValueAnimator animator;
    private float shimmerProgress = 0f;

    public ShimmerTextView(Context context) {
        this(context, null);
    }

    public ShimmerTextView(Context context, AttributeSet attrs) {
        this(context, attrs, android.R.attr.textViewStyle);
    }

    public ShimmerTextView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0) {
            float bandWidth = Math.max(80f, w * 0.55f);
            shimmerShader = new LinearGradient(
                    0f, 0f, bandWidth, 0f,
                    new int[]{COLOR_BASE, COLOR_MID, COLOR_PEAK, COLOR_MID, COLOR_BASE},
                    new float[]{0f, 0.32f, 0.5f, 0.68f, 1f},
                    Shader.TileMode.CLAMP);
            updateShaderTransform();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startShimmer();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopShimmer();
        super.onDetachedFromWindow();
    }

    private void startShimmer() {
        if (animator != null) {
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(2600L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.RESTART);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            shimmerProgress = (float) a.getAnimatedValue();
            updateShaderTransform();
            invalidate();
        });
        animator.start();
    }

    private void stopShimmer() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private void updateShaderTransform() {
        int w = getWidth();
        if (shimmerShader == null || w <= 0) {
            return;
        }
        float dx = -w * 0.65f + shimmerProgress * (w * 2.3f);
        shaderMatrix.setTranslate(dx, 0f);
        shimmerShader.setLocalMatrix(shaderMatrix);
        getPaint().setShader(shimmerShader);
    }
}
