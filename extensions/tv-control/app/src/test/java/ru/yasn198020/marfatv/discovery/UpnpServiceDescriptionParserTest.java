package ru.yasn198020.marfatv.discovery;
import org.junit.Test;import java.io.*;import java.nio.charset.StandardCharsets;import static org.junit.Assert.*;
public class UpnpServiceDescriptionParserTest {
 @Test public void extractsActionsAndVolumeSupport()throws Exception {String x="<scpd xmlns='urn:schemas-upnp-org:service-1-0'><actionList><action><name>GetVolume</name></action><action><name>SetVolume</name></action></actionList></scpd>";UpnpServiceDescription d=UpnpServiceDescriptionParser.parse(stream(x));assertTrue(d.supports("GetVolume"));assertTrue(d.supports("SetVolume"));assertTrue(d.supportsVolumeReadWrite());}
 @Test public void doesNotInferMissingActions()throws Exception {String x="<scpd xmlns='urn:schemas-upnp-org:service-1-0'><actionList><action><name>Play</name></action></actionList></scpd>";assertFalse(UpnpServiceDescriptionParser.parse(stream(x)).supportsVolumeReadWrite());}
 @Test public void rejectsOversizedXml()throws Exception {try{UpnpServiceDescriptionParser.parse(new ByteArrayInputStream(new byte[70000]));fail("oversized XML must fail");}catch(IOException expected){}}
 private static InputStream stream(String x){return new ByteArrayInputStream(x.getBytes(StandardCharsets.UTF_8));}
}