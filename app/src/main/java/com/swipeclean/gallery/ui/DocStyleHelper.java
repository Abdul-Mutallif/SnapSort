package com.swipeclean.gallery.ui;

import android.content.Context;

import com.swipeclean.gallery.R;
import com.swipeclean.gallery.model.PhotoItem;

import java.util.Locale;

/**
 * Shared visual specification for Document cards, locked PDFs, Bin grid items, and Previews.
 */
public final class DocStyleHelper {
    public static final class DocVisualSpec {
        public final int iconRes;
        public final int accentColor;
        public final String pillText;
        public final String defaultHint;

        DocVisualSpec(int iconRes, int accentColor, String pillText, String defaultHint) {
            this.iconRes = iconRes;
            this.accentColor = accentColor;
            this.pillText = pillText;
            this.defaultHint = defaultHint;
        }
    }

    private DocStyleHelper() {}

    public static DocVisualSpec resolveLockedPdf(Context context) {
        return new DocVisualSpec(
                R.drawable.ic_lock,
                context.getResources().getColor(R.color.delete_coral, null),
                context.getString(R.string.doc_locked_pdf_pill),
                context.getString(R.string.doc_locked_pdf_hint));
    }

    public static DocVisualSpec resolve(Context context, PhotoItem item) {
        if (item == null) {
            return new DocVisualSpec(
                    R.drawable.ic_document,
                    context.getResources().getColor(R.color.accent_violet, null),
                    context.getString(R.string.doc_generic_badge),
                    context.getString(R.string.doc_generic_hint));
        }

        String ext = item.fileExtension().toUpperCase(Locale.US);
        String mime = item.mimeType != null ? item.mimeType.toLowerCase(Locale.US) : "";

        if (item.isApk()) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_apk_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_apk_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_apk,
                    context.getResources().getColor(R.color.keep_emerald, null),
                    pill,
                    context.getString(R.string.doc_apk_default_hint));
        }

        if ("DOC".equals(ext) || "DOCX".equals(ext) || "ODT".equals(ext) || "RTF".equals(ext)
                || mime.contains("msword")
                || mime.contains("wordprocessingml")
                || mime.contains("opendocument.text")) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_word_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_word_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_word,
                    context.getResources().getColor(R.color.doc_word_blue, null),
                    pill,
                    context.getString(R.string.doc_word_hint));
        }

        if ("XLS".equals(ext) || "XLSX".equals(ext) || "CSV".equals(ext) || "ODS".equals(ext)
                || mime.contains("ms-excel")
                || mime.contains("spreadsheetml")
                || mime.contains("opendocument.spreadsheet")
                || mime.contains("text/csv")) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_sheet_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_sheet_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_sheet,
                    context.getResources().getColor(R.color.keep_emerald, null),
                    pill,
                    context.getString(R.string.doc_sheet_hint));
        }

        if ("PPT".equals(ext) || "PPTX".equals(ext) || "ODP".equals(ext)
                || mime.contains("ms-powerpoint")
                || mime.contains("presentationml")
                || mime.contains("opendocument.presentation")) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_slides_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_slides_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_slides,
                    context.getResources().getColor(R.color.doc_slides_orange, null),
                    pill,
                    context.getString(R.string.doc_slides_hint));
        }

        if ("ZIP".equals(ext) || "RAR".equals(ext) || "7Z".equals(ext)
                || "TAR".equals(ext) || "GZ".equals(ext) || "BZ2".equals(ext)
                || mime.contains("zip")
                || mime.contains("rar")
                || mime.contains("7z")
                || mime.contains("compressed")
                || mime.contains("gzip")) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_archive_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_archive_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_archive,
                    context.getResources().getColor(R.color.accent_amber, null),
                    pill,
                    context.getString(R.string.doc_archive_hint));
        }

        if (item.isTextReadable()) {
            String pill = ext.isEmpty()
                    ? context.getString(R.string.doc_text_badge)
                    : "." + ext + " · " + context.getString(R.string.doc_text_badge);
            return new DocVisualSpec(
                    R.drawable.ic_doc_text,
                    context.getResources().getColor(R.color.accent_cyan, null),
                    pill,
                    "");
        }

        String pill = ext.isEmpty()
                ? context.getString(R.string.doc_generic_badge)
                : "." + ext + " · " + context.getString(R.string.doc_generic_badge);
        return new DocVisualSpec(
                R.drawable.ic_document,
                context.getResources().getColor(R.color.accent_violet, null),
                pill,
                context.getString(R.string.doc_generic_hint));
    }
}
