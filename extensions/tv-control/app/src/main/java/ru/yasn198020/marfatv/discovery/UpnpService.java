package ru.yasn198020.marfatv.discovery;

public final class UpnpService {
    public final String serviceType, serviceId, scpdUrl, controlUrl, eventSubUrl;
    public UpnpService(String serviceType,String serviceId,String scpdUrl,String controlUrl,String eventSubUrl) {
        this.serviceType=clean(serviceType); this.serviceId=clean(serviceId); this.scpdUrl=clean(scpdUrl);
        this.controlUrl=clean(controlUrl); this.eventSubUrl=clean(eventSubUrl);
    }
    private static String clean(String value) { return value==null || value.trim().isEmpty()?null:value.trim(); }
}