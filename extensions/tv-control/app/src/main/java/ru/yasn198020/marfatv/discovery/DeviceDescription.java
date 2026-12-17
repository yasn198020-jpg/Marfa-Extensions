package ru.yasn198020.marfatv.discovery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class DeviceDescription {
    public final String friendlyName, manufacturer, modelName, modelNumber, modelDescription, udn, deviceType;
    public final List<UpnpService> services;
    public DeviceDescription(String friendlyName,String manufacturer,String modelName,String modelNumber,String modelDescription,String udn,String deviceType) {
        this(friendlyName,manufacturer,modelName,modelNumber,modelDescription,udn,deviceType,Collections.<UpnpService>emptyList());
    }
    public DeviceDescription(String friendlyName,String manufacturer,String modelName,String modelNumber,String modelDescription,String udn,String deviceType,List<UpnpService> services) {
        this.friendlyName=clean(friendlyName); this.manufacturer=clean(manufacturer); this.modelName=clean(modelName);
        this.modelNumber=clean(modelNumber); this.modelDescription=clean(modelDescription); this.udn=clean(udn); this.deviceType=clean(deviceType);
        this.services=Collections.unmodifiableList(new ArrayList<>(services));
    }
    private static String clean(String s){return s==null||s.trim().isEmpty()?null:s.trim();}
}