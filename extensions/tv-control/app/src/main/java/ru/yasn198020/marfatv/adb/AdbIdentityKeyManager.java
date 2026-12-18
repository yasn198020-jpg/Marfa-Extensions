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

import java.net.Socket;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedKeyManager;

/**
 * Supplies the app's ADB RSA identity when the ADB TLS peer requests a
 * client certificate. ADB communicates key fingerprints in its CA issuer
 * list, while the actual client certificate is self-signed; therefore alias
 * selection must not use the normal X.509 issuer-DN matching rule.
 *
 * Use only with the dedicated ADB TLS context, never as an app-wide manager.
 */
final class AdbIdentityKeyManager extends X509ExtendedKeyManager {
    private static final String ALIAS = "marfa-adb-client";

    private final AdbIdentityStore.Identity identity;
    private final X509Certificate[] chain;

    AdbIdentityKeyManager(AdbIdentityStore.Identity identity) {
        if (identity == null) throw new IllegalArgumentException("ADB identity is null");
        this.identity = identity;
        this.chain = new X509Certificate[]{identity.certificate};
    }

    @Override
    public String[] getClientAliases(String keyType, Principal[] issuers) {
        return supportsRsa(keyType) ? new String[]{ALIAS} : null;
    }

    @Override
    public String chooseClientAlias(String[] keyTypes, Principal[] issuers, Socket socket) {
        if (keyTypes == null) return null;
        for (String keyType : keyTypes) {
            if (supportsRsa(keyType)) return ALIAS;
        }
        return null;
    }

    @Override
    public String chooseEngineClientAlias(String[] keyTypes, Principal[] issuers,
                                          SSLEngine engine) {
        if (keyTypes == null) return null;
        for (String keyType : keyTypes) {
            if (supportsRsa(keyType)) return ALIAS;
        }
        return null;
    }

    @Override
    public X509Certificate[] getCertificateChain(String alias) {
        return ALIAS.equals(alias) ? chain.clone() : null;
    }

    @Override
    public PrivateKey getPrivateKey(String alias) {
        return ALIAS.equals(alias) ? identity.privateKey : null;
    }

    @Override
    public String[] getServerAliases(String keyType, Principal[] issuers) {
        return null;
    }

    @Override
    public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
        return null;
    }

    @Override
    public String chooseEngineServerAlias(String keyType, Principal[] issuers, SSLEngine engine) {
        return null;
    }

    private static boolean supportsRsa(String keyType) {
        return keyType != null && keyType.toUpperCase(java.util.Locale.US).contains("RSA");
    }
}
