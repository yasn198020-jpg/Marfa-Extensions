package ru.yasn198020.marfatv.discovery;

import org.junit.Test;
import java.net.InetAddress;
import static org.junit.Assert.*;

public class DiscoveryCoordinatorTest {
    @Test public void doesNotMergeDifferentDnsSdServicesOnSameIp() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator(); InetAddress ip=InetAddress.getByName("192.168.1.10");
        c.addNsd("Living Room","_googlecast._tcp.",ip,8009);
        c.addNsd("Living Room","_airplay._tcp.",ip,7000);
        assertEquals(2,c.snapshot().size());
    }
    @Test public void doesNotMergeSameServiceNameFromDifferentHosts() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator();
        c.addNsd("Living Room","_googlecast._tcp.",InetAddress.getByName("192.168.1.20"),8009);
        c.addNsd("Living Room","_googlecast._tcp.",InetAddress.getByName("192.168.1.21"),8009);
        assertEquals(2,c.snapshot().size());
    }
    @Test public void reportsManufacturerOnlyWhenDeviceDescriptionSaysSo() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator();
        InetAddress ip=InetAddress.getByName("192.168.1.11");
        SsdpResponse r=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nUSN: uuid:tv1::upnp:rootdevice\r\nST: upnp:rootdevice\r\n\r\n",ip);
        DeviceDescription d=new DeviceDescription("Living Room","TCL","Model X",null,null,"uuid:tv1",
                "urn:schemas-upnp-org:device:Television:1");
        c.addSsdp(r,d);
        assertEquals("TCL",c.snapshot().get(0).manufacturer);
        assertEquals("TV identity confirmed by device description",c.snapshot().get(0).classification);
    }
    @Test public void doesNotMergeMdnsAndSsdpOnlyBecauseIpMatches() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator();
        InetAddress ip=InetAddress.getByName("192.168.1.12");
        c.addNsd("TV","_googlecast._tcp.",ip,8009);
        SsdpResponse r=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nST: upnp:rootdevice\r\n\r\n",ip);
        c.addSsdp(r,null);
        assertEquals(2,c.snapshot().size());
    }
    @Test public void mergesSsdpResponsesByUdn() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator(); InetAddress ip=InetAddress.getByName("192.168.1.10");
        SsdpResponse a=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nUSN: uuid:device::upnp:rootdevice\r\nST: upnp:rootdevice\r\n\r\n",ip);
        SsdpResponse b=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nUSN: uuid:device::urn:test\r\nST: urn:test\r\n\r\n",ip);
        c.addSsdp(a,null); c.addSsdp(b,null); assertEquals(1,c.snapshot().size());
    }
}