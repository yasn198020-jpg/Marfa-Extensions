package ru.yasn198020.marfatv.discovery;

import org.junit.Test;
import static org.junit.Assert.*;

public class ServiceTypeRegistryTest {
    @Test public void exposesOnlyCuratedTypesAndReturnsDefensiveCopy() {
        String[] a=ServiceTypeRegistry.getTypes(); assertEquals(4,a.length);
        a[0]="malicious"; assertEquals("_googlecast._tcp.",ServiceTypeRegistry.getTypes()[0]);
    }
}