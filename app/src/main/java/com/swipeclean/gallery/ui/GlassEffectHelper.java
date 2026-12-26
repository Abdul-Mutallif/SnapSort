package com.swipeclean.gallery.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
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
     * Resolves Material You wallpaper accent color on Android 12+ (API 31+) with clean fallback.
     * Used selectively on neutral surfaces while keeping Keep/Delete semantic colors crisp.
     */
    public static int resolveMaterialYouAccent(Context context, int fallbackColor) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return fallbackColor;
        }
        try {
            return context.getColor(android.R.color.system_accent1_200);
        } catch (Throwable ignored) {
            return fallbackColor;
        }
    }

    /**
     * Attaches Material 3 Expressive corner-morphing + spring scale feedback to tactile controls.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attachMorphingPress(View view, float restCornerDp, float pressedCornerDp) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    animateSpringScale(v, 0.94f, SpringForce.DAMPING_RATIO_NO_BOUNCY, SpringForce.STIFFNESS_HIGH);
                    animateCornerMorph(v, pressedCornerDp, 120L);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    animateSpringScale(v, 1f, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY, SpringForce.STIFFNESS_MEDIUM);
                    animateCornerMorph(v, restCornerDp, 210L);
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static void animateCornerMorph(View view, float targetCornerDp, long durationMs) {
        GlossGlassDrawable gd = unwrapGlossDrawable(view.getBackground());
        if (gd == null) {
            return;
        }
        float start = gd.getCornerRadiusDp();
        if (Math.abs(start - targetCornerDp) < 0.25f) {
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(start, targetCornerDp);
        anim.setDuration(durationMs);
        anim.setInterpolator(new DecelerateInterpolator(1.5f));
        anim.addUpdateListener(a -> gd.setCornerRadiusDp((float) a.getAnimatedValue()));
        anim.start();
    }

    private static int blendOver(int baseColor, int tintColor, float alphaRatio) {
        float inv = 1f - alphaRatio;
        int r = Math.min(255, Math.round(Color.red(baseColor) * inv + Color.red(tintColor) * alphaRatio));
        int g = Math.min(255, Math.round(Color.green(baseColor) * inv + Color.green(tintColor) * alphaRatio));
        int b = Math.min(255, Math.round(Color.blue(baseColor) * inv + Color.blue(tintColor) * alphaRatio));
        return Color.rgb(r, g, b);
    }

    /**
     * Clean Material 3 chip modeled after PdfReaderPro SortOptionChip:
     * flat #242329 unselected chip -> soft 12% accent fill + clean accent border when active.
     */
    public static void applyTonalChip(View view, boolean selected, int accentColor) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        if (selected) {
            int fill = blendOver(0xFF141318, accentColor, 0.16f);
            GlossGlassDrawable base = new GlossGlassDrawable(
                    d, 10f, false, false,
                    new int[]{fill, fill, fill},
                    0, accentColor, 140,
                    0.0f, 0, false);
            attachBackground(view, base, 10f, false, false,
                    Color.argb(44, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)), true);
            return;
        }
        int fill = 0xFF242329;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, 10f, false, false,
                new int[]{fill, fill, fill},
                0, Color.TRANSPARENT, 0,
                0.0f, 0, false);
        attachBackground(view, base, 10f, false, false, Color.argb(24, 255, 255, 255), true);
    }

    /**
     * Clean Material 3 Folder card modeled after PdfReaderPro FolderItem:
     * flat #141318 card when unselected, subtle 12% soft accent wash + border when selected.
     */
    public static void applyTonalFolderRow(View view, boolean selected, int accentColor) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        if (selected) {
            view.setBackground(createTintedDarkGlossDrawable(d, 14f, accentColor, true));
            return;
        }
        int fill = 0xFF141318;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, 14f, false, false,
                new int[]{fill, fill, fill},
                0, Color.TRANSPARENT, 0,
                0.0f, 0, false);
        attachBackground(view, base, 14f, false, false, Color.argb(22, 255, 255, 255), true);
    }

    /**
     * Clean Material 3 tonal action button inside bottom dock:
     * 16% soft accent wash when tinted (Keep/Delete), solid #242329 when neutral (Undo).
     */
    public static void applyActionWellMatte(View view, float cornerDp, int accentColor, boolean tinted) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int fill = tinted ? blendOver(0xFF1A191F, accentColor, 0.16f) : 0xFF242329;
        int strokeColor = tinted ? accentColor : Color.TRANSPARENT;
        int strokeAlpha = tinted ? 86 : 0;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, false,
                new int[]{fill, fill, fill}, 0, strokeColor, strokeAlpha,
                0.0f, 0, false);
        int ripple = tinted
                ? Color.argb(46, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                : Color.argb(26, 255, 255, 255);
        view.setBackground(wrapRipple(d, base, cornerDp, false, false, ripple));
    }

    /**
     * Builds a clean Material 3 tonal surface container with subtle soft accent fill.
     */
    public static Drawable createTintedGlassBackground(
            float density, int accentColor, float cornerRadiusDp) {
        return createTintedDarkGlossDrawable(density, cornerRadiusDp, accentColor, false);
    }

    public static void applyDarkGloss(View view, float cornerDp, int accentBounceColor, boolean clickable) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        boolean isDock = accentBounceColor == 0;
        int fill = isDock ? 0xFF141318 : (clickable ? 0xFF1A191F : 0xFF141318);
        int strokeColor = 0xFF2E2D36;
        int strokeAlpha = (isDock || !clickable) ? 255 : 0;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, false,
                new int[]{fill, fill, fill},
                0, strokeColor, strokeAlpha,
                0.0f, 0, false);
        attachBackground(view, base, cornerDp, false, false, Color.argb(28, 255, 255, 255), clickable);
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
        int fill = blendOver(0xFF141318, accentColor, 0.14f);
        GlossGlassDrawable base = new GlossGlassDrawable(
                density, cornerDp, false, false,
                new int[]{fill, fill, fill}, 0, accentColor, 110, 0.0f, 0, false);
        if (!clickable) {
            return base;
        }
        return wrapRipple(density, base, cornerDp, false, false,
                Color.argb(44, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
    }

    public static void applyGemCtaGloss(View view, float cornerDp, int accentColor) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int solid = Color.rgb(Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, false,
                new int[]{solid, solid, solid}, 0, Color.TRANSPARENT, 0, 0.0f, 0, false);
        view.setBackground(wrapRipple(d, base, cornerDp, false, false, Color.argb(46, 255, 255, 255)));
    }

    public static void applyOvalOrbGloss(View view, int accentColor, boolean tinted) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int fill = tinted ? blendOver(0xFF141318, accentColor, 0.15f) : 0xFF242329;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, 0f, true, false,
                new int[]{fill, fill, fill}, 0, tinted ? accentColor : Color.TRANSPARENT, tinted ? 86 : 0,
                0.0f, 0, false);
        int ripple = tinted
                ? Color.argb(44, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                : Color.argb(28, 255, 255, 255);
        view.setBackground(wrapRipple(d, base, 0f, true, false, ripple));
    }

    public static void applySheetGloss(View view, float cornerDp, boolean topCornersOnly) {
        if (view == null) return;
        float d = view.getResources().getDisplayMetrics().density;
        int fill = 0xFF0F0E14;
        GlossGlassDrawable base = new GlossGlassDrawable(
                d, cornerDp, false, topCornersOnly,
                new int[]{fill, fill, fill}, 0, 0xFF2E2D36, topCornersOnly ? 0 : 255, 0.0f, 0, false);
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

    private static volatile BitmapShader cachedMatteNoiseShader;

    private static BitmapShader getMatteNoiseShader() {
        BitmapShader existing = cachedMatteNoiseShader;
        if (existing != null) {
            return existing;
        }
        synchronized (GlassEffectHelper.class) {
            if (cachedMatteNoiseShader != null) {
                return cachedMatteNoiseShader;
            }
            final int size = 96;
            int[] pixels = new int[size * size];
            int state = 0x5EEDBEEF;
            for (int i = 0; i < pixels.length; i++) {
                state ^= state << 13;
                state ^= state >>> 17;
                state ^= state << 5;
                int bucket = (state >>> 24) & 0xFF;
                if (bucket < 86) {
                    int a = 10 + ((state >>> 8) & 0x07);
                    pixels[i] = Color.argb(a, 255, 255, 255);
                } else if (bucket < 172) {
                    int a = 12 + ((state >>> 12) & 0x09);
                    pixels[i] = Color.argb(a, 0, 0, 0);
                } else {
                    pixels[i] = Color.TRANSPARENT;
                }
            }
            Bitmap noise = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
            BitmapShader shader = new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            cachedMatteNoiseShader = shader;
            return shader;
        }
    }

    /**
     * Custom frosted obsidian matte shader supporting procedural bead-blasted micro-grain,
     * overhead diffused edges, Material 3 live corner morphing, and velvet tinted washes.
     */
    public static final class GlossGlassDrawable extends Drawable {
        private final float density;
        private float requestedCornerDp;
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
        private final Paint noisePaint = new Paint();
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
            noisePaint.setStyle(Paint.Style.FILL);
            noisePaint.setShader(getMatteNoiseShader());
            lipPaint.setStyle(Paint.Style.FILL);
            outerRimPaint.setStyle(Paint.Style.STROKE);
            outerRimPaint.setStrokeWidth(0.75f * density);
            innerRingPaint.setStyle(Paint.Style.STROKE);
            innerRingPaint.setStrokeWidth(0.75f * density);
            gleamPaint.setStyle(Paint.Style.FILL);
            pressPaint.setStyle(Paint.Style.FILL);
            pressPaint.setColor(Color.argb(14, 255, 255, 255));
        }

        public float getCornerRadiusDp() {
            return requestedCornerDp;
        }

        public void setCornerRadiusDp(float cornerDp) {
            if (Math.abs(cornerDp - this.requestedCornerDp) < 0.05f) {
                return;
            }
            this.requestedCornerDp = Math.max(0f, cornerDp);
            Rect b = getBounds();
            if (b.width() > 0 && b.height() > 0) {
                rebuildGeometryAndShaders(b);
            }
            invalidateSelf();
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

            float strokeHalf = (0.75f * density) * 0.5f;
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

            if (bodyColors != null && bodyColors.length >= 3 && bodyColors[0] == bodyColors[2]) {
                bodyPaint.setShader(null);
                bodyPaint.setColor(bodyColors[0]);
            } else {
                bodyPaint.setShader(new LinearGradient(
                        0f, bounds.top, 0f, bounds.bottom,
                        bodyColors, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            }

            if (topLipAlpha > 0) {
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
            } else {
                lipPaint.setShader(null);
            }

            int bR = Color.red(bounceAccentColor);
            int bG = Color.green(bounceAccentColor);
            int bB = Color.blue(bounceAccentColor);
            if (rimTopWhiteAlpha == 0 && bounceAlpha > 0) {
                outerRimPaint.setShader(null);
                outerRimPaint.setStrokeWidth(1.1f * density);
                outerRimPaint.setColor(Color.argb(bounceAlpha, bR, bG, bB));
            } else if (rimTopWhiteAlpha > 0 || bounceAlpha > 0) {
                outerRimPaint.setStrokeWidth(0.9f * density);
                outerRimPaint.setShader(new LinearGradient(
                        0f, bounds.top, 0f, bounds.bottom,
                        new int[]{
                                Color.argb(rimTopWhiteAlpha, 255, 255, 255),
                                Color.argb(Math.max(4, rimTopWhiteAlpha / 3), 255, 255, 255),
                                Color.argb(bounceAlpha, bR, bG, bB)
                        },
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP));
            }

            innerRingPaint.setShader(null);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (b.width() != lastW || b.height() != lastH) {
                rebuildGeometryAndShaders(b);
            }

            canvas.drawPath(bodyPath, bodyPaint);

            if (topLipAlpha > 0) {
                canvas.save();
                canvas.clipPath(bodyPath);
                canvas.drawRect(b.left, b.top, b.right, b.bottom, lipPaint);
                canvas.restore();
            }

            if (drawInnerRing) {
                canvas.drawPath(innerPath, innerRingPaint);
            }
            if (rimTopWhiteAlpha > 0 || bounceAlpha > 0) {
                canvas.drawPath(bodyPath, outerRimPaint);
            }
        }

        @Override
        public boolean isStateful() {
            return false;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            return super.onStateChange(state);
        }

        @Override
        public void setAlpha(int alpha) {
            bodyPaint.setAlpha(alpha);
            noisePaint.setAlpha(alpha);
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

        @SuppressWarnings("deprecation")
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
