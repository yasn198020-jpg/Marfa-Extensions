package ru.yasn198020.marfatv.adb;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class Spake2Test {
    private static byte[] pw(String value) {
        return Spake2.ascii(value);
    }

    private static byte[] hex(String value) {
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    @Test
    public void deterministicRandomnessProducesRepeatableProtocolMessages() {
        byte[] client = pw("adb pair client\0");
        byte[] server = pw("adb pair server\0");
        byte[] password = pw("123456");
        byte[] aliceRandom = new byte[64];
        byte[] bobRandom = new byte[64];
        for (int i = 0; i < 64; i++) {
            aliceRandom[i] = (byte) i;
            bobRandom[i] = (byte) (63 - i);
        }

        Spake2 alice = new Spake2(true, client, server, password, aliceRandom);
        Spake2 bob = new Spake2(false, server, client, password, bobRandom);
        byte[] aliceMessage = alice.message();
        byte[] bobMessage = bob.message();
        assertEquals(32, aliceMessage.length);
        assertEquals(32, bobMessage.length);
        // Fixed reference values calculated separately from the BoringSSL SPAKE2 equations.
        assertArrayEquals(hex("e76f501aa675e61c7e6ae406c6675313981cade10f931023098660c6d3439a97"),
                aliceMessage);
        assertArrayEquals(hex("21851c921029710bb2affae903da1d27cc4a4dee89644bfd1df978f5941bb943"),
                bobMessage);
        byte[] expectedKey = hex("96cb1447ebd115926fb372790e3bec254f046f5902f2765e4ed18f125b3cb0ed"
                + "4a61629b4e2be5c2596f61d9ac35df089df5478dc9fa721db09e717384626167");
        assertArrayEquals(expectedKey, alice.finish(bobMessage));
        assertArrayEquals(expectedKey, bob.finish(aliceMessage));

        Spake2 aliceAgain = new Spake2(true, client, server, password, aliceRandom);
        assertArrayEquals(aliceMessage, aliceAgain.message());
    }

    @Test
    public void bothSidesGetTheSameKeyWithTheSamePassword() {
        byte[] client = pw("adb pair client\0");
        byte[] server = pw("adb pair server\0");
        for (int i = 0; i < 5; i++) {
            Spake2 alice = new Spake2(true, client, server, pw("123456-secret" + i));
            Spake2 bob = new Spake2(false, server, client, pw("123456-secret" + i));
            byte[] aliceMessage = alice.message();
            byte[] bobMessage = bob.message();
            assertEquals(32, aliceMessage.length);
            assertEquals(32, bobMessage.length);
            assertArrayEquals(alice.finish(bobMessage), bob.finish(aliceMessage));
        }
    }

    @Test
    public void aWrongPasswordGivesAnotherKey() {
        byte[] client = pw("adb pair client\0");
        byte[] server = pw("adb pair server\0");
        Spake2 alice = new Spake2(true, client, server, pw("123456"));
        Spake2 bob = new Spake2(false, server, client, pw("654321"));
        byte[] aliceMessage = alice.message();
        byte[] bobMessage = bob.message();
        assertFalse(Arrays.equals(alice.finish(bobMessage), bob.finish(aliceMessage)));
    }

    @Test
    public void rejectsMalformedPeerPoint() {
        byte[] client = pw("adb pair client\0");
        byte[] server = pw("adb pair server\0");
        Spake2 alice = new Spake2(true, client, server, pw("123456"));
        alice.message();
        try {
            alice.finish(new byte[31]);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("A malformed SPAKE2 point must be rejected");
    }
}
