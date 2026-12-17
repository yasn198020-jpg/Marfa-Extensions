package ru.yasn198020.marfatv.adb;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class AdbPeerInfoTest {
    @Test public void encodesPublicKeyIntoFixedAospPeerInfoBlock() {
        byte[] encoded = AdbPeerInfo.publicKey("ZXhhbXBsZS1hZGItcHVi");
        assertEquals(AdbPeerInfo.SIZE, encoded.length);
        assertEquals(AdbPeerInfo.TYPE_ADB_RSA_PUB_KEY, encoded[0] & 0xff);
        assertEquals("ZXhhbXBsZS1hZGItcHVi",
                AdbPeerInfo.decode(encoded).value);
        assertEquals(0, encoded[1 + "ZXhhbXBsZS1hZGItcHVi".length()]);
    }

    @Test public void decodesDeviceGuidPeerInfo() {
        byte[] encoded = AdbPeerInfo.deviceGuid("tv-guid-123");
        AdbPeerInfo decoded = AdbPeerInfo.decode(encoded);
        assertEquals(AdbPeerInfo.TYPE_ADB_DEVICE_GUID, decoded.type);
        assertEquals("tv-guid-123", decoded.value);
    }

    @Test public void rejectsUnknownPeerInfoType() {
        byte[] encoded = new byte[AdbPeerInfo.SIZE];
        encoded[0] = 9;
        try {
            AdbPeerInfo.decode(encoded);
            fail("unknown peer info type must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsWrongPeerInfoSize() {
        try {
            AdbPeerInfo.decode(new byte[64]);
            fail("peer info must be exactly 8192 bytes");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsEmptyAndOversizedValues() {
        try {
            AdbPeerInfo.publicKey("");
            fail("empty public key must be rejected");
        } catch (IllegalArgumentException expected) { }
        try {
            AdbPeerInfo.deviceGuid(repeat('g', AdbPeerInfo.SIZE));
            fail("value must leave room for type and NUL terminator");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void ignoresBytesAfterFirstNulTerminator() {
        byte[] encoded = new byte[AdbPeerInfo.SIZE];
        encoded[0] = (byte) AdbPeerInfo.TYPE_ADB_DEVICE_GUID;
        byte[] guid = "abc".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(guid, 0, encoded, 1, guid.length);
        encoded[10] = 'x';
        assertEquals("abc", AdbPeerInfo.decode(encoded).value);
    }

    private static String repeat(char c, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) out.append(c);
        return out.toString();
    }
}
