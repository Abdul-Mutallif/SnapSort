package com.swipeclean.gallery.util;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Security utilities for sanitizing untrusted media metadata, validating local URIs,
 * stripping temporary APK/preview caches, and managing Android FLAG_SECURE privacy mode.
 */
public final class SafeSecurityHelper {
    public static final int MAX_FILENAME_LENGTH = 255;
    public static final long MAX_SAFE_APK_COPY_BYTES = 64L * 1024L * 1024L;

    private SafeSecurityHelper() {}

    /**
     * Strips control characters and Unicode Bidi override characters (e.g. RLO U+202E extension
     * spoofing) from untrusted MediaStore or SAF filenames.
     */
    public static String sanitizeFilename(String rawName) {
        return sanitizeDisplayText(rawName, MAX_FILENAME_LENGTH, false);
    }

    /**
     * Sanitizes untrusted text snippets or labels while optionally preserving line breaks.
     */
    public static String sanitizeDisplayText(String raw, int maxLen, boolean allowNewlines) {
        if (raw == null || raw.isEmpty() || maxLen <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (isBidiOrControlChar(c)) {
                if (allowNewlines && c == '\n') {
                    sb.append(c);
                } else if (c == '\t') {
                    sb.append(' ');
                }
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    private static boolean isBidiOrControlChar(char c) {
        if (c < 0x20 || c == 0x7F) {
            return true;
        }
        // Bidi embedding / override / isolate controls + zero-width BOM
        return (c >= '\u202A' && c <= '\u202E')
                || (c >= '\u2066' && c <= '\u2069')
                || c == '\u200E'
                || c == '\u200F'
                || c == '\uFEFF';
    }

    /**
     * Validates that a raw filesystem path does not contain NUL bytes, raw traversal segments,
     * or target any directory inside the app's private data sandbox.
     */
    public static boolean isSafeExternalFilePath(String rawPath, String privateDataRootPath) {
        if (rawPath == null || rawPath.isEmpty() || rawPath.indexOf('\0') >= 0) {
            return false;
        }
        String rawNormalized = rawPath.replace('\\', '/');
        if (rawNormalized.contains("/../")
                || rawNormalized.endsWith("/..")
                || rawNormalized.equals("..")
                || rawNormalized.startsWith("../")) {
            return false;
        }
        try {
            String canonicalTarget = new File(rawPath).getCanonicalPath();
            String canonicalPosix = canonicalTarget.replace('\\', '/');
            if (canonicalPosix.length() >= 3
                    && canonicalPosix.charAt(1) == ':'
                    && canonicalPosix.charAt(2) == '/') {
                canonicalPosix = canonicalPosix.substring(2);
            }
            if (canonicalPosix.startsWith("/data/data/")
                    || canonicalPosix.startsWith("/data/user/")
                    || canonicalPosix.startsWith("/data/user_de/")) {
                return false;
            }
            if (privateDataRootPath != null && !privateDataRootPath.isEmpty()) {
                String canonicalPrivate = new File(privateDataRootPath).getCanonicalPath();
                if (canonicalTarget.equals(canonicalPrivate)
                        || canonicalTarget.startsWith(canonicalPrivate + File.separator)) {
                    return false;
                }
            }
            return true;
        } catch (IOException | SecurityException ignored) {
            return false;
        }
    }

    /**
     * Verifies URI scheme allowlist (content/file) and blocks circular FileProvider or internal sandbox leaks.
     */
    public static boolean isSafeMediaUri(Context context, Uri uri) {
        if (uri == null || context == null) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return false;
        }
        String lowerScheme = scheme.toLowerCase(Locale.US);
        if ("content".equals(lowerScheme)) {
            String authority = uri.getAuthority();
            if (authority == null || authority.isEmpty()) {
                return false;
            }
            String ownProvider = context.getPackageName() + ".fileprovider";
            return !ownProvider.equalsIgnoreCase(authority);
        }
        if ("file".equals(lowerScheme)) {
            File dataDir = context.getDataDir();
            String privateRoot = dataDir != null ? dataDir.getAbsolutePath() : null;
            return isSafeExternalFilePath(uri.getPath(), privateRoot);
        }
        return false;
    }

    /**
     * Toggles Android FLAG_SECURE so Recent Apps switcher and untrusted screen recorders cannot
     * capture private gallery photos or sensitive documents when Privacy Shield is enabled.
     */
    public static void applyPrivacyFlag(Activity activity, boolean enabled) {
        if (activity == null) {
            return;
        }
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    /**
     * Resolves a validated content:// or bounded FileProvider URI safe for external view/share intents.
     * Returns null if the URI fails security validation or exceeds maxCopyBytes.
     */
    public static Uri resolveShareableUriBlocking(Context context, String uriStr, long maxCopyBytes) {
        if (context == null || uriStr == null || uriStr.isEmpty()) {
            return null;
        }
        Uri rawUri = Uri.parse(uriStr);
        if (!isSafeMediaUri(context, rawUri)) {
            return null;
        }
        if (!"file".equalsIgnoreCase(rawUri.getScheme())) {
            return rawUri;
        }
        String path = rawUri.getPath();
        if (path == null) {
            return null;
        }
        File srcFile = new File(path);
        long limit = maxCopyBytes > 0L ? maxCopyBytes : MAX_SAFE_APK_COPY_BYTES;
        if (!srcFile.isFile() || srcFile.length() > limit) {
            return null;
        }
        String rawName = sanitizeFilename(srcFile.getName());
        String safeFileName = rawName.isEmpty() ? "preview_file" : rawName.replaceAll("[^A-Za-z0-9._-]", "_");
        File dir = new File(context.getCacheDir(), "shared_preview");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File staged = new File(dir, System.currentTimeMillis() + "_" + safeFileName);
        try (InputStream in = new FileInputStream(srcFile);
             OutputStream out = new FileOutputStream(staged)) {
            byte[] buf = new byte[16 * 1024];
            int len;
            long total = 0L;
            while ((len = in.read(buf)) != -1) {
                total += len;
                if (total > limit) {
                    //noinspection ResultOfMethodCallIgnored
                    staged.delete();
                    return null;
                }
                out.write(buf, 0, len);
            }
            return FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    staged);
        } catch (IOException | SecurityException ignored) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return null;
        }
    }

    /**
     * Removes any orphaned temporary APK icon extraction or shared preview files left by sudden termination.
     */
    public static void cleanupTempCacheFiles(Context context) {
        if (context == null) {
            return;
        }
        File cacheDir = context.getApplicationContext().getCacheDir();
        if (cacheDir == null || !cacheDir.isDirectory()) {
            return;
        }
        File[] files = cacheDir.listFiles();
        if (files != null) {
            for (File f : files) {
                String name = f.getName();
                if (f.isFile() && name.startsWith("apk_icon_") && name.endsWith(".apk")) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
        File sharedPreview = new File(cacheDir, "shared_preview");
        if (sharedPreview.isDirectory()) {
            File[] children = sharedPreview.listFiles();
            if (children != null) {
                long cutoff = System.currentTimeMillis() - (10L * 60L * 1000L);
                for (File f : children) {
                    if (f.isFile() && f.lastModified() < cutoff) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
        }
    }
}
