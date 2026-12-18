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

import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.X509TrustManager;

/**
 * Trust policy used only during ADB wireless pairing.
 *
 * The TV certificate is not used as the peer-authentication credential:
 * SPAKE2 authenticates the pairing peer and its password includes keying
 * material exported from this exact TLS session. This manager therefore
 * accepts a presented X.509 server chain without CA/hostname validation.
 *
 * NEVER install this manager in a general-purpose or HTTPS TLS context.
 */
final class AdbPairingTrustManager implements X509TrustManager {

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType)
            throws CertificateException {
        throw new CertificateException("ADB pairing client context does not accept client certificates");
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType)
            throws CertificateException {
        if (chain == null || chain.length == 0 || chain[0] == null) {
            throw new CertificateException("ADB pairing peer did not present an X.509 certificate");
        }
        if (authType == null || authType.trim().isEmpty()) {
            throw new CertificateException("ADB pairing peer certificate authentication type is missing");
        }
        for (X509Certificate certificate : chain) {
            if (certificate == null) {
                throw new CertificateException("ADB pairing peer certificate chain contains null");
            }
        }
        // Certificate trust is completed by SPAKE2 after the TLS handshake.
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return new X509Certificate[0];
    }
}
