package com.swipeclean.gallery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.swipeclean.gallery.util.OfflineCrashReporter;

import org.junit.Test;

public class OfflineCrashReporterTest {

    @Test
    public void sanitizeDiagnosticTextRedactsPersonalPathsAndUris() {
        String raw = "Failed opening /storage/emulated/0/DCIM/Camera/secret_vacation.jpg "
                + "and content://media/external/images/media/12345 or file:///sdcard/Download/tax.pdf\u202E";
        String cleaned = OfflineCrashReporter.sanitizeDiagnosticText(raw);

        assertFalse(cleaned.contains("secret_vacation.jpg"));
        assertFalse(cleaned.contains("12345"));
        assertFalse(cleaned.contains("tax.pdf"));
        assertFalse(cleaned.contains("\u202E"));
        assertTrue(cleaned.contains("<redacted-path>"));
        assertTrue(cleaned.contains("<redacted-uri>"));
    }

    @Test
    public void formatCrashReportContainsDeviceInfoAndBoundedOutput() {
        IllegalStateException boom = new IllegalStateException(
                "Bad path /storage/emulated/0/Pictures/private.png");
        String report = OfflineCrashReporter.formatCrashReport(
                "1.3.0", 5L, 35, "15", "Google", "Pixel 7", "main", boom);

        assertTrue(report.contains("SnapSort v1.3.0 (5)"));
        assertTrue(report.contains("SDK 35"));
        assertTrue(report.contains("Google Pixel 7"));
        assertTrue(report.contains("IllegalStateException"));
        assertFalse(report.contains("private.png"));
        assertTrue(report.length() <= OfflineCrashReporter.MAX_REPORT_CHARS);
    }

    @Test
    public void formatDiagnosticsSummaryProducesCleanReportWhenNoCrash() {
        String summary = OfflineCrashReporter.formatDiagnosticsSummary(
                "1.3.0", 5L, 34, "14", "samsung", "Samsung SM-A546E", "Documents Home", "");

        assertTrue(summary.contains("Samsung SM-A546E"));
        assertTrue(summary.contains("Workspace: Documents Home"));
        assertTrue(summary.contains("No INTERNET permission"));
    }
}
