package ru.yasn198020.marfatv.discovery;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class UpnpServiceDescriptionParserTest {
    @Test public void extractsActionsFromScpd() throws Exception {
        String xml="<scpd xmlns='urn:schemas-upnp-org:service-1-0'><actionList><action><name>GetVolume</name></action><action><name>SetVolume</name></action></actionList></scpd>";
        UpnpServiceDescription parsed=UpnpServiceDescriptionParser.parse(stream(xml));
        assertTrue(parsed.actions.contains("GetVolume"));
        assertTrue(parsed.actions.contains("SetVolume"));
    }
    @Test public void ignoresUnknownActionsWithoutInventingVolumeSupport() throws Exception {
        String xml="<scpd><actionList><action><name>Play</name></action></actionList></scpd>";
        UpnpServiceDescription parsed=UpnpServiceDescriptionParser.parse(stream(xml));
        assertFalse(parsed.actions.contains("SetVolume"));
        assertEquals(1,parsed.actions.size());
    }
    @Test public void rejectsOversizedScpd() throws Exception {
        byte[] bytes=new byte[70000];
        try { UpnpServiceDescriptionParser.parse(new ByteArrayInputStream(bytes)); fail("oversized SCPD must be rejected"); }
        catch (java.io.IOException expected) { }
    }
    private static ByteArrayInputStream stream(String xml) { return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)); }
}