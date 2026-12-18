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

import org.conscrypt.Conscrypt;

import java.security.Provider;
import java.security.SecureRandom;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;

/**
 * Strict TLS 1.3 support for Android Wireless Debugging pairing.
 *
 * The caller must provide the ADB client identity and the pairing-scoped
 * trust manager. This class deliberately does not install a permissive
 * trust manager and does not fall back to platform TLS implementations.
 */
final class AdbTlsSupport {
    private static final String TLS_PROTOCOL = "TLSv1.3";
    // AOSP's kExportedKeyLabel is a C string; sizeof() includes its trailing NUL.
    private static final String EXPORTER_LABEL = "adb-label\0";
    private static final int EXPORTER_LENGTH = 64;

    private AdbTlsSupport() { }

    /**
     * Creates the dedicated ADB pairing context with the persistent AndroidKeyStore
     * identity and a pairing-only trust manager. The trust manager intentionally
     * accepts the TV certificate because SPAKE2 authenticates the peer and binds
     * that authentication to this TLS session's exporter. Never reuse this context
     * for ordinary HTTPS or other application traffic.
     */
    static SSLContext createPairingContext(Context context) throws Exception {
        AdbIdentityStore.Identity identity = AdbIdentityStore.loadOrCreate(context);
        KeyManager[] keyManagers = new KeyManager[]{new AdbIdentityKeyManager(identity)};
        TrustManager[] trustManagers = new TrustManager[]{new AdbPairingTrustManager()};
        return createContext(keyManagers, trustManagers);
    }

    static SSLContext createContext(KeyManager[] keyManagers,
                                    TrustManager[] trustManagers) throws Exception {
        if (!Conscrypt.isAvailable()) {
            throw new IllegalStateException("Conscrypt native TLS provider is unavailable");
        }
        Provider provider = Conscrypt.newProvider();
        SSLContext context = SSLContext.getInstance(TLS_PROTOCOL, provider);
        context.init(keyManagers, trustManagers, new SecureRandom());
        return context;
    }

    static void configurePairingSocket(SSLSocket socket) throws Exception {
        if (socket == null) throw new IllegalArgumentException("TLS socket is null");
        if (!Conscrypt.isConscrypt(socket)) {
            throw new IllegalArgumentException("ADB pairing requires a Conscrypt TLS socket");
        }
        socket.setUseClientMode(true);
        socket.setEnabledProtocols(new String[]{TLS_PROTOCOL});
        socket.setSoTimeout(10000);
        socket.setTcpNoDelay(true);
    }

    static byte[] exportPairingKeyMaterial(SSLSocket socket) throws Exception {
        if (socket == null || !Conscrypt.isConscrypt(socket)) {
            throw new IllegalArgumentException("ADB pairing requires a Conscrypt TLS socket");
        }
        if (!socket.isConnected() || socket.isClosed()) {
            throw new IllegalStateException("ADB pairing TLS socket is not connected");
        }
        byte[] material = Conscrypt.exportKeyingMaterial(
                socket, EXPORTER_LABEL, null, EXPORTER_LENGTH);
        if (material == null || material.length != EXPORTER_LENGTH) {
            throw new IllegalStateException("TLS exporter did not return exactly 64 bytes");
        }
        return material;
    }
}
