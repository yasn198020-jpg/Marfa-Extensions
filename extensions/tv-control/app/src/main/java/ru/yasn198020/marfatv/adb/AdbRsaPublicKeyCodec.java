/*
 * Copyright 2026 Marfa TV Control contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 */
package ru.yasn198020.marfatv.adb;

import java.math.BigInteger;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * Encodes RSA public keys in the Android-specific format accepted by adbd.
 *
 * This is not X.509, SubjectPublicKeyInfo, or a PEM public key. ADB expects
 * the 524-byte RSAPublicKey structure from android_pubkey.h, Base64 encoded.
 */
public final class AdbRsaPublicKeyCodec {
    public static final int MODULUS_BYTES = 256;
    public static final int MODULUS_WORDS = MODULUS_BYTES / 4;
    public static final int ENCODED_SIZE = 4 + 4 + MODULUS_BYTES + MODULUS_BYTES + 4;

    private static final BigInteger TWO_POW_32 = BigInteger.ONE.shiftLeft(32);
    private static final BigInteger TWO_POW_2048 = BigInteger.ONE.shiftLeft(2048);

    private AdbRsaPublicKeyCodec() { }

    /** Returns the raw 524-byte AOSP AndroidPubkey structure. */
    public static byte[] encode(RSAPublicKey key) {
        if (key == null) throw new IllegalArgumentException("RSA public key is null");
        BigInteger modulus = key.getModulus();
        BigInteger exponent = key.getPublicExponent();
        if (modulus == null || modulus.bitLength() != 2048 || !modulus.testBit(0)) {
            throw new IllegalArgumentException("ADB requires an odd 2048-bit RSA modulus");
        }
        if (exponent == null || exponent.signum() <= 0 ||
                exponent.compareTo(BigInteger.valueOf(0xffffffffL)) > 0) {
            throw new IllegalArgumentException("RSA exponent is outside the ADB uint32 range");
        }

        byte[] result = new byte[ENCODED_SIZE];
        putIntLe(result, 0, MODULUS_WORDS);
        BigInteger n0 = littleEndianToBigInteger(modulus, 4);
        long inverse = n0.modInverse(TWO_POW_32).negate().mod(TWO_POW_32).longValue();
        putIntLe(result, 4, inverse);

        putLittleEndian(modulus, result, 8, MODULUS_BYTES);
        BigInteger rr = TWO_POW_2048.modPow(BigInteger.TWO, modulus);
        putLittleEndian(rr, result, 8 + MODULUS_BYTES, MODULUS_BYTES);
        putIntLe(result, 8 + MODULUS_BYTES * 2, exponent.longValue());
        return result;
    }

    /** Returns the ADB PeerInfo public-key text, including a harmless host label. */
    public static String encodeBase64(RSAPublicKey key, String hostLabel) {
        if (hostLabel == null || hostLabel.trim().isEmpty()) {
            throw new IllegalArgumentException("ADB host label is required");
        }
        if (hostLabel.length() > 128 || hostLabel.indexOf('\n') >= 0 ||
                hostLabel.indexOf('\r') >= 0 || hostLabel.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid ADB host label");
        }
        return Base64.getEncoder().encodeToString(encode(key)) + " " + hostLabel;
    }

    private static BigInteger littleEndianToBigInteger(BigInteger value, int bytes) {
        byte[] bigEndian = toFixedBigEndian(value, bytes);
        reverse(bigEndian);
        return new BigInteger(1, bigEndian);
    }

    private static void putLittleEndian(BigInteger value, byte[] target, int offset, int length) {
        byte[] bigEndian = toFixedBigEndian(value, length);
        for (int i = 0; i < length; i++) target[offset + i] = bigEndian[length - 1 - i];
    }

    private static byte[] toFixedBigEndian(BigInteger value, int length) {
        byte[] source = value.toByteArray();
        int sourceOffset = source.length > 1 && source[0] == 0 ? 1 : 0;
        int sourceLength = source.length - sourceOffset;
        if (sourceLength > length) throw new IllegalArgumentException("Integer does not fit");
        byte[] result = new byte[length];
        System.arraycopy(source, sourceOffset, result, length - sourceLength, sourceLength);
        return result;
    }

    private static void reverse(byte[] bytes) {
        for (int left = 0, right = bytes.length - 1; left < right; left++, right--) {
            byte tmp = bytes[left];
            bytes[left] = bytes[right];
            bytes[right] = tmp;
        }
    }

    private static void putIntLe(byte[] target, int offset, long value) {
        for (int i = 0; i < 4; i++) target[offset + i] = (byte) (value >>> (8 * i));
    }
}
