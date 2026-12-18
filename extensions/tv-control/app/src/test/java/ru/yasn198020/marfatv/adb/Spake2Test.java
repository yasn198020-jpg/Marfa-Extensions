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

    @Test
    public void deterministicRandomnessProducesRepeatableProtocolMessages() {
        byte[] client = pw("adb pair client\\0");
        byte[] server = pw("adb pair server\\0");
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
        assertEquals(64, alice.finish(bobMessage).length);
        assertArrayEquals(alice.finish(bobMessage), bob.finish(aliceMessage));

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
