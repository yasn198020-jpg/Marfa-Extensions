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
    @Test public void mergesSsdpResponsesByUdn() throws Exception {
        DiscoveryCoordinator c=new DiscoveryCoordinator(); InetAddress ip=InetAddress.getByName("192.168.1.10");
        SsdpResponse a=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nUSN: uuid:device::upnp:rootdevice\r\nST: upnp:rootdevice\r\n\r\n",ip);
        SsdpResponse b=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nUSN: uuid:device::urn:test\r\nST: urn:test\r\n\r\n",ip);
        c.addSsdp(a,null); c.addSsdp(b,null); assertEquals(1,c.snapshot().size());
    }
}