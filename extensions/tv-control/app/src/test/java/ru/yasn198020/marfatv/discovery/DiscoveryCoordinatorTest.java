package ru.yasn198020.marfatv.discovery;
import org.junit.Test;import java.net.InetAddress;import static org.junit.Assert.*;
public class DiscoveryCoordinatorTest {
 @Test public void mergesDifferentMdnsServicesFromSameIp()throws Exception {DiscoveryCoordinator c=new DiscoveryCoordinator();InetAddress ip=InetAddress.getByName("192.168.1.127");c.addNsd("Living TV","_googlecast._tcp.",ip,8009);c.addNsd("Living TV","_androidtvremote2._tcp.",ip,6466);assertEquals(1,c.snapshot().size());assertEquals(2,c.snapshot().get(0).serviceTypes.size());}
 @Test public void preservesHumanReadableNameWhenMerging()throws Exception {DiscoveryCoordinator c=new DiscoveryCoordinator();InetAddress ip=InetAddress.getByName("192.168.1.127");c.addNsd("BeyondTV2-abcd","_googlecast._tcp.",ip,8009);c.addNsd("телевизор дома","_airplay._tcp.",ip,7000);assertEquals("телевизор дома",c.snapshot().get(0).displayName());}
}