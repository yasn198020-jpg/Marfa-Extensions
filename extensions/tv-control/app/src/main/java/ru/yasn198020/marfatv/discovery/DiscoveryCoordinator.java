package ru.yasn198020.marfatv.discovery;

import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

public final class DiscoveryCoordinator {
    private final Map<String, DiscoveredDevice> devices = new LinkedHashMap<>();
    public synchronized void addSsdp(SsdpResponse response, DeviceDescription description) {
        if (response == null) return;
        String ip = response.getSourceAddress().getHostAddress();
        String udn = description == null ? null : normalizeUdn(description.udn);
        if (udn == null) udn = normalizeUdn(response.getUsn());
        String key = udn != null ? "udn:" + udn.toLowerCase(Locale.US) : "ssdp:" + ip + ":" + safe(response.getSt());
        String name = description != null && description.friendlyName != null
                ? description.friendlyName : "Устройство " + ip;
        String manufacturer = description == null ? null : description.manufacturer;
        String model = description == null ? null : first(description.modelName, description.modelNumber);
        String type = description == null ? "" : safe(description.deviceType).toLowerCase(Locale.US);
        String classification = type.contains("television")
                ? "TV identity confirmed by device description"
                : type.contains("mediarenderer")
                    ? "TV likely" : "Device type unknown";
        Set<String> sources = new LinkedHashSet<>(); sources.add("SSDP/UPnP");
        merge(new DiscoveredDevice(key,name,manufacturer,model,ip,port(response.getLocation()),udn,
                classification,sources,Collections.<String>emptySet(),System.currentTimeMillis()));
    }
    public synchronized void addNsd(String serviceName, String serviceType, InetAddress address, int port) {
        String ip = address == null ? null : address.getHostAddress();
        String key = "nsd:" + safe(serviceType).toLowerCase(Locale.US) + ":"
                + safe(serviceName).toLowerCase(Locale.US) + ":" + safe(ip) + ":" + port;
        Set<String> sources = new LinkedHashSet<>(); sources.add("mDNS/DNS-SD");
        Set<String> types = new LinkedHashSet<>(); types.add(serviceType);
        String normalizedType = safe(serviceType).toLowerCase(Locale.US);
        String classification = normalizedType.contains("airplay")
                ? "Device type unknown" : "TV likely";
        merge(new DiscoveredDevice(key,serviceName,null,null,ip,port,null,
                classification,sources,types,System.currentTimeMillis()));
    }
    private void merge(DiscoveredDevice incoming) {
        DiscoveredDevice old = devices.get(incoming.key);
        if (old == null) { devices.put(incoming.key,incoming); return; }
        Set<String> sources = new LinkedHashSet<>(old.sources); sources.addAll(incoming.sources);
        Set<String> types = new LinkedHashSet<>(old.serviceTypes); types.addAll(incoming.serviceTypes);
        devices.put(incoming.key,new DiscoveredDevice(old.key,first(old.name,incoming.name),
                first(old.manufacturer,incoming.manufacturer),first(old.model,incoming.model),
                first(old.ipAddress,incoming.ipAddress),old.port != 0 ? old.port : incoming.port,
                first(old.udn,incoming.udn),old.classification,sources,types,
                Math.max(old.lastSeen,incoming.lastSeen)));
    }
    public synchronized List<DiscoveredDevice> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(devices.values()));
    }
    public synchronized void clear() { devices.clear(); }
    private static String normalizeUdn(String usn) {
        if (usn == null) return null;
        String trimmed = usn.trim();
        int split = trimmed.indexOf("::"); String value = split >= 0 ? trimmed.substring(0,split) : trimmed;
        return value.toLowerCase(Locale.US).startsWith("uuid:") ? value.toLowerCase(Locale.US) : null;
    }
    private static int port(String location) {
        try { URL url = new URL(location); return url.getPort() > 0 ? url.getPort() : 80; }
        catch (Exception e) { return 0; }
    }
    private static String first(String a,String b) { return a == null || a.trim().isEmpty() ? b : a; }
    private static String safe(String s) { return s == null ? "" : s; }
}