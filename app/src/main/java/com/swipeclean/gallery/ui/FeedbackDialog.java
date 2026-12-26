package com.swipeclean.gallery.ui;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.OfflineCrashReporter;

/**
 * Offline diagnostic log copier and GitHub Issue launcher (opens browser via Intent with zero
 * INTERNET permission inside SnapSort). Shows automatically after an unexpected crash or when the
 * user taps Report Bug inside Folders & Sort.
 */
public final class FeedbackDialog {
    public interface Handle {
        boolean isShowing();
        void dismissImmediate();
    }

    private FeedbackDialog() {}

    public static Handle show(
            Context context,
            boolean crashRecovery,
            WorkspaceMode workspaceMode,
            String reportText,
            boolean privacyScreenEnabled,
            Runnable onDismissed) {
        final boolean[] dismissing = new boolean[]{false};
        final View[] sheetHolder = new View[1];
        final boolean[] tabletHolder = new boolean[]{false};
        final Dialog[] dialogHolder = new Dialog[1];

        Runnable dismissAnimated = () -> {
            if (dismissing[0] || dialogHolder[0] == null || !dialogHolder[0].isShowing()) {
                return;
            }
            dismissing[0] = true;
            View sheet = sheetHolder[0];
            sheet.animate().cancel();
            if (tabletHolder[0]) {
                sheet.animate()
                        .scaleX(0.94f)
                        .scaleY(0.94f)
                        .alpha(0f)
                        .setDuration(170L)
                        .setInterpolator(new DecelerateInterpolator(1.3f))
                        .withEndAction(() -> {
                            if (dialogHolder[0].isShowing()) {
                                dialogHolder[0].dismiss();
                            }
                        })
                        .start();
            } else {
                float slideDist = Math.max(sheet.getHeight(), 300f);
                sheet.animate()
                        .translationY(slideDist)
                        .alpha(0f)
                        .setDuration(180L)
                        .setInterpolator(new DecelerateInterpolator(1.3f))
                        .withEndAction(() -> {
                            if (dialogHolder[0].isShowing()) {
                                dialogHolder[0].dismiss();
                            }
                        })
                        .start();
            }
        };

        Dialog dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @SuppressWarnings("deprecation")
            @Override
            public void onBackPressed() {
                dismissAnimated.run();
            }
        };
        dialogHolder[0] = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View backdrop = LayoutInflater.from(context).inflate(R.layout.dialog_feedback, null);
        View sheetRoot = backdrop.findViewById(R.id.feedback_sheet_root);
        sheetHolder[0] = sheetRoot;
        dialog.setContentView(backdrop);

        int sheetMaxW = context.getResources().getDimensionPixelSize(R.dimen.sheet_max_width);
        boolean isTabletMode = sheetMaxW > 0;
        tabletHolder[0] = isTabletMode;
        GlassEffectHelper.applySheetGloss(sheetRoot, 20f, !isTabletMode);
        if (isTabletMode) {
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) sheetRoot.getLayoutParams();
            slp.width = Math.min(sheetMaxW, context.getResources().getDisplayMetrics().widthPixels
                    - Math.round(32f * context.getResources().getDisplayMetrics().density));
            slp.gravity = Gravity.CENTER;
            sheetRoot.setLayoutParams(slp);
        }

        Window w = dialog.getWindow();
        if (w != null) {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (privacyScreenEnabled) {
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                w.setNavigationBarContrastEnforced(false);
                w.setStatusBarContrastEnforced(false);
            }
            w.setDimAmount(0.56f);
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        final int baseBottom = sheetRoot.getPaddingBottom();
        final int baseLeft = sheetRoot.getPaddingLeft();
        final int baseTop = sheetRoot.getPaddingTop();
        final int baseRight = sheetRoot.getPaddingRight();
        if (!isTabletMode) {
            ViewCompat.setOnApplyWindowInsetsListener(sheetRoot, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(
                        baseLeft + bars.left,
                        baseTop,
                        baseRight + bars.right,
                        baseBottom + bars.bottom);
                return insets;
            });
        }

        int accent = crashRecovery
                ? context.getColor(R.color.delete_coral)
                : resolveAccent(context, workspaceMode);
        View badgeBox = sheetRoot.findViewById(R.id.feedback_badge_box);
        ImageView badgeIcon = sheetRoot.findViewById(R.id.feedback_badge_icon);
        TextView titleView = sheetRoot.findViewById(R.id.feedback_title_text);
        TextView subtitleView = sheetRoot.findViewById(R.id.feedback_subtitle_text);
        TextView logView = sheetRoot.findViewById(R.id.feedback_log_text);
        TextView btnCopy = sheetRoot.findViewById(R.id.btn_feedback_copy);
        TextView btnReport = sheetRoot.findViewById(R.id.btn_feedback_report);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(10f * context.getResources().getDisplayMetrics().density);
        badgeBg.setColor(Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent)));
        badgeBox.setBackground(badgeBg);
        badgeIcon.setColorFilter(accent);

        titleView.setText(crashRecovery ? R.string.crash_title : R.string.feedback_title);
        subtitleView.setText(crashRecovery ? R.string.crash_subtitle : R.string.feedback_subtitle);
        final String safeLog = OfflineCrashReporter.sanitizeDiagnosticText(reportText);
        logView.setText(safeLog);

        GlassEffectHelper.attachMorphingPress(btnCopy, 12f, 9f);
        GlassEffectHelper.applyTonalChip(btnCopy, false, accent);
        btnCopy.setOnClickListener(v -> {
            copyToClipboard(context, safeLog);
            Toast.makeText(context, R.string.feedback_copied_toast, Toast.LENGTH_SHORT).show();
        });

        GlassEffectHelper.attachMorphingPress(btnReport, 12f, 9f);
        GlassEffectHelper.applyGemCtaGloss(btnReport, 12f, accent);
        btnReport.setTextColor(crashRecovery ? Color.WHITE : context.getColor(R.color.bg_obsidian));
        btnReport.setOnClickListener(v -> {
            copyToClipboard(context, safeLog);
            Toast.makeText(context, R.string.feedback_copied_toast, Toast.LENGTH_SHORT).show();
            if (crashRecovery) {
                OfflineCrashReporter.clearPendingCrashReport(context);
            }
            openIssuesInBrowser(context);
            dismissAnimated.run();
        });

        if (!isTabletMode) {
            attachSwipeDown(context, sheetRoot, sheetRoot, dismissing, dismissAnimated);
            View header = sheetRoot.findViewById(R.id.feedback_header);
            if (header != null) {
                attachSwipeDown(context, header, sheetRoot, dismissing, dismissAnimated);
            }
        }

        backdrop.setOnClickListener(v -> dismissAnimated.run());
        final OnBackInvokedCallback predictiveBack;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            predictiveBack = dismissAnimated::run;
            dialog.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    predictiveBack);
        } else {
            predictiveBack = null;
        }
        dialog.setOnDismissListener(d -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && predictiveBack != null) {
                dialog.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(predictiveBack);
            }
            if (crashRecovery) {
                OfflineCrashReporter.clearPendingCrashReport(context);
            }
            if (onDismissed != null) {
                onDismissed.run();
            }
        });

        if (isTabletMode) {
            sheetRoot.setScaleX(0.93f);
            sheetRoot.setScaleY(0.93f);
            sheetRoot.setAlpha(0f);
            sheetRoot.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        } else {
            sheetRoot.setTranslationY(240f);
            sheetRoot.setAlpha(0.6f);
            sheetRoot.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }

        dialog.show();
        return new Handle() {
            @Override
            public boolean isShowing() {
                return dialog.isShowing();
            }

            @Override
            public void dismissImmediate() {
                dismissing[0] = true;
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            }
        };
    }

    private static void copyToClipboard(Context context, String text) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("SnapSort Diagnostics", text));
        }
    }

    private static void openIssuesInBrowser(Context context) {
        try {
            Intent intent = new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(OfflineCrashReporter.GITHUB_BUG_REPORT_URL));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            context.startActivity(intent);
        } catch (Throwable ignored) {
            Toast.makeText(context, R.string.feedback_no_browser_toast, Toast.LENGTH_LONG).show();
        }
    }

    private static int resolveAccent(Context context, WorkspaceMode mode) {
        if (mode == WorkspaceMode.VIDEOS) return context.getColor(R.color.accent_cyan);
        if (mode == WorkspaceMode.DOCUMENTS) return context.getColor(R.color.accent_amber);
        return context.getColor(R.color.accent_violet);
    }

    private static void attachSwipeDown(
            Context context,
            View target,
            View sheetRoot,
            boolean[] dismissing,
            Runnable dismissAnimated) {
        final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        final float dismissThreshold = 80f * context.getResources().getDisplayMetrics().density;
        target.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            private float startX;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (dismissing[0]) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        startX = event.getRawX();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = event.getRawY() - startY;
                        float dx = event.getRawX() - startX;
                        if (!dragging && dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                            dragging = true;
                        }
                        if (dragging) {
                            sheetRoot.setTranslationY(Math.max(0f, dy));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            if (sheetRoot.getTranslationY() >= dismissThreshold
                                    && event.getActionMasked() == MotionEvent.ACTION_UP) {
                                dismissAnimated.run();
                            } else {
                                sheetRoot.animate()
                                        .translationY(0f)
                                        .setDuration(170L)
                                        .setInterpolator(new DecelerateInterpolator(1.6f))
                                        .start();
                            }
                            dragging = false;
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }
}
