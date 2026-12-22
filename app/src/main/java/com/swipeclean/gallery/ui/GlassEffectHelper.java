package com.swipeclean.gallery.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.graphics.drawable.shapes.RoundRectShape;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.Arrays;

/**
 * Provides iOS 26 / ColorOS 17 "Liquid Glass" backdrop blur (API 31+ RenderEffect + clean fallback),
 * fluid SpringAnimation touch physics, and adaptive tablet max-width sizing.
 */
public final class GlassEffectHelper {
    private GlassEffectHelper() {}

    public static void applyLiveBackdropBlur(View view, float radiusPx) {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        if (radiusPx <= 0.5f) {
            view.setRenderEffect(null);
        } else {
            view.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP));
        }
    }

    public static void animateBackdropBlur(View view, boolean blurred, float maxRadiusPx) {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        float start = blurred ? 0f : maxRadiusPx;
        float end = blurred ? maxRadiusPx : 0f;
        ValueAnimator anim = ValueAnimator.ofFloat(start, end);
        anim.setDuration(blurred ? 220L : 180L);
        anim.setInterpolator(new DecelerateInterpolator(1.5f));
        anim.addUpdateListener(a -> applyLiveBackdropBlur(view, (float) a.getAnimatedValue()));
        anim.start();
    }

    public static void enableWindowBlurIfSupported(Window window, int radiusPx) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.setBlurBehindRadius(radiusPx);
            window.setAttributes(lp);
        } catch (Throwable ignored) {
            // Some OEMs disable window blur in battery saver mode; safe to ignore.
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachLiquidPress(View view) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    animateSpringScale(v, 0.94f, SpringForce.DAMPING_RATIO_NO_BOUNCY, SpringForce.STIFFNESS_HIGH);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    animateSpringScale(v, 1f, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY, SpringForce.STIFFNESS_MEDIUM);
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    public static void animateSpringScale(View view, float targetScale) {
        animateSpringScale(
                view,
                targetScale,
                SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY,
                SpringForce.STIFFNESS_MEDIUM);
    }

    public static void animateSpringScale(View view, float targetScale, float damping, float stiffness) {
        if (view == null) {
            return;
        }
        SpringAnimation sx = new SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale);
        sx.getSpring().setDampingRatio(damping).setStiffness(stiffness);
        sx.start();

        SpringAnimation sy = new SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale);
        sy.getSpring().setDampingRatio(damping).setStiffness(stiffness);
        sy.start();
    }

    public static void animateSpringTranslationX(
            View view, float targetTx, float damping, float stiffness) {
        if (view == null) {
            return;
        }
        SpringAnimation sx = new SpringAnimation(view, DynamicAnimation.TRANSLATION_X, targetTx);
        sx.getSpring().setDampingRatio(damping).setStiffness(stiffness);
        sx.start();
    }

    public static void staggerSpringIn(View view, int index) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return;
        }
        float offset = 14f * view.getResources().getDisplayMetrics().density;
        view.setTranslationY(offset);
        view.setAlpha(0f);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 26L)
                .setDuration(240L)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    public static void startAmbientFloat(View view, float dxDp, float dyDp, long durationMs) {
        if (view == null) {
            return;
        }
        float d = view.getResources().getDisplayMetrics().density;
        ObjectAnimator tx = ObjectAnimator.ofFloat(view, View.TRANSLATION_X, -dxDp * d, dxDp * d);
        ObjectAnimator ty = ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, dyDp * d, -dyDp * d);
        ObjectAnimator sx = ObjectAnimator.ofFloat(view, View.SCALE_X, 0.96f, 1.07f);
        ObjectAnimator sy = ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.96f, 1.07f);

        for (ObjectAnimator anim : new ObjectAnimator[]{tx, ty, sx, sy}) {
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new AccelerateDecelerateInterpolator());
        }
        tx.setDuration(durationMs);
        ty.setDuration(Math.round(durationMs * 1.18));
        sx.setDuration(Math.round(durationMs * 0.92));
        sy.setDuration(Math.round(durationMs * 0.92));

        AnimatorSet set = new AnimatorSet();
        set.playTogether(tx, ty, sx, sy);
        set.start();
    }

    /**
     * Builds a dark glossy glassmorphism pill/card tinted subtly with workspace accent color,
     * directional bevel stroke, top-lip crescent gloss, and inner double-refraction ring.
     */
    public static Drawable createTintedGlassBackground(
            float density, int accentColor, float cornerRadiusDp) {
        return createTintedDarkGlossDrawable(density, cornerRadiusDp, accentColor, false);
    }

    public static void applyDarkGloss(View view, float cornerDp, int accentBounceColor, boolean clickable) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int bounce = accentBounceColor == 0 ? Color.WHITE : accentBounceColor;
        int bounceAlpha = accentBounceColor == 0 ? 52 : 118;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, false,
                new int[]{Color.argb(206, 22, 29, 44), Color.argb(190, 12, 16, 26), Color.argb(206, 9, 12, 20)},
                96, bounce, bounceAlpha,
                0.24f, 44, true);
        attachBackground(view, base, cornerDp, false, false, Color.argb(46, 255, 255, 255), clickable);
    }

    public static void applyTintedDarkGloss(
            View view, float cornerDp, int accentColor, boolean clickable) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        Drawable dRaw = createTintedDarkGlossDrawable(d, cornerDp, accentColor, clickable);
        view.setBackground(dRaw);
    }

    private static Drawable createTintedDarkGlossDrawable(
            float density, float cornerDp, int accentColor, boolean clickable) {
        int r = Color.red(accentColor);
        int g = Color.green(accentColor);
        int b = Color.blue(accentColor);
        int[] bodyColors = new int[]{
                Color.argb(220, Math.min(255, 16 + Math.round(r * 0.17f)),
                        Math.min(255, 20 + Math.round(g * 0.17f)),
                        Math.min(255, 30 + Math.round(b * 0.17f))),
                Color.argb(204, Math.min(255, 10 + Math.round(r * 0.10f)),
                        Math.min(255, 13 + Math.round(g * 0.10f)),
                        Math.min(255, 20 + Math.round(b * 0.10f))),
                Color.argb(218, Math.min(255, 8 + Math.round(r * 0.13f)),
                        Math.min(255, 11 + Math.round(g * 0.13f)),
                        Math.min(255, 17 + Math.round(b * 0.13f)))
        };
        GlossGlassDrawable base = new GlossGlassDrawable(
                density, cornerDp, false, false,
                bodyColors, 115, accentColor, 165, 0.24f, 48, true);
        if (!clickable) {
            return base;
        }
        return wrapRipple(density, base, cornerDp, false, false, Color.argb(56, r, g, b));
    }

    public static void applyGemCtaGloss(View view, float cornerDp, int accentColor) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int r = Color.red(accentColor);
        int g = Color.green(accentColor);
        int b = Color.blue(accentColor);
        int[] bodyColors = new int[]{
                Color.argb(232, Math.min(255, Math.round(r * 1.06f) + 12),
                        Math.min(255, Math.round(g * 1.06f) + 12),
                        Math.min(255, Math.round(b * 1.06f) + 12)),
                Color.argb(226, r, g, b),
                Color.argb(236, Math.round(r * 0.78f), Math.round(g * 0.78f), Math.round(b * 0.78f))
        };
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, false,
                bodyColors, 150, Color.WHITE, 90, 0.28f, 66, true);
        view.setBackground(wrapRipple(d, base, cornerDp, false, false, Color.argb(68, 255, 255, 255)));
    }

    public static void applyOvalOrbGloss(View view, int accentColor, boolean tinted) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int r = Color.red(accentColor);
        int g = Color.green(accentColor);
        int b = Color.blue(accentColor);
        int[] bodyColors = tinted
                ? new int[]{
                        Color.argb(218, Math.min(255, 14 + Math.round(r * 0.20f)),
                                Math.min(255, 18 + Math.round(g * 0.20f)),
                                Math.min(255, 28 + Math.round(b * 0.20f))),
                        Color.argb(202, Math.min(255, 9 + Math.round(r * 0.11f)),
                                Math.min(255, 12 + Math.round(g * 0.11f)),
                                Math.min(255, 19 + Math.round(b * 0.11f))),
                        Color.argb(218, Math.min(255, 7 + Math.round(r * 0.14f)),
                                Math.min(255, 9 + Math.round(g * 0.14f)),
                                Math.min(255, 15 + Math.round(b * 0.14f)))
                }
                : new int[]{
                        Color.argb(210, 24, 31, 48),
                        Color.argb(196, 13, 18, 29),
                        Color.argb(212, 9, 13, 21)
                };
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, 0f, true, false,
                bodyColors, 125, tinted ? accentColor : Color.WHITE, tinted ? 175 : 70,
                0.35f, 54, true);
        int ripple = tinted ? Color.argb(60, r, g, b) : Color.argb(46, 255, 255, 255);
        view.setBackground(wrapRipple(d, base, 0f, true, false, ripple));
    }

    public static void applySheetGloss(View view, float cornerDp, boolean topCornersOnly) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int[] bodyColors = new int[]{
                Color.argb(212, 20, 26, 40),
                Color.argb(202, 12, 16, 26),
                Color.argb(216, 8, 11, 18)
        };
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, topCornersOnly,
                bodyColors, 108, Color.WHITE, 48, 0.14f, 34, true);
        view.setBackground(base);
    }

    public static void triggerGlossGleam(View view) {
        if (view == null) return;
        GlossGlassDrawable target = unwrapGlossDrawable(view.getBackground());
        if (target != null) {
            target.playGleam();
        }
    }

    private static GlossGlassDrawable unwrapGlossDrawable(Drawable d) {
        if (d instanceof GlossGlassDrawable) {
            return (GlossGlassDrawable) d;
        }
        if (d instanceof RippleDrawable) {
            RippleDrawable rd = (RippleDrawable) d;
            for (int i = 0; i < rd.getNumberOfLayers(); i++) {
                Drawable layer = rd.getDrawable(i);
                if (layer instanceof GlossGlassDrawable) {
                    return (GlossGlassDrawable) layer;
                }
            }
        }
        return null;
    }

    private static void attachBackground(
            View view,
            GlossGlassDrawable base,
            float cornerDp,
            boolean isOval,
            boolean topCornersOnly,
            int rippleColor,
            boolean clickable) {
        if (clickable) {
            float d = view.getResources().getDisplayMetrics().density;
            view.setBackground(wrapRipple(d, base, cornerDp, isOval, topCornersOnly, rippleColor));
        } else {
            view.setBackground(base);
        }
    }

    private static Drawable wrapRipple(
            float density,
            GlossGlassDrawable content,
            float cornerDp,
            boolean isOval,
            boolean topCornersOnly,
            int rippleColor) {
        ShapeDrawable mask;
        if (isOval) {
            mask = new ShapeDrawable(new OvalShape());
        } else {
            float r = cornerDp * density;
            float[] radii = topCornersOnly
                    ? new float[]{r, r, r, r, 0f, 0f, 0f, 0f}
                    : new float[]{r, r, r, r, r, r, r, r};
            mask = new ShapeDrawable(new RoundRectShape(radii, null, null));
        }
        mask.getPaint().setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    /**
     * Custom glossy glassmorphism shader supporting directional TL->BR bezel strokes,
     * sharp upper-lip specular reflections, inner double-refraction rings, and gleam sweeps.
     */
    public static final class GlossGlassDrawable extends Drawable {
        private final float density;
        private final float requestedCornerDp;
        private final boolean isOval;
        private final boolean topCornersOnly;
        private final int[] bodyColors;
        private final int rimTopWhiteAlpha;
        private final int bounceAccentColor;
        private final int bounceAlpha;
        private final float topLipFraction;
        private final int topLipAlpha;
        private final boolean drawInnerRing;

        private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gleamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path bodyPath = new Path();
        private final Path innerPath = new Path();
        private final RectF workRect = new RectF();
        private final float[] cornerRadii = new float[8];

        private boolean pressed = false;
        private float gleamPhase = -1f;
        private ValueAnimator gleamAnim;
        private int lastW = -1;
        private int lastH = -1;

        GlossGlassDrawable(
                float density,
                float requestedCornerDp,
                boolean isOval,
                boolean topCornersOnly,
                int[] bodyColors,
                int rimTopWhiteAlpha,
                int bounceAccentColor,
                int bounceAlpha,
                float topLipFraction,
                int topLipAlpha,
                boolean drawInnerRing) {
            this.density = density;
            this.requestedCornerDp = requestedCornerDp;
            this.isOval = isOval;
            this.topCornersOnly = topCornersOnly;
            this.bodyColors = bodyColors;
            this.rimTopWhiteAlpha = rimTopWhiteAlpha;
            this.bounceAccentColor = bounceAccentColor;
            this.bounceAlpha = bounceAlpha;
            this.topLipFraction = topLipFraction;
            this.topLipAlpha = topLipAlpha;
            this.drawInnerRing = drawInnerRing;

            bodyPaint.setStyle(Paint.Style.FILL);
            lipPaint.setStyle(Paint.Style.FILL);
            outerRimPaint.setStyle(Paint.Style.STROKE);
            outerRimPaint.setStrokeWidth(1.15f * density);
            innerRingPaint.setStyle(Paint.Style.STROKE);
            innerRingPaint.setStrokeWidth(0.8f * density);
            gleamPaint.setStyle(Paint.Style.FILL);
            pressPaint.setStyle(Paint.Style.FILL);
            pressPaint.setColor(Color.argb(24, 255, 255, 255));
        }

        public void playGleam() {
            if (gleamAnim != null) {
                gleamAnim.cancel();
            }
            gleamAnim = ValueAnimator.ofFloat(-0.45f, 1.45f);
            gleamAnim.setDuration(620L);
            gleamAnim.setInterpolator(new DecelerateInterpolator(1.3f));
            gleamAnim.addUpdateListener(a -> {
                gleamPhase = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            gleamAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    gleamPhase = -1f;
                    invalidateSelf();
                }
            });
            gleamAnim.start();
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            rebuildGeometryAndShaders(bounds);
        }

        private void rebuildGeometryAndShaders(Rect bounds) {
            int w = bounds.width();
            int h = bounds.height();
            if (w <= 0 || h <= 0) return;
            lastW = w;
            lastH = h;

            float strokeHalf = (1.15f * density) * 0.5f;
            float left = bounds.left + strokeHalf;
            float top = bounds.top + strokeHalf;
            float right = bounds.right - strokeHalf;
            float bottom = bounds.bottom - strokeHalf;

            float clampedRadius = Math.min(requestedCornerDp * density, Math.min(right - left, bottom - top) * 0.5f);
            bodyPath.reset();
            innerPath.reset();

            if (isOval) {
                workRect.set(left, top, right, bottom);
                bodyPath.addOval(workRect, Path.Direction.CW);
                float inset = 1.85f * density;
                workRect.set(left + inset, top + inset, right - inset, bottom - inset);
                innerPath.addOval(workRect, Path.Direction.CW);
            } else {
                if (topCornersOnly) {
                    cornerRadii[0] = clampedRadius; cornerRadii[1] = clampedRadius;
                    cornerRadii[2] = clampedRadius; cornerRadii[3] = clampedRadius;
                    cornerRadii[4] = 0f; cornerRadii[5] = 0f;
                    cornerRadii[6] = 0f; cornerRadii[7] = 0f;
                } else {
                    Arrays.fill(cornerRadii, clampedRadius);
                }
                workRect.set(left, top, right, bottom);
                bodyPath.addRoundRect(workRect, cornerRadii, Path.Direction.CW);

                float inset = 1.85f * density;
                float ir = Math.max(0f, clampedRadius - inset);
                if (topCornersOnly) {
                    cornerRadii[0] = ir; cornerRadii[1] = ir;
                    cornerRadii[2] = ir; cornerRadii[3] = ir;
                } else {
                    Arrays.fill(cornerRadii, ir);
                }
                workRect.set(left + inset, top + inset, right - inset, bottom - inset);
                innerPath.addRoundRect(workRect, cornerRadii, Path.Direction.CW);
            }

            bodyPaint.setShader(new LinearGradient(
                    0f, bounds.top, 0f, bounds.bottom,
                    bodyColors, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));

            float lipH = Math.max(12f * density, h * topLipFraction);
            lipPaint.setShader(new LinearGradient(
                    0f, bounds.top, 0f, bounds.top + lipH,
                    new int[]{
                            Color.argb(topLipAlpha, 255, 255, 255),
                            Color.argb(Math.max(4, topLipAlpha / 4), 255, 255, 255),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP));

            int bR = Color.red(bounceAccentColor);
            int bG = Color.green(bounceAccentColor);
            int bB = Color.blue(bounceAccentColor);
            outerRimPaint.setShader(new LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    new int[]{
                            Color.argb(rimTopWhiteAlpha, 255, 255, 255),
                            Color.argb(26, 255, 255, 255),
                            Color.argb(14, 255, 255, 255),
                            Color.argb(bounceAlpha, bR, bG, bB)
                    },
                    new float[]{0f, 0.36f, 0.72f, 1f},
                    Shader.TileMode.CLAMP));

            innerRingPaint.setShader(new LinearGradient(
                    0f, bounds.top, 0f, bounds.bottom,
                    new int[]{
                            Color.argb(38, 255, 255, 255),
                            Color.TRANSPARENT,
                            Color.argb(24, bR, bG, bB)
                    },
                    new float[]{0f, 0.40f, 1f},
                    Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (b.width() != lastW || b.height() != lastH) {
                rebuildGeometryAndShaders(b);
            }

            canvas.drawPath(bodyPath, bodyPaint);

            canvas.save();
            canvas.clipPath(bodyPath);
            canvas.drawRect(b.left, b.top, b.right, b.bottom, lipPaint);
            if (gleamPhase >= -0.4f && gleamPhase <= 1.5f) {
                float cx = b.left + b.width() * gleamPhase;
                float band = Math.max(48f * density, b.width() * 0.28f);
                gleamPaint.setShader(new LinearGradient(
                        cx - band, b.top, cx + band, b.bottom,
                        new int[]{Color.TRANSPARENT, Color.argb(46, 255, 255, 255), Color.TRANSPARENT},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                canvas.drawRect(b, gleamPaint);
            }
            if (pressed) {
                canvas.drawRect(b, pressPaint);
            }
            canvas.restore();

            if (drawInnerRing) {
                canvas.drawPath(innerPath, innerRingPaint);
            }
            canvas.drawPath(bodyPath, outerRimPaint);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean nowPressed = false;
            if (state != null) {
                for (int s : state) {
                    if (s == android.R.attr.state_pressed) {
                        nowPressed = true;
                        break;
                    }
                }
            }
            if (nowPressed != pressed) {
                pressed = nowPressed;
                invalidateSelf();
                return true;
            }
            return super.onStateChange(state);
        }

        @Override
        public void setAlpha(int alpha) {
            bodyPaint.setAlpha(alpha);
            lipPaint.setAlpha(alpha);
            outerRimPaint.setAlpha(alpha);
            innerRingPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            bodyPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                return;
            }
            if (isOval) {
                outline.setOval(b);
            } else {
                float r = Math.min(requestedCornerDp * density, Math.min(b.width(), b.height()) * 0.5f);
                if (topCornersOnly) {
                    outline.setRoundRect(b.left, b.top, b.right, b.bottom + Math.round(r), r);
                } else {
                    outline.setRoundRect(b, r);
                }
            }
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Applies responsive tablet/foldable max width while keeping phones full-width edge-to-edge.
     */
    public static void applyResponsiveMaxWidth(View target, int maxWidthPx, int horizontalMarginPx) {
        if (target == null) {
            return;
        }
        ViewGroup.LayoutParams lp = target.getLayoutParams();
        if (lp == null) {
            return;
        }
        int screenWidth = target.getResources().getDisplayMetrics().widthPixels;
        int desiredWidth = maxWidthPx > 0
                ? Math.min(maxWidthPx, Math.max(200, screenWidth - horizontalMarginPx * 2))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp.width != desiredWidth) {
            lp.width = desiredWidth;
            target.setLayoutParams(lp);
        }
    }
}
