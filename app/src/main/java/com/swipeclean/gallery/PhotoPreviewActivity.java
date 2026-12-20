package com.swipeclean.gallery;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.ui.ZoomImageView;

/**
 * Full-screen pinch-to-zoom inspector when user taps a card to check photo detail/sharpness.
 */
public final class PhotoPreviewActivity extends Activity {
    public static final String EXTRA_PHOTO_ID = "photo_id";
    public static final String EXTRA_PHOTO_ORIENTATION = "photo_orientation";
    public static final String EXTRA_PHOTO_META = "photo_meta";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_preview);

        long photoId = getIntent().getLongExtra(EXTRA_PHOTO_ID, -1L);
        int orientation = getIntent().getIntExtra(EXTRA_PHOTO_ORIENTATION, 0);
        String meta = getIntent().getStringExtra(EXTRA_PHOTO_META);

        if (photoId < 0) {
            finish();
            return;
        }

        View topBar = findViewById(R.id.preview_top_bar);
        View hintPill = findViewById(R.id.txt_preview_hint);
        final int topBase = topBar.getPaddingTop();
        final int hintBaseBottom = ((ViewGroup.MarginLayoutParams) hintPill.getLayoutParams()).bottomMargin;

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.preview_root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            topBar.setPadding(
                    topBar.getPaddingLeft(),
                    topBase + bars.top,
                    topBar.getPaddingRight(),
                    topBar.getPaddingBottom());
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) hintPill.getLayoutParams();
            lp.bottomMargin = hintBaseBottom + bars.bottom;
            hintPill.setLayoutParams(lp);
            return insets;
        });

        TextView metaText = findViewById(R.id.txt_preview_meta);
        metaText.setText(meta != null ? meta : "");
        findViewById(R.id.btn_preview_back).setOnClickListener(v -> finish());

        ZoomImageView zoomView = findViewById(R.id.preview_zoom_image);
        zoomView.setOnTapListener(this::finish);

        PhotoItem stub = new PhotoItem(
                photoId,
                MediaRepository.uriForId(photoId).toString(),
                "",
                "",
                "",
                0L,
                0L,
                orientation,
                0,
                0);
        PhotoBitmapLoader.getInstance().loadAsync(this, stub, 2400, bitmap -> {
            if (bitmap != null && !isFinishing() && !isDestroyed()) {
                zoomView.setImageBitmap(bitmap);
            }
        });
    }
}
