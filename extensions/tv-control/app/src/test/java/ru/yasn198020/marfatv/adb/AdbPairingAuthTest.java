package ru.yasn198020.marfatv.adb;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class AdbPairingAuthTest {
    private static AdbPairingAuth[] pair(String code) {
        byte[] exporter = new byte[64];
        for (int i = 0; i < exporter.length; i++) exporter[i] = (byte) (i * 3 + 1);
        AdbPairingAuth client = new AdbPairingAuth(true, code, exporter);
        AdbPairingAuth server = new AdbPairingAuth(false, code, exporter);
        byte[] clientMessage = client.message();
        byte[] serverMessage = server.message();
        client.initialize(serverMessage);
        server.initialize(clientMessage);
        return new AdbPairingAuth[]{client, server};
    }

    @Test public void encryptedPeerDataRoundTripsInBothDirections() {
        AdbPairingAuth[] pair = pair("123456");
        byte[] first = "peer-info".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] second = "reply".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertArrayEquals(first, pair[1].decrypt(pair[0].encrypt(first)));
        assertArrayEquals(second, pair[0].decrypt(pair[1].encrypt(second)));
    }

    @Test public void eachMessageUsesTheNextSequenceNonce() {
        AdbPairingAuth[] pair = pair("123456");
        byte[] a = pair[0].encrypt(new byte[]{1});
        byte[] b = pair[0].encrypt(new byte[]{1});
        assertFalse(Arrays.equals(a, b));
        assertArrayEquals(new byte[]{1}, pair[1].decrypt(a));
        assertArrayEquals(new byte[]{1}, pair[1].decrypt(b));
    }

    @Test public void modifiedCiphertextIsRejectedWithoutAdvancingReceiveSequence() {
        AdbPairingAuth[] pair = pair("123456");
        byte[] encrypted = pair[0].encrypt(new byte[]{7, 8, 9});
        encrypted[0] ^= 1;
        try {
            pair[1].decrypt(encrypted);
            fail("Tampered ciphertext must fail authentication");
        } catch (SecurityException expected) { }
        encrypted[0] ^= 1;
        assertArrayEquals(new byte[]{7, 8, 9}, pair[1].decrypt(encrypted));
    }

    @Test public void tlsExporterIsBoundIntoThePairingPassword() {
        byte[] one = new byte[64];
        byte[] two = new byte[64];
        two[0] = 1;
        AdbPairingAuth client = new AdbPairingAuth(true, "123456", one);
        AdbPairingAuth server = new AdbPairingAuth(false, "123456", two);
        byte[] cm = client.message();
        byte[] sm = server.message();
        try {
            client.initialize(sm);
            server.initialize(cm);
            byte[] encrypted = client.encrypt(new byte[]{1});
            server.decrypt(encrypted);
            fail("Different TLS exporters must not authenticate");
        } catch (IllegalArgumentException | SecurityException expected) { }
    }

    @Test public void rejectsMalformedPairingCodeAndExporter() {
        try {
            new AdbPairingAuth(true, "12x456", new byte[64]);
            fail("Invalid code accepted");
        } catch (IllegalArgumentException expected) { }
        try {
            new AdbPairingAuth(true, "123456", new byte[32]);
            fail("Invalid exporter accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
