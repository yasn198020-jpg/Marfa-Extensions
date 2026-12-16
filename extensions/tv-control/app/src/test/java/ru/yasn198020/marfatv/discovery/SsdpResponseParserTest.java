package ru.yasn198020.marfatv.discovery;

import org.junit.Test;
import java.net.InetAddress;
import static org.junit.Assert.*;

public class SsdpResponseParserTest {
    @Test public void parsesHeadersCaseInsensitively() throws Exception {
        SsdpResponse r=SsdpResponseParser.parse("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.2:80/device.xml\r\nST: upnp:rootdevice\r\n\r\n",InetAddress.getByName("192.168.1.2"));
        assertNotNull(r); assertEquals("http://192.168.1.2:80/device.xml",r.getLocation());
        assertEquals("upnp:rootdevice",r.get("st"));
    }
    @Test public void acceptsResponseWithoutOptionalLocation() throws Exception {
        SsdpResponse r=SsdpResponseParser.parse("HTTP/1.1 200 OK\\r\\nST: upnp:rootdevice\\r\\n\\r\\n",InetAddress.getLoopbackAddress());
        assertNotNull(r); assertNull(r.getLocation());
    }
    @Test public void rejectsResponseWithoutSearchTarget() throws Exception {
        assertNull(SsdpResponseParser.parse("HTTP/1.1 200 OK\\r\\nSERVER: device\\r\\n\\r\\n",InetAddress.getLoopbackAddress()));
    }
    @Test public void rejectsMalformedAndNonSuccessResponses() throws Exception {
        InetAddress ip=InetAddress.getLoopbackAddress();
        assertNull(SsdpResponseParser.parse("garbage",ip));
        assertNull(SsdpResponseParser.parse("HTTP/1.1 404 Not Found\r\nX: y",ip));
    }
    @Test public void rejectsOversizedPackets() throws Exception {
        assertNull(SsdpResponseParser.parse(new String(new char[17000]),InetAddress.getLoopbackAddress()));
    }
}