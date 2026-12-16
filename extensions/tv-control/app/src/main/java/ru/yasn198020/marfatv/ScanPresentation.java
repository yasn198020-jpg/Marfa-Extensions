package ru.yasn198020.marfatv;

/** Pure presentation mapping so screen behavior can be covered by JVM tests. */
public final class ScanPresentation {
    private ScanPresentation() { }

    public static String labelFor(ScanState state) {
        switch (state) {
            case SCANNING: return "Поиск в локальной сети…";
            case NO_NETWORK: return "Подключитесь к Wi-Fi сети телевизора";
            case PERMISSION_REQUIRED: return "Разрешите доступ к локальной сети";
            case COMPLETE: return "Поиск завершён";
            case ERROR: return "Не удалось выполнить поиск";
            case CHECKING_PERMISSION: return "Проверка разрешений…";
            case IDLE:
            default: return "Найти телевизор";
        }
    }

    public static boolean isScanButtonEnabled(ScanState state) {
        return state != ScanState.SCANNING && state != ScanState.CHECKING_PERMISSION;
    }

    public static boolean isProgressVisible(ScanState state) {
        return state == ScanState.SCANNING || state == ScanState.CHECKING_PERMISSION;
    }
}
