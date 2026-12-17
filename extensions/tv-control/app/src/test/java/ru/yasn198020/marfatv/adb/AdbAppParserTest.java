package ru.yasn198020.marfatv.adb;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AdbAppParserTest {
    @Test
    public void extractsLeanbackAndLauncherComponentsInStableOrder() {
        String leanback = "priority=0 preferredOrder=0 match=0x108000 isDefault=false\n"
                + "com.netflix.ninja/.MainActivity\n"
                + "com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity\n"
                + "com.netflix.ninja/.MainActivity\n";
        String launcher = "com.example.player/.MainActivity\n";

        List<String> actual = AdbAppParser.parseLauncherPackages(leanback, launcher, "");

        assertEquals(Arrays.asList(
                "com.netflix.ninja",
                "com.google.android.youtube.tv",
                "com.example.player"), actual);
    }

    @Test
    public void fallsBackToThirdPartyPackagesOnlyWhenLauncherQueriesAreEmpty() {
        String fallback = "package:com.example.one\npackage:com.example.two\n";

        assertEquals(Arrays.asList("com.example.one", "com.example.two"),
                AdbAppParser.parseLauncherPackages("", "No activities found", fallback));
        assertEquals(Collections.<String>emptyList(),
                AdbAppParser.parseLauncherPackages("", "", ""));
    }

    @Test
    public void ignoresMalformedAndUnsafeComponentLines() {
        String output = "com.safe.player/.MainActivity\n"
                + "com.bad package/.MainActivity\n"
                + "com.bad;reboot/.MainActivity\n"
                + "not-a-component\n"
                + "com.extra.slashes/a/b\n";

        assertEquals(Collections.singletonList("com.safe.player"),
                AdbAppParser.parseLauncherPackages(output, "", ""));
    }

    @Test
    public void rejectsPackageNamesThatCouldAlterTheShellCommand() {
        assertTrue(AdbAppParser.isValidPackageName("com.example.tv"));
        assertTrue(AdbAppParser.isValidPackageName("com.example_2.player"));
        assertFalse(AdbAppParser.isValidPackageName("com.example;reboot"));
        assertFalse(AdbAppParser.isValidPackageName("com.example player"));
        assertFalse(AdbAppParser.isValidPackageName("com.example/Activity"));
        assertFalse(AdbAppParser.isValidPackageName("android"));
        assertFalse(AdbAppParser.isValidPackageName(""));
    }

    @Test
    public void usesFriendlyNamesForKnownAppsAndPackageIdForUnknownApps() {
        assertEquals("Netflix", AdbAppParser.displayNameForPackage("com.netflix.ninja"));
        assertEquals("YouTube", AdbAppParser.displayNameForPackage("com.google.android.youtube.tv"));
        assertEquals("com.vendor.customplayer",
                AdbAppParser.displayNameForPackage("com.vendor.customplayer"));
    }
}
