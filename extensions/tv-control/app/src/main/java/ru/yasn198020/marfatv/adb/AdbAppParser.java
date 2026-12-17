package ru.yasn198020.marfatv.adb;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the deliberately small subset of Android package-manager output
 * needed to build a safe, de-duplicated list of launchable TV applications.
 *
 * This class has no Android framework dependencies so its parsing and
 * validation rules can be covered by local unit tests.
 */
public final class AdbAppParser {
    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+");
    private static final Pattern COMPONENT_PATTERN =
            Pattern.compile("^\\s*([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+)/"
                    + "([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*|"
                    + "\\.[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*)"
                    + "(?:\\s+.*)?$");
    private static final Pattern PACKAGE_LINE_PATTERN =
            Pattern.compile("^\\s*package:([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+)\\s*$");

    private AdbAppParser() {
    }

    /**
     * Combines package/component output from LEANBACK_LAUNCHER and LAUNCHER
     * queries. The third argument is a pm list packages fallback and is used
     * only when neither launcher query produced a valid component.
     */
    public static List<String> parseLauncherPackages(
            String leanbackOutput, String launcherOutput, String fallbackPackages) {
        Set<String> packages = new LinkedHashSet<String>();
        addComponents(packages, leanbackOutput);
        addComponents(packages, launcherOutput);

        if (packages.isEmpty()) {
            addPackageLines(packages, fallbackPackages);
        }
        return new ArrayList<String>(packages);
    }

    private static void addComponents(Set<String> packages, String output) {
        if (output == null || output.length() == 0) {
            return;
        }

        String[] lines = output.split("\\r?\\n");
        for (String line : lines) {
            Matcher matcher = COMPONENT_PATTERN.matcher(line);
            if (!matcher.matches()) {
                continue;
            }

            String packageName = matcher.group(1);
            String activityName = matcher.group(2);
            if (!isValidPackageName(packageName) || !isValidActivityName(activityName)) {
                continue;
            }
            packages.add(packageName);
        }
    }

    private static boolean isValidActivityName(String activityName) {
        if (activityName == null || activityName.length() == 0) {
            return false;
        }
        // Activity names may be relative (.MainActivity) or fully qualified.
        String normalized = activityName.charAt(0) == '.'
                ? "x" + activityName : activityName;
        return PACKAGE_PATTERN.matcher(normalized).matches()
                || normalized.matches("[A-Za-z][A-Za-z0-9_]*");
    }

    private static void addPackageLines(Set<String> packages, String output) {
        if (output == null || output.length() == 0) {
            return;
        }
        String[] lines = output.split("\\r?\\n");
        for (String line : lines) {
            Matcher matcher = PACKAGE_LINE_PATTERN.matcher(line);
            if (matcher.matches()) {
                String packageName = matcher.group(1);
                if (isValidPackageName(packageName)) {
                    packages.add(packageName);
                }
            }
        }
    }

    /**
     * Only accepts conventional multi-segment Java package identifiers.
     * The strict allow-list makes it safe to interpolate a package name into
     * the fixed, internally-authored ADB shell command.
     */
    public static boolean isValidPackageName(String packageName) {
        return packageName != null
                && PACKAGE_PATTERN.matcher(packageName).matches();
    }

    /** Friendly labels for a few common TV apps; unknown IDs remain visible. */
    public static String displayNameForPackage(String packageName) {
        if ("com.netflix.ninja".equals(packageName)) {
            return "Netflix";
        }
        if ("com.google.android.youtube.tv".equals(packageName)
                || "com.google.android.youtube".equals(packageName)) {
            return "YouTube";
        }
        if ("com.amazon.amazonvideo.livingroom".equals(packageName)) {
            return "Prime Video";
        }
        if ("com.disney.disneyplus".equals(packageName)) {
            return "Disney+";
        }
        if ("com.google.android.tv".equals(packageName)) {
            return "Google TV";
        }
        return packageName == null ? "" : packageName;
    }
}
