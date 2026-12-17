package ru.yasn198020.marfatv.discovery;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class UpnpInspector {
    public static final class ServiceResult {
        public final UpnpService service; public final UpnpServiceDescription description; public final String error;
        ServiceResult(UpnpService s,UpnpServiceDescription d,String e){service=s;description=d;error=e;}
    }
    public static final class Report {
        public final DeviceDescription device; public final List<ServiceResult> services; public final String warning;
        Report(DeviceDescription d,List<ServiceResult> s,String w){device=d;services=Collections.unmodifiableList(s);warning=w;}
        public ServiceResult volumeService(){ for(ServiceResult r:services) if(r.description!=null && r.description.supportsVolumeReadWrite() && r.service.serviceType!=null && r.service.serviceType.toLowerCase(java.util.Locale.US).contains("renderingcontrol")) return r; return null; }
    }
    public Report inspect(String descriptionUrl,String expectedIp) throws Exception {
        URL root=new URL(descriptionUrl); validate(root,expectedIp);
        DeviceDescription device=fetchDevice(root,expectedIp);
        List<ServiceResult> results=new ArrayList<>();
        for(UpnpService service:device.services) {
            if(service.scpdUrl==null) { results.add(new ServiceResult(service,null,"Нет SCPD URL")); continue; }
            try { URL scpd=new URL(root,service.scpdUrl); validate(scpd,expectedIp);
                HttpURLConnection c=open(scpd); try(InputStream in=c.getInputStream()){results.add(new ServiceResult(service,UpnpServiceDescriptionParser.parse(in),null));} finally {c.disconnect();}
            } catch(Exception e) { results.add(new ServiceResult(service,null,e.getClass().getSimpleName()+": "+safe(e.getMessage()))); }
        }
        return new Report(device,results,results.isEmpty()?"UPnP-описание не содержит служб":"");
    }
    private DeviceDescription fetchDevice(URL url,String ip) throws Exception {
        HttpURLConnection c=open(url); try(InputStream in=c.getInputStream()){return UpnpDeviceDescriptionParser.parse(in);} finally {c.disconnect();}
    }
    static void validate(URL url,String expectedIp) throws Exception {
        if(!"http".equalsIgnoreCase(url.getProtocol())) throw new SecurityException("Разрешён только HTTP в локальной сети");
        InetAddress address=InetAddress.getByName(url.getHost());
        if(expectedIp==null || !address.getHostAddress().equals(expectedIp)) throw new SecurityException("Адрес службы не совпадает с выбранным телевизором");
    }
    static HttpURLConnection open(URL url) throws Exception {
        HttpURLConnection c=(HttpURLConnection)url.openConnection(); c.setConnectTimeout(1800); c.setReadTimeout(1800);
        c.setInstanceFollowRedirects(false); c.setRequestProperty("Connection","close"); return c;
    }
    private static String safe(String s){return s==null?"ошибка запроса":s;}
}