package ru.yasn198020.marfatv;

import org.junit.Test;
import static org.junit.Assert.*;

public class DiscoveryScreenStateTest {
    @Test public void scanningShowsProgressAndAllowsCancellation() {
        assertTrue(ScanPresentation.isProgressVisible(ScanState.SCANNING));
        assertFalse(ScanPresentation.isScanButtonEnabled(ScanState.SCANNING));
    }
    @Test public void completedAndErrorStatesAllowRetry() {
        assertTrue(ScanPresentation.isScanButtonEnabled(ScanState.COMPLETE));
        assertTrue(ScanPresentation.isScanButtonEnabled(ScanState.ERROR));
    }
    @Test public void permissionAndWifiFailuresDoNotShowProgress() {
        assertFalse(ScanPresentation.isProgressVisible(ScanState.PERMISSION_REQUIRED));
        assertFalse(ScanPresentation.isProgressVisible(ScanState.NO_NETWORK));
    }
}
