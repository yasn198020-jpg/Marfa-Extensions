package ru.yasn198020.marfatv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * RED-first contract for the discovery screen state presentation.
 * ScanPresentation and ScanState are intentionally introduced in the next commit.
 */
public class ScanStateTest {

    @Test
    public void idleShowsFindActionAndAllowsStartingScan() {
        assertEquals("Найти телевизор", ScanPresentation.labelFor(ScanState.IDLE));
        assertTrue(ScanPresentation.isScanButtonEnabled(ScanState.IDLE));
    }

    @Test
    public void scanningShowsProgressAndDisablesStartingAnotherScan() {
        assertEquals("Поиск в локальной сети…", ScanPresentation.labelFor(ScanState.SCANNING));
        assertFalse(ScanPresentation.isScanButtonEnabled(ScanState.SCANNING));
    }

    @Test
    public void noNetworkExplainsWifiRequirementAndAllowsRetry() {
        assertEquals("Подключитесь к Wi-Fi сети телевизора", ScanPresentation.labelFor(ScanState.NO_NETWORK));
        assertTrue(ScanPresentation.isScanButtonEnabled(ScanState.NO_NETWORK));
    }

    @Test
    public void permissionRequiredExplainsLocalNetworkAccessAndAllowsRetry() {
        assertEquals("Разрешите доступ к локальной сети", ScanPresentation.labelFor(ScanState.PERMISSION_REQUIRED));
        assertTrue(ScanPresentation.isScanButtonEnabled(ScanState.PERMISSION_REQUIRED));
    }
}
