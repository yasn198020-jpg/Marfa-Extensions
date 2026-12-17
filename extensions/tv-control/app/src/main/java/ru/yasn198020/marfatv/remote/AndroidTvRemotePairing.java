package ru.yasn198020.marfatv.remote;

import android.content.Context;

import java.io.Closeable;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Locale;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.X509TrustManager;

/** Two-stage Android TV Remote v2 pairing. Keep the session open while the user reads the TV code. */
public final class AndroidTvRemotePairing implements Closeable {
    private static final int PAIRING_PORT = 6467;
    private static final int PROTOCOL_VERSION = 2;
    private static final int STATUS_OK = 200;
    private static final int FIELD_STATUS = 2;
    private static final int FIELD_PAIRING_REQUEST_ACK = 11;
    private static final int FIELD_OPTIONS = 20;
    private static final int FIELD_CONFIGURATION_ACK = 31;
    private static final int FIELD_SECRET_ACK = 41;

    private final String host;
    private final AndroidTvRemoteIdentity identity;
    private SSLSocket socket;
    private X509Certificate serverCertificate;

    private AndroidTvRemotePairing(String host, AndroidTvRemoteIdentity identity) {
        this.host = host;
        this.identity = identity;
    }

    /** Opens TLS and advances the protocol until the TV has displayed its six-character code. */
    public static AndroidTvRemotePairing begin(Context context, String host) throws Exception {
        if (host == null || host.trim().isEmpty()) throw new IOException("Не указан IP телевизора");
        AndroidTvRemoteIdentity identity = AndroidTvRemoteIdentity.loadOrCreate(context);
        AndroidTvRemotePairing session = new AndroidTvRemotePairing(host, identity);
        try {
            session.open();
            session.exchangeUntilCode();
            session.socket.setSoTimeout(0);
            return session;
        } catch (Exception e) {
            session.close();
            throw session.diagnostic("установка TLS-соединения / начальный обмен", e);
        }
    }

    private void open() throws Exception {
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(identity.keyStore, AndroidTvRemoteIdentity.password());
        X509TrustManager capture = new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {
                if (chain != null && chain.length > 0) serverCertificate = chain[0];
            }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(kmf.getKeyManagers(), new X509TrustManager[]{capture}, new SecureRandom());
        socket = (SSLSocket) ssl.getSocketFactory().createSocket();
        socket.connect(new InetSocketAddress(host, PAIRING_PORT), 6000);
        socket.setSoTimeout(10000);
        socket.setEnabledProtocols(new String[]{"TLSv1.2"});
        socket.startHandshake();
        if (serverCertificate == null) {
            java.security.cert.Certificate[] chain = socket.getSession().getPeerCertificates();
            if (chain.length > 0) serverCertificate = (X509Certificate) chain[0];
        }
    }

    private void exchangeUntilCode() throws Exception {
        AndroidTvRemoteProto.Writer request = outer();
        AndroidTvRemoteProto.Writer pairing = new AndroidTvRemoteProto.Writer()
                .string(1, "atvremote").string(2, "Marfa");
        request.message(10, pairing);
        AndroidTvRemoteProto.writeFrame(socket.getOutputStream(), request.toByteArray());

        for (int i = 0; i < 4; i++) {
            String stage = "ожидание ответа телевизора #" + (i + 1);
            try {
                byte[] frame = AndroidTvRemoteProto.readFrame(socket.getInputStream());
                stage = "разбор ответа телевизора #" + (i + 1);
                AndroidTvRemoteProto.Message reply = AndroidTvRemoteProto.parse(frame);
                stage = "проверка статуса телевизора";
                checkStatus(reply);
                if (reply.has(FIELD_PAIRING_REQUEST_ACK)) {
                    stage = "отправка options";
                    AndroidTvRemoteProto.Writer encoding = new AndroidTvRemoteProto.Writer()
                            .varint(1, 3).varint(2, 6);
                    AndroidTvRemoteProto.Writer options = new AndroidTvRemoteProto.Writer()
                            .message(1, encoding).varint(3, 1);
                    AndroidTvRemoteProto.writeFrame(socket.getOutputStream(),
                            outer().message(FIELD_OPTIONS, options).toByteArray());
                } else if (reply.has(FIELD_OPTIONS)) {
                    stage = "отправка configuration";
                    AndroidTvRemoteProto.Writer encoding = new AndroidTvRemoteProto.Writer()
                            .varint(1, 3).varint(2, 6);
                    AndroidTvRemoteProto.Writer config = new AndroidTvRemoteProto.Writer()
                            .message(1, encoding).varint(2, 1);
                    AndroidTvRemoteProto.writeFrame(socket.getOutputStream(),
                            outer().message(30, config).toByteArray());
                } else if (reply.has(FIELD_CONFIGURATION_ACK)) {
                    return;
                } else {
                    throw new IOException("Неожиданный ответ телевизора на запрос сопряжения");
                }
            } catch (Exception ex) {
                throw diagnostic(stage, ex);
            }
        }
        throw new IOException("Телевизор не завершил подготовку сопряжения");
    }
    /** Sends the certificate-bound proof derived from the six-character hexadecimal code. */
    public void finish(String code) throws Exception {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.US);
        if (normalized.length() != 6 || !normalized.matches("[0-9A-F]{6}")) {
            throw new IOException("Введите шестизначный код с экрана телевизора");
        }
        if (serverCertificate == null) throw new IOException("Не удалось получить сертификат телевизора");
        RSAPublicKey client = identity.publicKey();
        RSAPublicKey server = (RSAPublicKey) serverCertificate.getPublicKey();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(unsigned(client.getModulus()));
        sha.update(unsigned(client.getPublicExponent()));
        sha.update(unsigned(server.getModulus()));
        sha.update(unsigned(server.getPublicExponent()));
        sha.update(new byte[]{
                (byte) Integer.parseInt(normalized.substring(2, 4), 16),
                (byte) Integer.parseInt(normalized.substring(4, 6), 16)
        });
        byte[] proof = sha.digest();
        if ((proof[0] & 0xff) != Integer.parseInt(normalized.substring(0, 2), 16)) {
            throw new IOException("Код не совпадает. Проверьте символы на экране телевизора.");
        }
        AndroidTvRemoteProto.Writer secret = new AndroidTvRemoteProto.Writer().bytes(1, proof);
        AndroidTvRemoteProto.writeFrame(socket.getOutputStream(),
                outer().message(40, secret).toByteArray());
        AndroidTvRemoteProto.Message reply;
        try {
            byte[] frame = AndroidTvRemoteProto.readFrame(socket.getInputStream());
            reply = AndroidTvRemoteProto.parse(frame);
            checkStatus(reply);
        } catch (Exception ex) {
            throw diagnostic("ожидание подтверждения secret_ack", ex);
        }
        if (!reply.has(FIELD_SECRET_ACK)) throw new IOException("Телевизор не подтвердил сопряжение");
        close();
    }

    private AndroidTvRemoteProto.Writer outer() {
        return new AndroidTvRemoteProto.Writer().varint(1, PROTOCOL_VERSION).varint(FIELD_STATUS, STATUS_OK);
    }

    private IOException diagnostic(String stage, Exception cause) {
        return new IOException("Android TV Remote: " + stage + "\nУстройство: " + host + ":" + PAIRING_PORT
                + "\nПричина: " + (cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()), cause);
    }

    private void checkStatus(AndroidTvRemoteProto.Message message) throws IOException {
        if (!message.has(FIELD_STATUS)) throw new IOException("В ответе телевизора отсутствует обязательное поле status");
        long status = message.number(FIELD_STATUS, -1);
        if (status != STATUS_OK) {
            if (status == 401) throw new IOException("Телевизор отклонил параметры сопряжения");
            if (status == 402) throw new IOException("Телевизор отклонил код сопряжения");
            throw new IOException("Ошибка сопряжения, статус телевизора: " + status);
        }
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        return bytes.length > 1 && bytes[0] == 0
                ? java.util.Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }

    @Override public void close() {
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) { }
            socket = null;
        }
    }
}
