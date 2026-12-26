package com.swipeclean.gallery.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 100% offline crash catcher and privacy-safe diagnostic formatter.
 * Persists only the last sanitized stack trace + device metadata locally without ever touching
 * user filenames, paths, media URIs, or the network.
 */
public final class OfflineCrashReporter {
    private static final String CRASH_PREFS_NAME = "swipeclean_crash_report_v1";
    private static final String KEY_PENDING_REPORT = "pending_crash_report";
    public static final int MAX_REPORT_CHARS = 3500;
    private static final int MAX_STACK_FRAMES = 24;

    public static final String GITHUB_BUG_REPORT_URL =
            "https://github.com/Abdul-Mutallif/SnapSort/issues/new?template=bug_report.yml";

    private static final Pattern URI_PATTERN = Pattern.compile(
            "(content|file)://[^\\s)'\"\\]]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIX_SENSITIVE_PATH_PATTERN = Pattern.compile(
            "/(storage|sdcard|data|mnt|vendor|system_ext)/[^\\s)'\"\\]:,]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WIN_PATH_PATTERN = Pattern.compile(
            "[A-Za-z]:\\\\[^\\s)'\"\\]:,]+");

    private OfflineCrashReporter() {}

    public static synchronized void install(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
        if (current instanceof ReporterHandler) {
            return;
        }
        Thread.setDefaultUncaughtExceptionHandler(new ReporterHandler(appContext, current));
    }

    public static boolean hasPendingCrashReport(Context context) {
        String report = getPendingCrashReport(context);
        return report != null && !report.isEmpty();
    }

    public static String getPendingCrashReport(Context context) {
        if (context == null) {
            return "";
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(CRASH_PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_PENDING_REPORT, "");
        return raw != null ? raw : "";
    }

    public static void clearPendingCrashReport(Context context) {
        if (context == null) {
            return;
        }
        context.getApplicationContext()
                .getSharedPreferences(CRASH_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_PENDING_REPORT)
                .apply();
    }

    public static String buildHealthyDiagnostics(Context context, String workspaceLabel) {
        AppVersion appVer = readAppVersion(context);
        return formatDiagnosticsSummary(
                appVer.versionName,
                appVer.versionCode,
                Build.VERSION.SDK_INT,
                Build.VERSION.RELEASE,
                Build.MANUFACTURER,
                Build.MODEL,
                workspaceLabel,
                getPendingCrashReport(context));
    }

    @SuppressWarnings("deprecation")
    private static AppVersion readAppVersion(Context context) {
        String versionName = "1.3.1";
        long versionCode = 6L;
        if (context != null) {
            try {
                PackageInfo info = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0);
                if (info != null) {
                    if (info.versionName != null) {
                        versionName = info.versionName;
                    }
                    versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                            ? info.getLongVersionCode()
                            : info.versionCode;
                }
            } catch (Throwable ignored) {
            }
        }
        return new AppVersion(versionName, versionCode);
    }

    private static final class AppVersion {
        final String versionName;
        final long versionCode;

        AppVersion(String versionName, long versionCode) {
            this.versionName = versionName;
            this.versionCode = versionCode;
        }
    }

    public static String formatDiagnosticsSummary(
            String versionName,
            long versionCode,
            int sdkInt,
            String androidRelease,
            String manufacturer,
            String model,
            String workspaceLabel,
            String pendingCrashReport) {
        if (pendingCrashReport != null && !pendingCrashReport.trim().isEmpty()) {
            return sanitizeDiagnosticText(pendingCrashReport);
        }
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, versionName, versionCode, sdkInt, androidRelease, manufacturer, model);
        if (workspaceLabel != null && !workspaceLabel.trim().isEmpty()) {
            sb.append("Workspace: ")
                    .append(SafeSecurityHelper.sanitizeDisplayText(workspaceLabel, 48, false))
                    .append('\n');
        }
        sb.append("Network: Disabled (No INTERNET permission)\n");
        sb.append("Status: No recent crash captured");
        return sanitizeDiagnosticText(sb.toString());
    }

    public static String formatCrashReport(
            String versionName,
            long versionCode,
            int sdkInt,
            String androidRelease,
            String manufacturer,
            String model,
            String threadName,
            Throwable throwable) {
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, versionName, versionCode, sdkInt, androidRelease, manufacturer, model);
        if (threadName != null && !threadName.trim().isEmpty()) {
            sb.append("Thread: ")
                    .append(SafeSecurityHelper.sanitizeDisplayText(threadName, 64, false))
                    .append('\n');
        }
        if (throwable != null) {
            sb.append("Exception: ").append(throwable.getClass().getName());
            String msg = throwable.getMessage();
            if (msg != null && !msg.trim().isEmpty()) {
                sb.append(": ").append(sanitizeDiagnosticText(msg));
            }
            sb.append('\n');
            sb.append("Stack trace:\n");
            appendBoundedTrace(sb, throwable, 0);
        }
        return sanitizeDiagnosticText(sb.toString());
    }

    public static String sanitizeDiagnosticText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String cleaned = URI_PATTERN.matcher(raw).replaceAll("<redacted-uri>");
        cleaned = UNIX_SENSITIVE_PATH_PATTERN.matcher(cleaned).replaceAll("<redacted-path>");
        cleaned = WIN_PATH_PATTERN.matcher(cleaned).replaceAll("<redacted-path>");
        return SafeSecurityHelper.sanitizeDisplayText(cleaned, MAX_REPORT_CHARS, true);
    }

    private static void appendHeader(
            StringBuilder sb,
            String versionName,
            long versionCode,
            int sdkInt,
            String androidRelease,
            String manufacturer,
            String model) {
        String safeVer = versionName != null && !versionName.isEmpty() ? versionName : "unknown";
        String safeRel = androidRelease != null && !androidRelease.isEmpty() ? androidRelease : "?";
        String device = formatDeviceName(manufacturer, model);
        sb.append("App: SnapSort v").append(safeVer).append(" (").append(versionCode).append(")\n");
        sb.append("Android: ").append(safeRel).append(" (SDK ").append(sdkInt).append(")\n");
        sb.append("Device: ").append(device).append('\n');
    }

    private static String formatDeviceName(String manufacturer, String model) {
        String mfg = SafeSecurityHelper.sanitizeDisplayText(manufacturer, 40, false);
        String mdl = SafeSecurityHelper.sanitizeDisplayText(model, 64, false);
        if (mfg.isEmpty() && mdl.isEmpty()) {
            return "Android Device";
        }
        if (mdl.toLowerCase(Locale.US).startsWith(mfg.toLowerCase(Locale.US))) {
            return mdl;
        }
        return mfg.isEmpty() ? mdl : (mfg + " " + mdl);
    }

    private static void appendBoundedTrace(StringBuilder sb, Throwable t, int depth) {
        if (t == null || depth > 2 || sb.length() >= MAX_REPORT_CHARS - 200) {
            return;
        }
        StackTraceElement[] stack = t.getStackTrace();
        if (stack != null) {
            int limit = Math.min(stack.length, MAX_STACK_FRAMES);
            for (int i = 0; i < limit && sb.length() < MAX_REPORT_CHARS - 120; i++) {
                sb.append("  at ").append(stack[i].toString()).append('\n');
            }
            if (stack.length > limit) {
                sb.append("  ... ").append(stack.length - limit).append(" more\n");
            }
        }
        Throwable cause = t.getCause();
        if (cause != null && cause != t && sb.length() < MAX_REPORT_CHARS - 240) {
            sb.append("Caused by: ").append(cause.getClass().getName());
            String cMsg = cause.getMessage();
            if (cMsg != null && !cMsg.trim().isEmpty()) {
                sb.append(": ").append(sanitizeDiagnosticText(cMsg));
            }
            sb.append('\n');
            appendBoundedTrace(sb, cause, depth + 1);
        }
    }

    private static final class ReporterHandler implements Thread.UncaughtExceptionHandler {
        private final Context appContext;
        private final Thread.UncaughtExceptionHandler previous;

        ReporterHandler(Context appContext, Thread.UncaughtExceptionHandler previous) {
            this.appContext = appContext;
            this.previous = previous;
        }

        @Override
        public void uncaughtException(Thread thread, Throwable throwable) {
            try {
                AppVersion appVer = readAppVersion(appContext);
                String report = formatCrashReport(
                        appVer.versionName,
                        appVer.versionCode,
                        Build.VERSION.SDK_INT,
                        Build.VERSION.RELEASE,
                        Build.MANUFACTURER,
                        Build.MODEL,
                        thread != null ? thread.getName() : "unknown",
                        throwable);

                appContext.getSharedPreferences(CRASH_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_PENDING_REPORT, report)
                        .commit();
            } catch (Throwable ignored) {
                // Never mask original exception if saving crash report fails.
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            }
        }
    }
}
