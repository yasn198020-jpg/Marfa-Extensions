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

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

/**
 * One-shot ADB Wireless Debugging pairing client.
 *
 * Call pair() from a worker thread: DNS, TCP connect, TLS handshake and the
 * complete SPAKE2 exchange are blocking operations. The supplied port must be
 * the TV's _adb-tls-pairing._tcp port, not its ADB connect port.
 */
public final class AdbPairingClient {
    public static final int DEFAULT_TIMEOUT_MILLIS = 10000;

    private AdbPairingClient() { }

    /**
     * Performs the AOSP pairing exchange and returns the TV's device GUID.
     * Pairing code is used only in memory and is never logged or persisted.
     */
    public static PairingResult pair(Context context, String host, int port,
                                     String pairingCode) throws Exception {
        return pair(context, host, port, pairingCode, DEFAULT_TIMEOUT_MILLIS);
    }

    /**
     * Blocking pairing operation. Invoke from a background executor, never
     * from the Android main/UI thread.
     */
    public static PairingResult pair(Context context, String host, int port,
                                     String pairingCode, int timeoutMillis) throws Exception {
        if (context == null) throw new IllegalArgumentException("Context is null");
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Pairing host is empty");
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid pairing port");
        if (pairingCode == null || !pairingCode.matches("[0-9]{6}")) {
            throw new IllegalArgumentException("Pairing code must contain exactly six digits");
        }
        if (timeoutMillis < 1000 || timeoutMillis > 60000) {
            throw new IllegalArgumentException("Pairing timeout must be between 1 and 60 seconds");
        }

        AdbIdentityStore.Identity identity = AdbIdentityStore.loadOrCreate(
                context.getApplicationContext());
        SSLContext tlsContext = AdbTlsSupport.createPairingContext(context);
        byte[] exporter = null;
        AdbPairingAuth auth = null;

        try (Socket tcp = new Socket()) {
            tcp.connect(new InetSocketAddress(host.trim(), port), timeoutMillis);
            tcp.setSoTimeout(timeoutMillis);
            tcp.setTcpNoDelay(true);

            try (SSLSocket tls = (SSLSocket) tlsContext.getSocketFactory()
                    .createSocket(tcp, host.trim(), port, true)) {
                AdbTlsSupport.configurePairingSocket(tls);
                tls.setSoTimeout(timeoutMillis);
                tls.startHandshake();

                exporter = AdbTlsSupport.exportPairingKeyMaterial(tls);
                auth = new AdbPairingAuth(true, pairingCode, exporter);

                DataInputStream input = new DataInputStream(tls.getInputStream());
                DataOutputStream output = new DataOutputStream(tls.getOutputStream());

                // SPAKE2: the host/client sends its message first.
                new AdbPairingPacket(AdbPairingPacket.TYPE_SPAKE2_MSG,
                        auth.message()).writeTo(output);
                AdbPairingPacket peerSpake = AdbPairingPacket.readFrom(
                        input, AdbPairingPacket.TYPE_SPAKE2_MSG);
                auth.initialize(peerSpake.payload);

                // Authenticate the peer-info exchange with the SPAKE2-derived
                // AES-GCM channel, starting each direction at sequence number 0.
                byte[] localPeerInfo = AdbPeerInfo.publicKey(identity.adbPublicKey);
                byte[] encryptedLocalPeerInfo = auth.encrypt(localPeerInfo);
                Arrays.fill(localPeerInfo, (byte) 0);
                new AdbPairingPacket(AdbPairingPacket.TYPE_PEER_INFO,
                        encryptedLocalPeerInfo).writeTo(output);
                Arrays.fill(encryptedLocalPeerInfo, (byte) 0);

                AdbPairingPacket encryptedRemotePeerInfo = AdbPairingPacket.readFrom(
                        input, AdbPairingPacket.TYPE_PEER_INFO);
                byte[] remotePeerInfo = auth.decrypt(encryptedRemotePeerInfo.payload);
                try {
                    AdbPeerInfo peer = AdbPeerInfo.decode(remotePeerInfo);
                    if (peer.type != AdbPeerInfo.TYPE_ADB_DEVICE_GUID) {
                        throw new IOException("ADB pairing peer did not return a device GUID");
                    }
                    return new PairingResult(host.trim(), port, peer.value,
                            identity.publicKeySha256);
                } finally {
                    Arrays.fill(remotePeerInfo, (byte) 0);
                }
            }
        } finally {
            if (auth != null) auth.destroy();
            if (exporter != null) Arrays.fill(exporter, (byte) 0);
        }
    }

    public static final class PairingResult {
        public final String host;
        public final int port;
        /** GUID assigned by the ADB pairing service on the TV. */
        public final String deviceGuid;
        /** SHA-256 fingerprint of the Marfa RSA SubjectPublicKeyInfo. */
        public final String publicKeySha256;

        private PairingResult(String host, int port, String deviceGuid,
                              String publicKeySha256) {
            this.host = host;
            this.port = port;
            this.deviceGuid = deviceGuid;
            this.publicKeySha256 = publicKeySha256;
        }
    }
}
