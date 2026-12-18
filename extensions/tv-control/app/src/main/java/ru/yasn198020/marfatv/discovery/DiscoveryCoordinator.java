package ru.yasn198020.marfatv.discovery;

import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;

public final class DiscoveryCoordinator {
    private final Map<String,DiscoveredDevice> devices=new LinkedHashMap<>();
    public synchronized void addSsdp(SsdpResponse response,DeviceDescription description){
        if(response==null)return;String ip=response.getSourceAddress().getHostAddress();String udn=description==null?null:normalizeUdn(description.udn);if(udn==null)udn=normalizeUdn(response.getUsn());
        String key=udn!=null?"udn:"+udn.toLowerCase(Locale.US):"ssdp:"+ip+":"+safe(response.getSt());
        String name=description!=null&&description.friendlyName!=null?description.friendlyName:"Устройство "+ip;
        String manufacturer=description==null?null:description.manufacturer;String model=description==null?null:first(description.modelName,description.modelNumber);
        String type=description==null?"":safe(description.deviceType).toLowerCase(Locale.US);
        String classification=type.contains("television")?"Тип телевизора подтверждён UPnP":type.contains("mediarenderer")?"Медиарендерер — возможно ТВ":"Тип устройства не определён";
        Set<String> sources=new LinkedHashSet<>();sources.add("SSDP/UPnP");Set<String> types=new LinkedHashSet<>();
        if(description!=null)for(UpnpService service:description.services)if(service.serviceType!=null)types.add(service.serviceType);
        merge(new DiscoveredDevice(key,name,manufacturer,model,ip,port(response.getLocation()),udn,classification,sources,types,System.currentTimeMillis(),response.getLocation()));
    }
    public synchronized void addNsd(String serviceName,String serviceType,InetAddress address,int port){ addNsd(serviceName,serviceType,address,port,Collections.<String,String>emptyMap()); }
    public synchronized void addNsd(String serviceName,String serviceType,InetAddress address,int port,Map<String,String> attributes){
        String ip=address==null?null:address.getHostAddress();String key="nsd:"+safe(serviceType).toLowerCase(Locale.US)+":"+safe(serviceName).toLowerCase(Locale.US)+":"+safe(ip)+":"+port;
        Set<String> sources=new LinkedHashSet<>();sources.add("mDNS/DNS-SD");Set<String> types=new LinkedHashSet<>();types.add(serviceType);\n        Map<String,String> resolvedAttributes=new LinkedHashMap<>(attributes);\n        resolvedAttributes.put("marfa.internal.servicePort."+safe(serviceType).toLowerCase(Locale.US),Integer.toString(port));
        String t=safe(serviceType).toLowerCase(Locale.US);String classification=t.contains("airplay")?"Служба AirPlay обнаружена":t.contains("googlecast")?"Google Cast обнаружен":t.contains("roku")?"Служба Roku обнаружена":t.contains("androidtv")?"Android TV Remote обнаружен":"Сетевое устройство — ТВ-кандидат";
        merge(new DiscoveredDevice(key,serviceName,null,null,ip,port,null,classification,sources,types,System.currentTimeMillis(),null,resolvedAttributes));
    }
    private void merge(DiscoveredDevice incoming){
        String targetKey=incoming.key;DiscoveredDevice old=devices.get(targetKey);
        if(old==null&&incoming.ipAddress!=null){for(Map.Entry<String,DiscoveredDevice> e:devices.entrySet())if(incoming.ipAddress.equals(e.getValue().ipAddress)){targetKey=e.getKey();old=e.getValue();break;}}
        if(old==null){devices.put(targetKey,incoming);return;}
        Set<String> sources=new LinkedHashSet<>(old.sources);sources.addAll(incoming.sources);Set<String> types=new LinkedHashSet<>(old.serviceTypes);types.addAll(incoming.serviceTypes);Map<String,String> attrs=new LinkedHashMap<>(old.attributes);attrs.putAll(incoming.attributes);
        String name=preferHumanName(old.name,incoming.name);
        devices.put(targetKey,new DiscoveredDevice(targetKey,name,first(old.manufacturer,incoming.manufacturer),first(old.model,incoming.model),first(old.ipAddress,incoming.ipAddress),incomingHasAndroidTvRemote(incoming)?incoming.port:(old.port!=0?old.port:incoming.port),first(old.udn,incoming.udn),preferConfirmed(old.classification,incoming.classification),sources,types,Math.max(old.lastSeen,incoming.lastSeen),first(old.descriptionUrl,incoming.descriptionUrl),attrs));
    }
    private static boolean incomingHasAndroidTvRemote(DiscoveredDevice device){
        for(String type:device.serviceTypes)if(type!=null&&type.toLowerCase(Locale.US).contains("androidtvremote"))return true;
        return false;
    }
    private static String preferHumanName(String a,String b){if(a==null)return b;if(b==null)return a;String x=a.toLowerCase(Locale.US),y=b.toLowerCase(Locale.US);if(x.startsWith("beyondtv")&&!y.startsWith("beyondtv"))return b;return a;}
    private static String preferConfirmed(String a,String b){if(a==null)return b;if(b==null)return a;if(b.contains("подтверждён"))return b;return a;}
    public synchronized List<DiscoveredDevice> snapshot(){return Collections.unmodifiableList(new ArrayList<>(devices.values()));}
    public synchronized void clear(){devices.clear();}
    private static String normalizeUdn(String usn){if(usn==null)return null;String s=usn.trim();int p=s.indexOf("::");String v=p>=0?s.substring(0,p):s;return v.toLowerCase(Locale.US).startsWith("uuid:")?v.toLowerCase(Locale.US):null;}
    private static int port(String location){try{URL u=new URL(location);return u.getPort()>0?u.getPort():80;}catch(Exception e){return 0;}}
    private static String first(String a,String b){return a==null||a.trim().isEmpty()?b:a;}
    private static String safe(String s){return s==null?"":s;}
}