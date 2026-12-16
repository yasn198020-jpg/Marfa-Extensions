package ru.yasn198020.marfatv.discovery;

public final class ServiceTypeRegistry {
    private static final String[] TYPES = {
        "_googlecast._tcp.", "_androidtvremote2._tcp.", "_airplay._tcp.", "_roku-ecp._tcp."
    };
    private ServiceTypeRegistry() { }
    public static String[] getTypes() { return TYPES.clone(); }
}