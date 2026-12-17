package ru.yasn198020.marfatv.discovery;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.w3c.dom.NodeList;
import javax.xml.parsers.DocumentBuilderFactory;

public final class UpnpControlClient {
    public int getVolume(URL descriptionUrl,String expectedIp,UpnpService service) throws Exception {
        String response=invoke(descriptionUrl,expectedIp,service,"GetVolume","<InstanceID val=\"0\"/><Channel val=\"Master\"/>");
        org.w3c.dom.Document d=parse(response); NodeList nodes=d.getElementsByTagNameNS("*","CurrentVolume");
        if(nodes.getLength()==0) throw new java.io.IOException("Телевизор не вернул CurrentVolume");
        return clamp(Integer.parseInt(nodes.item(0).getTextContent().trim()));
    }
    public void setVolume(URL descriptionUrl,String expectedIp,UpnpService service,int volume) throws Exception {
        if(volume<0 || volume>100) throw new IllegalArgumentException("Громкость должна быть от 0 до 100");
        invoke(descriptionUrl,expectedIp,service,"SetVolume","<InstanceID val=\"0\"/><Channel val=\"Master\"/><DesiredVolume val=\""+volume+"\"/>");
    }
    private String invoke(URL base,String ip,UpnpService service,String action,String args) throws Exception {
        if(service==null || service.controlUrl==null) throw new IllegalArgumentException("Нет URL управления службой");
        URL endpoint=new URL(base,service.controlUrl); UpnpInspector.validate(endpoint,ip);
        HttpURLConnection c=(HttpURLConnection)endpoint.openConnection(); c.setConnectTimeout(1800); c.setReadTimeout(1800);
        c.setInstanceFollowRedirects(false); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Connection","close");
        c.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPACTION","\""+service.serviceType+"#"+action+"\"");
        String body="<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:"+action+" xmlns:u=\""+service.serviceType+"\">"+args+"</u:"+action+"></s:Body></s:Envelope>";
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8); c.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        int status=c.getResponseCode(); InputStream in=status>=400?c.getErrorStream():c.getInputStream();
        if(in==null) throw new java.io.IOException("HTTP "+status);
        String xml; try(InputStream stream=in){xml=readBounded(stream);} finally {c.disconnect();}
        if(status<200 || status>=300) throw new java.io.IOException("SOAP HTTP "+status+": "+xml.substring(0,Math.min(240,xml.length())));
        return xml;
    }
    private static org.w3c.dom.Document parse(String xml) throws Exception {
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance(); f.setNamespaceAware(true); f.setXIncludeAware(false); f.setExpandEntityReferences(false);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true); f.setFeature("http://xml.org/sax/features/external-general-entities",false); f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        return f.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }
    private static String readBounded(InputStream in) throws Exception { ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] b=new byte[2048]; int n; while((n=in.read(b))!=-1){if(out.size()+n>32768) throw new java.io.IOException("SOAP response too large");out.write(b,0,n);} return new String(out.toByteArray(),StandardCharsets.UTF_8); }
    private static int clamp(int value){return Math.max(0,Math.min(100,value));}
}