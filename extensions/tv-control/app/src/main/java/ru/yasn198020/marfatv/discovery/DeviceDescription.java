package ru.yasn198020.marfatv.discovery;

public final class DeviceDescription {
    public final String friendlyName, manufacturer, modelName, modelNumber, modelDescription, udn, deviceType;
    public DeviceDescription(String friendlyName, String manufacturer, String modelName,
            String modelNumber, String modelDescription, String udn, String deviceType) {
        this.friendlyName = clean(friendlyName); this.manufacturer = clean(manufacturer);
        this.modelName = clean(modelName); this.modelNumber = clean(modelNumber);
        this.modelDescription = clean(modelDescription); this.udn = clean(udn);
        this.deviceType = clean(deviceType);
    }
    private static String clean(String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }
}