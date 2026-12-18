package ru.yasn198020.marfatv.adb;

import org.junit.Test;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.junit.Assert.*;

public class AdbRsaPublicKeyCodecTest {
    @Test
    public void encodesAospRsa2048Structure() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        RSAPublicKey key = (RSAPublicKey) pair.getPublic();

        byte[] encoded = AdbRsaPublicKeyCodec.encode(key);
        assertEquals(524, encoded.length);
        assertArrayEquals(new byte[]{64, 0, 0, 0},
                new byte[]{encoded[0], encoded[1], encoded[2], encoded[3]});

        BigInteger modulus = fromLittleEndian(encoded, 8, 256);
        assertEquals(key.getModulus(), modulus);
        BigInteger lowWord = modulus.and(BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE));
        BigInteger n0inv = fromLittleEndian(encoded, 4, 4);
        assertEquals(BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE),
                lowWord.multiply(n0inv).mod(BigInteger.ONE.shiftLeft(32)));
        BigInteger rr = fromLittleEndian(encoded, 264, 256);
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(key.getModulus()), rr);
        assertEquals(key.getPublicExponent().intValue(),
                (encoded[520] & 0xff) |
                ((encoded[521] & 0xff) << 8) |
                ((encoded[522] & 0xff) << 16) |
                ((encoded[523] & 0xff) << 24));
    }

    @Test
    public void emitsBase64KeyAndHostLabel() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        RSAPublicKey key = (RSAPublicKey) generator.generateKeyPair().getPublic();

        String value = AdbRsaPublicKeyCodec.encodeBase64(key, "marfa@android");
        String[] parts = value.split(" ", 2);
        assertEquals(2, parts.length);
        assertEquals(524, Base64.getDecoder().decode(parts[0]).length);
        assertEquals("marfa@android", parts[1]);
    }

    @Test
    public void rejectsWrongKeySizeAndUnsafeLabel() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        RSAPublicKey small = (RSAPublicKey) generator.generateKeyPair().getPublic();
        try {
            AdbRsaPublicKeyCodec.encode(small);
            fail("1024-bit key must be rejected");
        } catch (IllegalArgumentException expected) { }

        generator.initialize(2048);
        RSAPublicKey valid = (RSAPublicKey) generator.generateKeyPair().getPublic();
        try {
            AdbRsaPublicKeyCodec.encodeBase64(valid, "bad\nlabel");
            fail("multiline host label must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static BigInteger fromLittleEndian(byte[] source, int offset, int length) {
        byte[] reversed = new byte[length];
        for (int i = 0; i < length; i++) reversed[length - 1 - i] = source[offset + i];
        return new BigInteger(1, reversed);
    }
}
