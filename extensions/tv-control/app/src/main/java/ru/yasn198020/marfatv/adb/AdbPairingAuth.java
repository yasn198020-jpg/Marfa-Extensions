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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.engines.AESEngine;
import org.bouncycastle.crypto.generators.HKDFBytesGenerator;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.HKDFParameters;
import org.bouncycastle.crypto.params.KeyParameter;

/** ADB Wireless-debugging SPAKE2 authentication and sequenced AES-128-GCM channel. */
final class AdbPairingAuth {
    private static final byte[] CLIENT_NAME = Spake2.ascii("adb pair client\0");
    private static final byte[] SERVER_NAME = Spake2.ascii("adb pair server\0");
    private static final byte[] HKDF_INFO =
            "adb pairing_auth aes-128-gcm key".getBytes(StandardCharsets.US_ASCII);
    private static final int NONCE_SIZE = 12;
    private static final int TAG_BITS = 128;

    private final Spake2 spake;
    private byte[] aesKey;
    private long encryptSequence;
    private long decryptSequence;

    AdbPairingAuth(boolean client, String pairingCode, byte[] tlsExporter) {
        if (pairingCode == null || !pairingCode.matches("[0-9]{6}")) {
            throw new IllegalArgumentException("Pairing code must contain exactly six digits");
        }
        if (tlsExporter == null || tlsExporter.length != 64) {
            throw new IllegalArgumentException("TLS exporter must contain exactly 64 bytes");
        }
        byte[] code = pairingCode.getBytes(StandardCharsets.US_ASCII);
        byte[] password = new byte[code.length + tlsExporter.length];
        System.arraycopy(code, 0, password, 0, code.length);
        System.arraycopy(tlsExporter, 0, password, code.length, tlsExporter.length);
        try {
            spake = new Spake2(client,
                    client ? CLIENT_NAME : SERVER_NAME,
                    client ? SERVER_NAME : CLIENT_NAME, password);
        } finally {
            Arrays.fill(code, (byte) 0);
            Arrays.fill(password, (byte) 0);
        }
    }

    byte[] message() {
        return spake.message();
    }

    synchronized void initialize(byte[] peerMessage) {
        if (aesKey != null) throw new IllegalStateException("Pairing cipher already initialized");
        byte[] keyMaterial = spake.finish(peerMessage);
        try {
            HKDFBytesGenerator hkdf = new HKDFBytesGenerator(new SHA256Digest());
            hkdf.init(new HKDFParameters(keyMaterial, null, HKDF_INFO));
            aesKey = new byte[16];
            hkdf.generateBytes(aesKey, 0, aesKey.length);
        } finally {
            Arrays.fill(keyMaterial, (byte) 0);
        }
    }

    synchronized byte[] encrypt(byte[] plaintext) {
        requireInitialized();
        if (plaintext == null) throw new IllegalArgumentException("Plaintext is null");
        if (encryptSequence == Long.MAX_VALUE) throw new IllegalStateException("Pairing nonce exhausted");
        byte[] nonce = nonce(encryptSequence++);
        return crypt(true, plaintext, nonce);
    }

    synchronized byte[] decrypt(byte[] ciphertext) {
        requireInitialized();
        if (ciphertext == null || ciphertext.length < 16) {
            throw new IllegalArgumentException("Invalid AES-GCM payload");
        }
        if (decryptSequence == Long.MAX_VALUE) throw new IllegalStateException("Pairing nonce exhausted");
        byte[] nonce = nonce(decryptSequence);
        byte[] plaintext = crypt(false, ciphertext, nonce);
        decryptSequence++;
        return plaintext;
    }

    private byte[] crypt(boolean encrypt, byte[] input, byte[] nonce) {
        GCMBlockCipher cipher = new GCMBlockCipher(new AESEngine());
        cipher.init(encrypt, new AEADParameters(new KeyParameter(aesKey), TAG_BITS, nonce));
        byte[] output = new byte[cipher.getOutputSize(input.length)];
        int length = cipher.processBytes(input, 0, input.length, output, 0);
        try {
            length += cipher.doFinal(output, length);
        } catch (InvalidCipherTextException e) {
            throw new SecurityException("ADB pairing authentication failed", e);
        } finally {
            Arrays.fill(nonce, (byte) 0);
        }
        return length == output.length ? output : Arrays.copyOf(output, length);
    }

    private void requireInitialized() {
        if (aesKey == null) throw new IllegalStateException("Pairing cipher is not initialized");
    }

    private static byte[] nonce(long sequence) {
        byte[] result = new byte[NONCE_SIZE];
        for (int i = 0; i < 8; i++) result[i] = (byte) (sequence >>> (8 * i));
        return result;
    }

    synchronized void destroy() {
        if (aesKey != null) Arrays.fill(aesKey, (byte) 0);
        aesKey = null;
    }
}
