package com.swipeclean.gallery;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.swipeclean.gallery.data.MediaRepository;
import com.swipeclean.gallery.data.PhotoBitmapLoader;
import com.swipeclean.gallery.data.SwipeStateStore;
import com.swipeclean.gallery.model.PhotoItem;
import com.swipeclean.gallery.model.WorkspaceMode;
import com.swipeclean.gallery.ui.DocStyleHelper;
import com.swipeclean.gallery.ui.GlassEffectHelper;
import com.swipeclean.gallery.ui.ZoomImageView;
import com.swipeclean.gallery.util.SafeSecurityHelper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-screen inspector for Photos (zoom), Videos (player + scrub bar),
 * PDFs (multi-page zoomable viewer), and other Documents.
 */
public final class PhotoPreviewActivity extends Activity {
    public static final String EXTRA_PHOTO_ID = "photo_id";
    public static final String EXTRA_PHOTO_ORIENTATION = "photo_orientation";
    public static final String EXTRA_PHOTO_META = "photo_meta";
    public static final String EXTRA_MEDIA_TYPE = "media_type";
    public static final String EXTRA_CONTENT_URI = "content_uri";
    public static final String EXTRA_MIME_TYPE = "mime_type";
    public static final String EXTRA_DISPLAY_NAME = "display_name";

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ZoomImageView zoomView;
    private VideoView videoView;
    private View pdfPager;
    private TextView txtPdfPageStatus;
    private View docCard;
    private ImageView docIcon;
    private TextView docBadge;
    private TextView docNameView;
    private TextView docSnippetView;

    private String docUri;
    private PhotoItem docStub;
    private String docFallbackMeta;
    private int pdfPageIndex = 0;
    private int pdfPageCount = 0;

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
        SafeSecurityHelper.applyPrivacyFlag(this, new SwipeStateStore(this).isPrivacyScreenEnabled());

        long photoId = getIntent().getLongExtra(EXTRA_PHOTO_ID, -1L);
        int orientation = getIntent().getIntExtra(EXTRA_PHOTO_ORIENTATION, 0);
        String meta = SafeSecurityHelper.sanitizeDisplayText(
                getIntent().getStringExtra(EXTRA_PHOTO_META), 255, false);
        String mediaTypeRaw = getIntent().getStringExtra(EXTRA_MEDIA_TYPE);
        String contentUri = getIntent().getStringExtra(EXTRA_CONTENT_URI);
        String mimeType = getIntent().getStringExtra(EXTRA_MIME_TYPE);
        String displayName = SafeSecurityHelper.sanitizeFilename(
                getIntent().getStringExtra(EXTRA_DISPLAY_NAME));

        WorkspaceMode mode = WorkspaceMode.IMAGES;
        if (mediaTypeRaw != null) {
            try {
                mode = WorkspaceMode.valueOf(mediaTypeRaw);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if ((contentUri == null || contentUri.isEmpty()) && photoId >= 0) {
            contentUri = MediaRepository.uriForId(mode, photoId).toString();
        }
        if (photoId < 0
                || contentUri == null
                || contentUri.isEmpty()
                || !SafeSecurityHelper.isSafeMediaUri(this, Uri.parse(contentUri))) {
            finish();
            return;
        }
        this.docUri = contentUri;

        View topBar = findViewById(R.id.preview_top_bar);
        View hintPill = findViewById(R.id.txt_preview_hint);
        pdfPager = findViewById(R.id.preview_pdf_pager);
        txtPdfPageStatus = findViewById(R.id.txt_pdf_page_status);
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
            ViewGroup.MarginLayoutParams plp = (ViewGroup.MarginLayoutParams) pdfPager.getLayoutParams();
            plp.bottomMargin = hintBaseBottom + bars.bottom;
            pdfPager.setLayoutParams(plp);
            return insets;
        });

        TextView metaText = findViewById(R.id.txt_preview_meta);
        metaText.setText(meta != null ? meta : "");
        findViewById(R.id.btn_preview_back).setOnClickListener(v -> finish());

        zoomView = findViewById(R.id.preview_zoom_image);
        videoView = findViewById(R.id.preview_video_view);
        docCard = findViewById(R.id.preview_doc_card);
        docIcon = findViewById(R.id.preview_doc_icon);
        docBadge = findViewById(R.id.txt_preview_doc_badge);
        docNameView = findViewById(R.id.txt_preview_doc_name);
        docSnippetView = findViewById(R.id.txt_preview_doc_snippet);
        TextView btnOpenExternal = findViewById(R.id.btn_preview_open_external);
        GlassEffectHelper.attachMorphingPress(btnOpenExternal, 12f, 9f);
        GlassEffectHelper.applyDarkGloss(btnOpenExternal, 12f, getColor(R.color.accent_amber), true);
        GlassEffectHelper.applySheetGloss(docCard, 18f, false);
        GlassEffectHelper.applyDarkGloss(pdfPager, 12f, Color.WHITE, false);
        GlassEffectHelper.applyDarkGloss(hintPill, 10f, Color.WHITE, false);

        if (mode == WorkspaceMode.VIDEOS) {
            zoomView.setVisibility(View.GONE);
            hintPill.setVisibility(View.GONE);
            videoView.setVisibility(View.VISIBLE);
            MediaController controller = new MediaController(this);
            controller.setAnchorView(videoView);
            videoView.setMediaController(controller);
            videoView.setVideoURI(Uri.parse(contentUri));
            videoView.setOnPreparedListener(mp -> {
                mp.setLooping(true);
                videoView.start();
            });
            videoView.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "Cannot play video", Toast.LENGTH_SHORT).show();
                finish();
                return true;
            });
            return;
        }

        PhotoItem stub = new PhotoItem(
                photoId,
                contentUri,
                displayName != null ? displayName : "",
                "",
                "",
                0L,
                0L,
                orientation,
                0,
                0,
                mode,
                0L,
                mimeType != null ? mimeType : "",
                0,
                "");

        this.docStub = stub;
        this.docFallbackMeta = meta != null ? meta : "";

        if (mode == WorkspaceMode.DOCUMENTS) {
            btnOpenExternal.setVisibility(View.VISIBLE);
            final String launchUri = contentUri;
            final String launchMime = mimeType;
            btnOpenExternal.setOnClickListener(v -> openExternally(launchUri, launchMime));

            if (stub.isPdf()) {
                zoomView.setOnTapListener(this::finish);
                hintPill.setVisibility(View.GONE);
                loadPdfPage(0);
                ioExecutor.execute(() -> {
                    PhotoBitmapLoader.PdfInspectResult res =
                            PhotoBitmapLoader.inspectPdf(this, stub);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (res.locked) {
                            showPreviewDocCard(stub, DocStyleHelper.resolveLockedPdf(this));
                            return;
                        }
                        if (res.pageCount > 1) {
                            pdfPageCount = res.pageCount;
                            pdfPager.setVisibility(View.VISIBLE);
                            updatePdfStatus();
                        }
                    });
                });
                findViewById(R.id.btn_pdf_prev).setOnClickListener(v -> {
                    if (pdfPageIndex > 0) {
                        loadPdfPage(pdfPageIndex - 1);
                    }
                });
                findViewById(R.id.btn_pdf_next).setOnClickListener(v -> {
                    if (pdfPageCount > 0 && pdfPageIndex < pdfPageCount - 1) {
                        loadPdfPage(pdfPageIndex + 1);
                    }
                });
            } else {
                hintPill.setVisibility(View.GONE);
                DocStyleHelper.DocVisualSpec spec = DocStyleHelper.resolve(this, stub);
                showPreviewDocCard(stub, spec);
                if (stub.isApk()) {
                    PhotoBitmapLoader.getInstance().loadApkInfoAsync(this, stub, info -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (info.hasIcon()) {
                            docIcon.clearColorFilter();
                            docIcon.setImageBitmap(info.icon);
                        }
                        StringBuilder label = new StringBuilder();
                        if (!info.appLabel.isEmpty()) label.append(info.appLabel);
                        if (!info.versionName.isEmpty()) {
                            if (label.length() > 0) label.append(" · ");
                            label.append("v").append(info.versionName);
                        }
                        if (label.length() > 0) {
                            docSnippetView.setText(label.toString());
                            docSnippetView.setVisibility(View.VISIBLE);
                        }
                    });
                } else if (stub.isTextReadable()) {
                    ioExecutor.execute(() -> {
                        String snippet = MediaRepository.readTextSnippet(this, stub);
                        if (!snippet.isEmpty()) {
                            mainHandler.post(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    docSnippetView.setText(snippet);
                                    docSnippetView.setVisibility(View.VISIBLE);
                                }
                            });
                        }
                    });
                }
            }
            return;
        }

        // Default IMAGES pinch-to-zoom preview
        zoomView.setOnTapListener(this::finish);
        PhotoBitmapLoader.getInstance().loadAsync(this, stub, 2400, bitmap -> {
            if (bitmap != null && !isFinishing() && !isDestroyed()) {
                zoomView.setImageBitmap(bitmap);
            }
        });
    }

    private void showPreviewDocCard(PhotoItem stub, DocStyleHelper.DocVisualSpec spec) {
        zoomView.setVisibility(View.GONE);
        pdfPager.setVisibility(View.GONE);
        docCard.setVisibility(View.VISIBLE);
        docIcon.setImageResource(spec.iconRes);
        docIcon.setColorFilter(spec.accentColor);
        docBadge.setText(spec.pillText);
        docBadge.setTextColor(spec.accentColor);
        docBadge.setVisibility(View.VISIBLE);
        docNameView.setText(stub.displayName.isEmpty() ? docFallbackMeta : stub.displayName);
        if (!spec.defaultHint.isEmpty()) {
            docSnippetView.setText(spec.defaultHint);
            docSnippetView.setVisibility(View.VISIBLE);
        } else {
            docSnippetView.setVisibility(View.GONE);
        }
    }

    private void loadPdfPage(int pageIdx) {
        pdfPageIndex = pageIdx;
        updatePdfStatus();
        ioExecutor.execute(() -> {
            android.graphics.Bitmap bmp = PhotoBitmapLoader.renderPdfPage(this, docUri, pageIdx, 2000);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (bmp != null) {
                    zoomView.setImageBitmap(bmp);
                } else if (pageIdx == 0 && docStub != null) {
                    showPreviewDocCard(docStub, DocStyleHelper.resolveLockedPdf(this));
                }
            });
        });
    }

    private void updatePdfStatus() {
        if (pdfPageCount > 0) {
            txtPdfPageStatus.setText((pdfPageIndex + 1) + " / " + pdfPageCount);
        }
    }

    private void openExternally(String uriStr, String mimeType) {
        try {
            Uri rawUri = Uri.parse(uriStr);
            if (!SafeSecurityHelper.isSafeMediaUri(this, rawUri)) {
                Toast.makeText(this, "Blocked unsafe file URI", Toast.LENGTH_SHORT).show();
                return;
            }
            if ("file".equalsIgnoreCase(rawUri.getScheme())) {
                ioExecutor.execute(() -> {
                    Uri providerUri = SafeSecurityHelper.resolveShareableUriBlocking(
                            PhotoPreviewActivity.this, uriStr, SafeSecurityHelper.MAX_SAFE_APK_COPY_BYTES);
                    mainHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (providerUri != null) {
                            launchViewChooser(providerUri, mimeType);
                        } else {
                            Toast.makeText(PhotoPreviewActivity.this, "File too large or unavailable to share", Toast.LENGTH_SHORT).show();
                        }
                    });
                });
                return;
            }
            launchViewChooser(rawUri, mimeType);
        } catch (Throwable ignored) {
            Toast.makeText(this, "No app available to open file", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchViewChooser(Uri launchUri, String mimeType) {
        try {
            Intent viewIntent = new Intent(Intent.ACTION_VIEW);
            if (mimeType != null && !mimeType.isEmpty()) {
                viewIntent.setDataAndType(launchUri, mimeType);
            } else {
                viewIntent.setData(launchUri);
            }
            viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(viewIntent, getString(R.string.preview_doc_open_external)));
        } catch (Throwable ignored) {
            Toast.makeText(this, "No app available to open file", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (videoView != null) {
            try {
                videoView.stopPlayback();
            } catch (Throwable ignored) {
            }
        }
        ioExecutor.shutdownNow();
    }
}
