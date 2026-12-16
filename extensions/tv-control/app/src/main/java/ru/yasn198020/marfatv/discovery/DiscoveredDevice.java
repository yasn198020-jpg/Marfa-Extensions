package ru.yasn198020.marfatv.discovery;

import java.util.LinkedHashSet;
import java.util.Set;

public final class DiscoveredDevice {
    public final String key, name, manufacturer, model, ipAddress, udn, classification;
    public final int port;
    public final Set<String> sources, serviceTypes;
    public final long lastSeen;
    public DiscoveredDevice(String key, String name, String manufacturer, String model,
            String ipAddress, int port, String udn, String classification,
            Set<String> sources, Set<String> serviceTypes, long lastSeen) {
        this.key=key; this.name=name; this.manufacturer=manufacturer; this.model=model;
        this.ipAddress=ipAddress; this.port=port; this.udn=udn; this.classification=classification;
        this.sources=new LinkedHashSet<>(sources); this.serviceTypes=new LinkedHashSet<>(serviceTypes);
        this.lastSeen=lastSeen;
    }
    public String displayName() { return name == null || name.trim().isEmpty() ? "Устройство в сети" : name; }
}