package com.swipeclean.gallery.ui;

import android.app.Dialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.provider.MediaStore;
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
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.util.FormatUtils;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/**
 * Clean Material 3 file inspector and Share bottom sheet triggered by swiping up on the top card.
 */
public final class ItemDetailsDialog {
    public interface Handle {
        boolean isShowing();
        void dismissImmediate();
    }

    private ItemDetailsDialog() {}

    public static Handle show(
            Context context,
            ExecutorService ioExecutor,
            Handler mainHandler,
            WorkspaceMode workspaceMode,
            PhotoItem item,
            boolean privacyScreenEnabled,
            Runnable onPreviewRequested,
            Runnable onDismissed) {
        if (item == null) {
            return null;
        }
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

        View backdrop = LayoutInflater.from(context).inflate(R.layout.dialog_item_details, null);
        View sheetRoot = backdrop.findViewById(R.id.details_sheet_root);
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

        bindDetailsContent(context, sheetRoot, workspaceMode, item);
        resolveLocationAsync(context, ioExecutor, mainHandler, dialog, sheetRoot, item);

        TextView btnOpen = sheetRoot.findViewById(R.id.btn_details_open);
        View btnShare = sheetRoot.findViewById(R.id.btn_details_share);
        ImageView icShare = sheetRoot.findViewById(R.id.ic_details_share);
        TextView txtShare = sheetRoot.findViewById(R.id.txt_details_share);
        int accent = resolveAccent(context, workspaceMode);
        int onAccent = context.getColor(R.color.bg_obsidian);

        GlassEffectHelper.attachMorphingPress(btnOpen, 12f, 9f);
        GlassEffectHelper.applyTonalChip(btnOpen, false, accent);
        btnOpen.setOnClickListener(v -> {
            dismissing[0] = true;
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
            if (onPreviewRequested != null) {
                onPreviewRequested.run();
            }
        });

        GlassEffectHelper.attachMorphingPress(btnShare, 12f, 9f);
        GlassEffectHelper.applyGemCtaGloss(btnShare, 12f, accent);
        if (icShare != null) {
            icShare.setColorFilter(onAccent);
        }
        if (txtShare != null) {
            txtShare.setTextColor(onAccent);
        }
        btnShare.setOnClickListener(v -> shareItem(context, ioExecutor, mainHandler, dialog, item));

        if (!isTabletMode) {
            attachSwipeDown(context, sheetRoot, sheetRoot, dismissing, dismissAnimated);
            View header = sheetRoot.findViewById(R.id.details_header);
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

    private static void bindDetailsContent(
            Context context, View root, WorkspaceMode mode, PhotoItem item) {
        int accent = resolveAccent(context, mode);
        View badgeBox = root.findViewById(R.id.details_badge_box);
        ImageView badgeIcon = root.findViewById(R.id.details_badge_icon);
        TextView fileNameView = root.findViewById(R.id.details_file_name);
        TextView typePill = root.findViewById(R.id.details_type_pill);
        TextView folderVal = root.findViewById(R.id.details_val_folder);
        TextView sizeVal = root.findViewById(R.id.details_val_size);
        TextView dateVal = root.findViewById(R.id.details_val_date);
        View specsRow = root.findViewById(R.id.details_row_specs);
        TextView specsVal = root.findViewById(R.id.details_val_specs);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(10f * context.getResources().getDisplayMetrics().density);
        badgeBg.setColor(Color.argb(38, Color.red(accent), Color.green(accent), Color.blue(accent)));
        badgeBox.setBackground(badgeBg);
        badgeIcon.setColorFilter(accent);

        if (mode == WorkspaceMode.VIDEOS) {
            badgeIcon.setImageResource(R.drawable.ic_video);
        } else if (mode == WorkspaceMode.DOCUMENTS) {
            DocStyleHelper.DocVisualSpec spec = DocStyleHelper.resolve(context, item);
            badgeIcon.setImageResource(spec.iconRes);
        } else {
            badgeIcon.setImageResource(R.drawable.ic_photo_empty);
        }

        String safeName = SafeSecurityHelper.sanitizeFilename(item.displayName);
        fileNameView.setText(safeName.isEmpty() ? item.bucketName : safeName);

        String ext = item.fileExtension().toUpperCase(Locale.US);
        String typeLabel = ext.isEmpty()
                ? (mode == WorkspaceMode.VIDEOS ? "VIDEO" : (mode == WorkspaceMode.DOCUMENTS ? "DOC" : "PHOTO"))
                : ext;
        typePill.setText(typeLabel);
        typePill.setTextColor(accent);

        folderVal.setText(SafeSecurityHelper.sanitizeDisplayText(item.bucketName, 80, false));
        sizeVal.setText(FormatUtils.formatBytes(item.sizeBytes));

        if (item.dateAddedSeconds > 0L) {
            String formattedDate = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(item.dateAddedSeconds * 1000L));
            dateVal.setText(formattedDate);
        } else {
            dateVal.setText("—");
        }

        String specs = buildSpecsText(item);
        if (specs.isEmpty()) {
            specsRow.setVisibility(View.GONE);
        } else {
            specsRow.setVisibility(View.VISIBLE);
            specsVal.setText(specs);
        }
    }

    private static String buildSpecsText(PhotoItem item) {
        if (item.isVideo()) {
            String dur = item.durationMs > 0L ? FormatUtils.formatDurationMs(item.durationMs) : "";
            String dims = (item.width > 0 && item.height > 0) ? (item.width + " × " + item.height) : "";
            if (!dur.isEmpty() && !dims.isEmpty()) {
                return dur + " · " + dims;
            }
            return !dur.isEmpty() ? dur : dims;
        }
        if (item.isDocument()) {
            StringBuilder sb = new StringBuilder();
            if (item.pageCount > 0) {
                sb.append(item.pageCount).append(item.pageCount == 1 ? " page" : " pages");
            }
            if (item.mimeType != null && !item.mimeType.isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(SafeSecurityHelper.sanitizeDisplayText(item.mimeType, 48, false));
            }
            return sb.toString();
        }
        if (item.width > 0 && item.height > 0) {
            return item.width + " × " + item.height + " px";
        }
        return SafeSecurityHelper.sanitizeDisplayText(item.mimeType, 48, false);
    }

    private static void resolveLocationAsync(
            Context context,
            ExecutorService ioExecutor,
            Handler mainHandler,
            Dialog dialog,
            View root,
            PhotoItem item) {
        if (ioExecutor == null || mainHandler == null || item.contentUri.isEmpty()) {
            return;
        }
        View pathRow = root.findViewById(R.id.details_row_path);
        TextView pathVal = root.findViewById(R.id.details_val_path);
        ioExecutor.execute(() -> {
            String location = queryLocationLabel(context, item);
            if (location == null || location.isEmpty()) {
                return;
            }
            mainHandler.post(() -> {
                if (!dialog.isShowing()) {
                    return;
                }
                pathVal.setText(location);
                pathRow.setVisibility(View.VISIBLE);
            });
        });
    }

    private static String queryLocationLabel(Context context, PhotoItem item) {
        try {
            Uri uri = Uri.parse(item.contentUri);
            if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
                return SafeSecurityHelper.sanitizeDisplayText(uri.getPath(), 140, false);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && "content".equalsIgnoreCase(uri.getScheme())) {
                String[] projection = new String[]{MediaStore.MediaColumns.RELATIVE_PATH};
                try (Cursor cursor = context.getContentResolver().query(uri, projection, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        String rel = cursor.getString(0);
                        if (rel != null && !rel.trim().isEmpty()) {
                            return SafeSecurityHelper.sanitizeDisplayText(rel, 120, false);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static void shareItem(
            Context context,
            ExecutorService ioExecutor,
            Handler mainHandler,
            Dialog dialog,
            PhotoItem item) {
        if (item.contentUri.isEmpty()) {
            Toast.makeText(context, R.string.details_share_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        final String shareMime = resolveShareMime(item);
        ioExecutor.execute(() -> {
            Uri shareUri = SafeSecurityHelper.resolveShareableUriBlocking(
                    context, item.contentUri, SafeSecurityHelper.MAX_SAFE_APK_COPY_BYTES);
            mainHandler.post(() -> {
                if (shareUri == null) {
                    Toast.makeText(context, R.string.details_share_unavailable, Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    Intent sendIntent = new Intent(Intent.ACTION_SEND);
                    sendIntent.setType(shareMime);
                    sendIntent.putExtra(Intent.EXTRA_STREAM, shareUri);
                    sendIntent.setClipData(ClipData.newRawUri(null, shareUri));
                    sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                    context.startActivity(Intent.createChooser(
                            sendIntent, context.getString(R.string.details_share_title)));
                } catch (Throwable ignored) {
                    Toast.makeText(context, R.string.details_share_unavailable, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private static String resolveShareMime(PhotoItem item) {
        if (item.mimeType != null && !item.mimeType.trim().isEmpty()) {
            return SafeSecurityHelper.sanitizeDisplayText(item.mimeType, 64, false);
        }
        if (item.isVideo()) return "video/*";
        if (item.isDocument()) return "*/*";
        return "image/*";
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
