package ru.yasn198020.marfatv;

/** User-visible lifecycle states for a manually started discovery session. */
public enum ScanState {
    IDLE,
    CHECKING_PERMISSION,
    SCANNING,
    COMPLETE,
    NO_NETWORK,
    PERMISSION_REQUIRED,
    ERROR
}
