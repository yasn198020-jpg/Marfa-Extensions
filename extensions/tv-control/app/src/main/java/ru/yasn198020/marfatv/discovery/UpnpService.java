package ru.yasn198020.marfatv.discovery;
public final class UpnpService {
 public final String serviceType,serviceId,scpdUrl,controlUrl,eventSubUrl;
 public UpnpService(String t,String id,String scpd,String control,String event){serviceType=clean(t);serviceId=clean(id);scpdUrl=clean(scpd);controlUrl=clean(control);eventSubUrl=clean(event);}
 private static String clean(String s){return s==null||s.trim().isEmpty()?null:s.trim();}
}