package ru.yasn198020.marfatv.adb;

import static org.junit.Assert.*;
import java.io.*;
import java.util.Arrays;
import org.junit.Test;

public class AdbPairingPacketTest {
    @Test public void writesAndReadsAospHeaderAndPayload() throws Exception {
        byte[] payload = new byte[32];
        for (int i = 0; i < payload.length; i++) payload[i] = (byte) i;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new AdbPairingPacket(AdbPairingPacket.TYPE_SPAKE2_MSG, payload)
                .writeTo(new DataOutputStream(bytes));
        byte[] wire = bytes.toByteArray();
        assertEquals(1, wire[0]);
        assertEquals(0, wire[1]);
        assertEquals(0, wire[2]);
        assertEquals(0, wire[3]);
        assertEquals(0, wire[4]);
        assertEquals(32, wire[5]);
        AdbPairingPacket decoded = AdbPairingPacket.readFrom(
                new DataInputStream(new ByteArrayInputStream(wire)),
                AdbPairingPacket.TYPE_SPAKE2_MSG);
        assertEquals(AdbPairingPacket.TYPE_SPAKE2_MSG, decoded.type);
        assertArrayEquals(payload, decoded.payload);
    }

    @Test public void rejectsWrongVersionTypeAndOversizedLength() throws Exception {
        assertRejected(new byte[]{2,0,0,0,0,1,1}, 0);
        assertRejected(new byte[]{1,9,0,0,0,1,1}, 0);
        assertRejected(new byte[]{1,0,0,0,64,1}, 0);
        assertRejected(new byte[]{1,1,0,0,0,1,1}, 0);
    }

    @Test public void rejectsEmptyPayloadAtConstruction() {
        try {
            new AdbPairingPacket(AdbPairingPacket.TYPE_PEER_INFO, new byte[0]);
            fail("Empty payload accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void assertRejected(byte[] wire, int expectedType) throws Exception {
        try {
            AdbPairingPacket.readFrom(
                    new DataInputStream(new ByteArrayInputStream(wire)), expectedType);
            fail("Malformed packet accepted");
        } catch (IOException expected) { }
    }
}
