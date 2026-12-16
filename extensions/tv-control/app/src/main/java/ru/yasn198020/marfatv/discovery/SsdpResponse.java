package ru.yasn198020.marfatv.discovery;

import java.net.InetAddress;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class SsdpResponse {
    private final Map<String, String> headers;
    private final InetAddress sourceAddress;
    SsdpResponse(Map<String, String> headers, InetAddress sourceAddress) {
        this.headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        this.sourceAddress = sourceAddress;
    }
    public String get(String name) { return headers.get(name.toLowerCase(Locale.US)); }
    public Map<String, String> getHeaders() { return headers; }
    public InetAddress getSourceAddress() { return sourceAddress; }
    public String getLocation() { return get("location"); }
    public String getUsn() { return get("usn"); }
    public String getServer() { return get("server"); }
    public String getSt() { return get("st"); }
}