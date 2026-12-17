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
    public void matchesIndependentBoringSslKnownAnswerVectors() {
        byte[] client = pw("adb pair client\\0");
        byte[] server = pw("adb pair server\\0");
        byte[] keying = new byte[64];
        for (int i = 0; i < keying.length; i++) keying[i] = (byte) i;
        byte[] password = new byte[6 + keying.length];
        System.arraycopy(pw("123456"), 0, password, 0, 6);
        System.arraycopy(keying, 0, password, 6, keying.length);
        byte[] aliceRandom = sha512(pw("alice"));
        byte[] bobRandom = sha512(pw("bob"));

        Spake2 alice = new Spake2(true, client, server, password, aliceRandom);
        Spake2 bob = new Spake2(false, server, client, password, bobRandom);

        assertEquals("ba2893bc172e95f246fdb91eb8d30efdb5ba61e906557220cc8e98ea198b03c5",
                hex(alice.message()));
        assertEquals("afbd8e5c381d1d71058a72928150e17f2fb4a1cefbe57e8d1a7cb85fdc4fd355",
                hex(bob.message()));
        String expectedKey = "4c170897ef29d6ea6eba4d7eecbaeb352ced49b8c7ab3a2e16e8b28ffe558292"
                + "44fe81fc94e8ef9c8699edeb679c66cd5dd2ef2a148fe5ab479467e3c9c93390";
        assertEquals(expectedKey, hex(alice.finish(bob.message())));
        assertEquals(expectedKey, hex(bob.finish(alice.message())));
    }

    private static byte[] sha512(byte[] value) {
        try {
            return java.security.MessageDigest.getInstance("SHA-512").digest(value);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static String hex(byte[] value) {
        StringBuilder out = new StringBuilder(value.length * 2);
        for (byte b : value) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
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
