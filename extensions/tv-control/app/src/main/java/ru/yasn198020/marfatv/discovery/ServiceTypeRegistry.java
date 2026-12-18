package ru.yasn198020.marfatv.discovery;

public final class ServiceTypeRegistry {
    private static final String[] TYPES={
        "_googlecast._tcp.","_androidtvremote2._tcp.","_androidtvremote._tcp.",
        "_airplay._tcp.","_raop._tcp.","_roku-ecp._tcp.","_samsungmsf._tcp.",
        "_lgsmarttv._tcp.","_webos-second-screen._tcp.","_sony._tcp.","_dial._tcp.",\n        "_adb-tls-pairing._tcp.","_adb-tls-connect._tcp.","_adb._tcp."
    };
    private ServiceTypeRegistry(){}
    public static String[] getTypes(){return TYPES.clone();}
}