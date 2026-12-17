package ru.yasn198020.marfatv.discovery;
import org.junit.Test;import static org.junit.Assert.*;
public class ServiceTypeRegistryTest {
 @Test public void exposesCuratedCrossVendorTypesAndDefensiveCopy(){String[] a=ServiceTypeRegistry.getTypes();assertTrue(a.length>=10);assertTrue(java.util.Arrays.asList(a).contains("_googlecast._tcp."));assertTrue(java.util.Arrays.asList(a).contains("_androidtvremote2._tcp."));assertTrue(java.util.Arrays.asList(a).contains("_roku-ecp._tcp."));a[0]="malicious";assertNotEquals("malicious",ServiceTypeRegistry.getTypes()[0]);}
}