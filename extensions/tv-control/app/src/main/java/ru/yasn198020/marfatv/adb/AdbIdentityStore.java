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

import android.content.Context;
import android.security.KeyPairGeneratorSpec;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.Locale;

import javax.security.auth.x500.X500Principal;

/**
 * Persistent per-install ADB RSA identity backed by AndroidKeyStore.
 *
 * The private key is generated and retained by AndroidKeyStore; it is never
 * serialized into app files or preferences. The same key is used for the ADB
 * TLS client certificate and the AndroidPubkey PeerInfo payload.
 */
public final class AdbIdentityStore {
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS = "marfa_adb_identity_v1";
    private static final String KEY_ALGORITHM = "RSA";
    private static final int KEY_SIZE_BITS = 2048;
    private static final long CERTIFICATE_LIFETIME_MILLIS =
            10L * 365L * 24L * 60L * 60L * 1000L;

    private AdbIdentityStore() { }

    public static Identity loadOrCreate(Context context) throws Exception {
        if (context == null) throw new IllegalArgumentException("Context is null");

        KeyStore keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
        keyStore.load(null);

        if (!keyStore.containsAlias(KEY_ALIAS)) {
            generateIdentity(context.getApplicationContext());
            keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
            keyStore.load(null);
        }

        KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
        if (!(entry instanceof KeyStore.PrivateKeyEntry)) {
            throw new IllegalStateException("ADB identity alias is not a private-key entry");
        }

        KeyStore.PrivateKeyEntry privateEntry = (KeyStore.PrivateKeyEntry) entry;
        PrivateKey privateKey = privateEntry.getPrivateKey();
        Certificate certificate = privateEntry.getCertificate();
        if (!(certificate instanceof X509Certificate)) {
            throw new IllegalStateException("ADB identity certificate is missing");
        }
        X509Certificate x509 = (X509Certificate) certificate;
        if (!(x509.getPublicKey() instanceof RSAPublicKey) ||
                !(privateKey.getAlgorithm().equalsIgnoreCase(KEY_ALGORITHM))) {
            throw new IllegalStateException("ADB identity is not RSA");
        }
        x509.checkValidity(new Date());

        RSAPublicKey publicKey = (RSAPublicKey) x509.getPublicKey();
        // Verify that AndroidKeyStore's certificate and private key form a pair.
        byte[] challenge = new byte[32];
        new java.security.SecureRandom().nextBytes(challenge);
        java.security.Signature signer = java.security.Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(challenge);
        byte[] signature = signer.sign();
        signer.initVerify(publicKey);
        signer.update(challenge);
        if (!signer.verify(signature)) {
            throw new SecurityException("ADB identity certificate does not match private key");
        }

        String adbPublicKey = AdbRsaPublicKeyCodec.encodeBase64(publicKey, "marfa@android");
        byte[] fingerprint = MessageDigest.getInstance("SHA-256")
                .digest(publicKey.getEncoded());
        return new Identity(privateKey, x509, publicKey, adbPublicKey, toHex(fingerprint));
    }

    private static void generateIdentity(Context context) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KEY_ALGORITHM, KEYSTORE_PROVIDER);
        long now = System.currentTimeMillis();
        KeyPairGeneratorSpec spec = new KeyPairGeneratorSpec.Builder(context)
                .setAlias(KEY_ALIAS)
                .setKeySize(KEY_SIZE_BITS)
                .setSubject(new X500Principal("C=US, O=Android, CN=Adb"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(new Date(now - 24L * 60L * 60L * 1000L))
                .setEndDate(new Date(now + CERTIFICATE_LIFETIME_MILLIS))
                .build();
        generator.initialize(spec);
        KeyPair generated = generator.generateKeyPair();
        if (!(generated.getPublic() instanceof RSAPublicKey)) {
            throw new IllegalStateException("AndroidKeyStore generated a non-RSA key");
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            out.append(String.format(Locale.US, "%02x", value & 0xff));
        }
        return out.toString();
    }

    public static final class Identity {
        public final PrivateKey privateKey;
        public final X509Certificate certificate;
        public final RSAPublicKey publicKey;
        public final String adbPublicKey;
        /** Lowercase SHA-256 of SubjectPublicKeyInfo DER, without separators. */
        public final String publicKeySha256;

        private Identity(PrivateKey privateKey, X509Certificate certificate,
                         RSAPublicKey publicKey, String adbPublicKey,
                         String publicKeySha256) {
            this.privateKey = privateKey;
            this.certificate = certificate;
            this.publicKey = publicKey;
            this.adbPublicKey = adbPublicKey;
            this.publicKeySha256 = publicKeySha256;
        }
    }
}
