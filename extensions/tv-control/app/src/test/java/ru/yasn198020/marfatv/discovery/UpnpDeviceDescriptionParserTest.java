package ru.yasn198020.marfatv.discovery;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class UpnpDeviceDescriptionParserTest {
    @Test public void readsDeviceFields() throws Exception {
        String xml="<root><device><friendlyName>Living Room TV</friendlyName><manufacturer>TCL</manufacturer><modelName>TV Model</modelName><UDN>uuid:abc</UDN><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType></device></root>";
        DeviceDescription d=UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals("Living Room TV",d.friendlyName); assertEquals("TCL",d.manufacturer);
        assertEquals("TV Model",d.modelName); assertEquals("uuid:abc",d.udn);
    }

    @Test public void extractsAdvertisedServices() throws Exception {
        String xml="<root><device><friendlyName>TV</friendlyName><serviceList><service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId><SCPDURL>/render.xml</SCPDURL><controlURL>/control</controlURL></service></serviceList></device></root>";
        DeviceDescription d=UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1,d.services.size());
        assertEquals("urn:schemas-upnp-org:service:RenderingControl:1",d.services.get(0).serviceType);
        assertEquals("/render.xml",d.services.get(0).scpdUrl);
        assertEquals("/control",d.services.get(0).controlUrl);
    }
    @Test public void optionalFieldsMayBeAbsent() throws Exception {
        DeviceDescription d=UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream("<root><device/></root>".getBytes(StandardCharsets.UTF_8)));
        assertNull(d.manufacturer); assertNull(d.modelName);
    }
    @Test public void rejectsMalformedXml() throws Exception {
        try {
            UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream("<root><device>".getBytes(StandardCharsets.UTF_8)));
            fail("Malformed XML must be rejected");
        } catch (Exception expected) { }
    }
    @Test public void rejectsOversizedDescription() throws Exception {
        byte[] oversized=new byte[70000];
        try {
            UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream(oversized));
            fail("Oversized XML must be rejected");
        } catch (java.io.IOException expected) { }
    }
    @Test public void rejectsExternalEntityPayload() throws Exception {
        String xml="<!DOCTYPE root [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><root><device><friendlyName>&x;</friendlyName></device></root>";
        try { UpnpDeviceDescriptionParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))); fail("DOCTYPE must be rejected"); }
        catch (Exception expected) { }
    }
}