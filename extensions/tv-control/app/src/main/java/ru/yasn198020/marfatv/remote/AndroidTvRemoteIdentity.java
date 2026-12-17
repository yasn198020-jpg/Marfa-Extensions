package ru.yasn198020.marfatv.remote;

import android.content.Context;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.cert.X509Certificate;
import java.util.Date;

/** App-private persistent client certificate. Losing it requires pairing again. */
final class AndroidTvRemoteIdentity {
    private static final String FILE_NAME = "android_tv_remote_client.p12";
    private static final String ALIAS = "marfa-tv-remote";
    private static final char[] PASSWORD = "marfa-tv-remote-store".toCharArray();

    final KeyStore keyStore;
    final X509Certificate certificate;

    private AndroidTvRemoteIdentity(KeyStore keyStore, X509Certificate certificate) {
        this.keyStore = keyStore;
        this.certificate = certificate;
    }

    static synchronized AndroidTvRemoteIdentity loadOrCreate(Context context) throws Exception {
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (file.isFile()) {
            try {
                KeyStore store = KeyStore.getInstance("PKCS12");
                FileInputStream in = new FileInputStream(file);
                try { store.load(in, PASSWORD); } finally { in.close(); }
                X509Certificate cert = (X509Certificate) store.getCertificate(ALIAS);
                if (cert != null && store.getKey(ALIAS, PASSWORD) instanceof PrivateKey) {
                    return new AndroidTvRemoteIdentity(store, cert);
                }
            } catch (Exception invalidStore) {
                // A damaged identity cannot be used; generate a new one and pair again.
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();

        long now = System.currentTimeMillis();
        X500Name name = new X500Name("CN=Marfa TV Remote");
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(now), new Date(now - 86400000L),
                new Date(now + 20L * 365L * 86400000L), name, pair.getPublic());
        builder.addExtension(Extension.basicConstraints, false, new BasicConstraints(0));
        builder.addExtension(Extension.subjectAlternativeName, false,
                new GeneralNames(new GeneralName(GeneralName.dNSName, "atvremote")));
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate());
        X509CertificateHolder holder = builder.build(signer);
        X509Certificate cert = new JcaX509CertificateConverter().getCertificate(holder);
        cert.checkValidity(new Date());
        cert.verify(pair.getPublic());

        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry(ALIAS, pair.getPrivate(), PASSWORD,
                new java.security.cert.Certificate[]{cert});
        FileOutputStream out = new FileOutputStream(file);
        try { store.store(out, PASSWORD); } finally { out.close(); }
        return new AndroidTvRemoteIdentity(store, cert);
    }

    RSAPublicKey publicKey() { return (RSAPublicKey) certificate.getPublicKey(); }
    PrivateKey privateKey() throws Exception { return (PrivateKey) keyStore.getKey(ALIAS, PASSWORD); }
    static char[] password() { return PASSWORD.clone(); }
}
