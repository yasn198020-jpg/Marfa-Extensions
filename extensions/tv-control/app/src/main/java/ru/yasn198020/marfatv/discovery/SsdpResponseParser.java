package ru.yasn198020.marfatv.discovery;

import java.net.InetAddress;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class SsdpResponseParser {
    private static final int MAX_PACKET_CHARS = 16384;
    private SsdpResponseParser() { }

    public static SsdpResponse parse(String raw, InetAddress sourceAddress) {
        if (raw == null || sourceAddress == null || raw.length() > MAX_PACKET_CHARS) return null;
        String[] lines = raw.replace("\r", "").split("\n");
        if (lines.length == 0 || !lines[0].trim().toUpperCase(Locale.US).startsWith("HTTP/1.1 200")
                && !lines[0].trim().toUpperCase(Locale.US).startsWith("HTTP/1.0 200")) return null;
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) continue;
            String key = lines[i].substring(0, colon).trim().toLowerCase(Locale.US);
            String value = lines[i].substring(colon + 1).trim();
            if (!key.isEmpty() && !headers.containsKey(key)) headers.put(key, value);
        }
        if (headers.isEmpty() || !headers.containsKey("st")) return null;
        return new SsdpResponse(headers, sourceAddress);
    }
}