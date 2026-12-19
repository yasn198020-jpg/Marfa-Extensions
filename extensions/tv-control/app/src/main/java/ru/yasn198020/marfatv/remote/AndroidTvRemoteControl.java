package ru.yasn198020.marfatv.remote;

import android.content.Context;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.X509TrustManager;

/** Authenticated Android TV Remote v2 command channel (TCP/TLS port 6466). */
public final class AndroidTvRemoteControl implements Closeable {
    public interface Listener {
        void onReady();
        void onDisconnected(String reason);
    }

    public static final int KEY_HOME = 3;
    public static final int KEY_BACK = 4;
    public static final int KEY_0 = 7;
    public static final int KEY_1 = 8;
    public static final int KEY_2 = 9;
    public static final int KEY_3 = 10;
    public static final int KEY_4 = 11;
    public static final int KEY_5 = 12;
    public static final int KEY_6 = 13;
    public static final int KEY_7 = 14;
    public static final int KEY_8 = 15;
    public static final int KEY_9 = 16;
    public static final int KEY_UP = 19;
    public static final int KEY_DOWN = 20;
    public static final int KEY_LEFT = 21;
    public static final int KEY_RIGHT = 22;
    public static final int KEY_OK = 23;
    public static final int KEY_VOLUME_UP = 24;
    public static final int KEY_VOLUME_DOWN = 25;
    public static final int KEY_POWER = 26;
    public static final int KEY_MENU = 82;
    public static final int KEY_MEDIA_STOP = 86;
    public static final int KEY_MEDIA_NEXT = 87;
    public static final int KEY_MEDIA_PREVIOUS = 88;
    public static final int KEY_MEDIA_REWIND = 89;
    public static final int KEY_MEDIA_FAST_FORWARD = 90;
    public static final int KEY_MEDIA_PLAY = 126;
    public static final int KEY_MEDIA_PAUSE = 127;
    public static final int KEY_MUTE = 164;
    public static final int KEY_INFO = 165;
    public static final int KEY_CHANNEL_UP = 166;
    public static final int KEY_CHANNEL_DOWN = 167;
    public static final int KEY_TV = 170;
    public static final int KEY_TELETEXT = 171;
    public static final int KEY_GUIDE = 172;
    public static final int KEY_DVR = 173;
    public static final int KEY_RADIO = 174;
    public static final int KEY_CAPTIONS = 175;
    public static final int KEY_SETTINGS = 176;
    public static final int KEY_TV_POWER = 177;
    public static final int KEY_PROG_RED = 183;
    public static final int KEY_PROG_GREEN = 184;
    public static final int KEY_PROG_YELLOW = 185;
    public static final int KEY_PROG_BLUE = 186;
    public static final int KEY_TV_INPUT = 178;
    public static final int KEY_ALL_APPS = 284;

    private static final int PORT = 6466;
    private static final int FEATURES = 1 | 2 | 32 | 64 | 512;
    private static final int FIELD_CONFIGURE = 1;
    private static final int FIELD_SET_ACTIVE = 2;
    private static final int FIELD_PING_REQUEST = 8;
    private static final int FIELD_PING_RESPONSE = 9;
    private static final int FIELD_KEY_INJECT = 10;
    private static final int FIELD_POWER_STATE = 40;
    private static final int FIELD_APP_LINK_LAUNCH_REQUEST = 90;
    private static final int FIELD_VOLUME_INFO = 50;

    private final String host;
    private final AndroidTvRemoteIdentity identity;
    private final Listener listener;
    private volatile boolean connected;
    private volatile boolean closed;
    private volatile int negotiatedFeatures;
    private volatile String diagnosticStage = "Создан объект управления";
    private volatile String lastIncomingMessage = "нет";
    private volatile String lastIncomingHex = "нет";
    private volatile String lastDiagnosticError = "нет";
    private volatile String lastAppLink = "не отправлялась";
    private volatile String lastAppLinkSendStatus = "не отправлялась";
    private volatile String lastAppLinkPayloadHex = "нет";
    private volatile long lastAppLinkAttemptTime;
    private volatile long lastAppLinkWriteTime;
    private volatile String lastReaderFailure = "нет";
    private volatile String lastRemoteError = "не получена";
    private volatile long lastDiagnosticTime;
    private SSLSocket socket;
    private final Object writeLock = new Object();

    public AndroidTvRemoteControl(Context context, String host, Listener listener) throws Exception {
        if (host == null || host.trim().isEmpty()) throw new IOException("Не указан IP телевизора");
        this.host = host;
        this.listener = listener;
        this.identity = AndroidTvRemoteIdentity.loadOrCreate(context);
    }

    /** Returns a copyable diagnostic snapshot without changing the active connection. */
    public synchronized String getDiagnosticReport() {
        return "Android TV Remote v2 — диагностический отчёт\n"
                + "Телевизор: " + host + ":" + PORT + "\n"
                + "Этап: " + diagnosticStage + "\n"
                + "Подключено: " + isConnected() + "\n"
                + "TLS handshake: " + (tlsHandshakeCompleted ? "успешно завершён" : "не завершён") + "\n"
                + "Возможности ТВ (mask): " + (tvFeatures < 0 ? "не получены" : String.valueOf(tvFeatures)) + "\n"
                + "Возможности согласованы (mask): " + negotiatedFeatures + "\n"
                + "APP_LINK поддерживается по объявленным возможностям: " + supportsAppLinks() + "\n"
                + "Последняя команда APP_LINK: " + lastAppLink + "\n"
                + "APP_LINK: " + lastAppLinkSendStatus + "\n"
                + "Время попытки APP_LINK (ms): " + lastAppLinkAttemptTime + "\n"
                + "Время успешной записи APP_LINK (ms): " + lastAppLinkWriteTime + "\n"
                + "Payload APP_LINK (hex): " + lastAppLinkPayloadHex + "\n"
                + "Последняя ошибка reader: " + lastReaderFailure + "\n"
                + "Ошибка, возвращённая ТВ: " + lastRemoteError + "\n"
                + "Последнее входящее сообщение: " + lastIncomingMessage + "\n"
                + "Последний входящий кадр (hex): " + lastIncomingHex + "\n"
                + "Последняя ошибка: " + lastDiagnosticError + "\n"
                + "Время последнего события (ms): " + lastDiagnosticTime + "\n";
    }

    private volatile int tvFeatures = -1;
    private volatile boolean tlsHandshakeCompleted;

    private synchronized void diagnostic(String stage, String error) {
        diagnosticStage = stage;
        if (error != null) lastDiagnosticError = error;
        lastDiagnosticTime = System.currentTimeMillis();
    }

    private void recordIncoming(String phase, byte[] frame, AndroidTvRemoteProto.Message message) {
        lastIncomingMessage = phase + ": " + message.describe();
        lastIncomingHex = toHexPreview(frame);
        diagnosticStage = phase + " — получено сообщение";
        lastDiagnosticTime = System.currentTimeMillis();
    }

    private String toHexPreview(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int limit = Math.min(bytes.length, 96);
        for (int i = 0; i < limit; i++) out.append(String.format(java.util.Locale.US, "%02X", bytes[i] & 0xff));
        if (bytes.length > limit) out.append("… (всего ").append(bytes.length).append(" байт)");
        return out.toString();
    }

    /** Completes the TV-driven Remote v2 handshake and starts the ping reader. */
    public void connect() throws Exception {
        diagnostic("Подготовка TLS", null);
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(identity.keyStore, AndroidTvRemoteIdentity.password());
        X509TrustManager trust = new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) { }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(kmf.getKeyManagers(), new X509TrustManager[]{trust}, new SecureRandom());
        socket = (SSLSocket) ssl.getSocketFactory().createSocket();
        socket.connect(new InetSocketAddress(host, PORT), 6000);
        diagnostic("TCP подключён к порту 6466", null);
        socket.setSoTimeout(8000);
        socket.setEnabledProtocols(new String[]{"TLSv1.2"});
        socket.startHandshake();
        tlsHandshakeCompleted = true;
        diagnostic("TLS handshake завершён", null);

        boolean ready = false;
        int messages = 0;
        while (!ready && messages++ < 8) {
            byte[] incomingFrame = AndroidTvRemoteProto.readFrame(socket.getInputStream());
            AndroidTvRemoteProto.Message message = AndroidTvRemoteProto.parse(incomingFrame);
            recordIncoming("Согласование", incomingFrame, message);
            if (message.has(FIELD_CONFIGURE)) {
                // Negotiate only capabilities the TV itself advertises. Sending APP_LINK
                // without support can make some vendor implementations close the channel.
                AndroidTvRemoteProto.Message config = message.message(FIELD_CONFIGURE);
                tvFeatures = (int) config.number(1, 0);
                negotiatedFeatures = FEATURES & tvFeatures;
                diagnostic("Получен CONFIGURE от ТВ; features=" + tvFeatures, null);
                AndroidTvRemoteProto.Writer deviceInfo = new AndroidTvRemoteProto.Writer()
                        .varint(3, 1).string(4, "1").string(5, "atvremote").string(6, "1.0.0");
                AndroidTvRemoteProto.Writer configure = new AndroidTvRemoteProto.Writer()
                        .varint(1, negotiatedFeatures).message(2, deviceInfo);
                write(new AndroidTvRemoteProto.Writer().message(FIELD_CONFIGURE, configure).toByteArray());
                diagnostic("CONFIGURE отправлен; ожидаю SET_ACTIVE", null);
            } else if (message.has(FIELD_SET_ACTIVE)) {
                AndroidTvRemoteProto.Writer active = new AndroidTvRemoteProto.Writer().varint(1, negotiatedFeatures);
                write(new AndroidTvRemoteProto.Writer().message(FIELD_SET_ACTIVE, active).toByteArray());
                diagnostic("SET_ACTIVE отправлен; handshake завершён на стороне клиента (ответ ТВ отдельно не подтверждён)", null);
                // The TV's SET_ACTIVE acknowledgement completes the handshake.
                ready = true;
            } else if (message.has(FIELD_PING_REQUEST)) {
                write(pingResponse(message.number(FIELD_PING_REQUEST, 0)));
            } else if (message.has(FIELD_POWER_STATE) || message.has(FIELD_VOLUME_INFO)) {
                // TV state notifications may arrive during startup; they are not handshake errors.
            } else {
                throw new IOException("Неожиданное сообщение при запуске пульта Android TV Remote: "
                        + message.describe());
            }
        }
        if (!ready) throw new IOException("Телевизор не завершил запуск канала управления");
        socket.setSoTimeout(0);
        connected = true;
        diagnostic("Пульт подключён; запущен reader", null);
        if (listener != null) listener.onReady();
        Thread reader = new Thread(new Runnable() {
            @Override public void run() { readLoop(); }
        }, "Marfa-AndroidTVRemote-Reader");
        reader.setDaemon(true);
        reader.start();
    }

    public boolean isConnected() { return connected && socket != null && !socket.isClosed(); }

    public boolean supportsAppLinks() {
        return (negotiatedFeatures & 512) != 0;
    }

    public void sendKey(int keyCode) throws IOException {
        if (!isConnected()) throw new IOException("Пульт не подключён к телевизору");
        AndroidTvRemoteProto.Writer key = new AndroidTvRemoteProto.Writer()
                .varint(1, keyCode).varint(2, 3);
        write(new AndroidTvRemoteProto.Writer().message(FIELD_KEY_INJECT, key).toByteArray());
    }

    /**
     * Requests an app launch using Android TV Remote v2 APP_LINK.
     * The TV may ignore unsupported links; successful socket write is not launch confirmation.
     */
    public void sendAppLink(String appLink) throws IOException {
        lastAppLink = appLink == null ? "null" : appLink;
        lastAppLinkAttemptTime = System.currentTimeMillis();
        lastAppLinkWriteTime = 0L;
        lastAppLinkPayloadHex = "не сформирован";
        lastAppLinkSendStatus = "начата проверка; запись ещё не выполнена";
        diagnostic("Подготовка APP_LINK", null);
        if (!isConnected()) {
            lastAppLinkSendStatus = "не отправлен: пульт не подключён";
            throw new IOException("Пульт не подключён к телевизору");
        }
        if (!supportsAppLinks()) {
            lastAppLinkSendStatus = "не отправлен: ТВ не объявил поддержку APP_LINK";
            throw new IOException("Телевизор не объявил поддержку APP_LINK; команда не отправлена");
        }
        if (appLink == null || appLink.trim().isEmpty()
                || appLink.length() > 2048
                || !appLink.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) {
            lastAppLinkSendStatus = "не отправлен: некорректная ссылка";
            throw new IllegalArgumentException("Некорректная ссылка приложения");
        }
        AndroidTvRemoteProto.Writer request = new AndroidTvRemoteProto.Writer()
                .string(1, appLink.trim());
        byte[] payload = new AndroidTvRemoteProto.Writer()
                .message(FIELD_APP_LINK_LAUNCH_REQUEST, request).toByteArray();
        lastAppLinkPayloadHex = toHexPreview(payload);
        lastAppLinkSendStatus = "payload сформирован (" + payload.length
                + " байт); выполняется запись в TLS-сокет";
        diagnostic("APP_LINK сформирован; запись в TLS-сокет", null);
        try {
            write(payload);
            lastAppLinkWriteTime = System.currentTimeMillis();
            lastAppLinkSendStatus = "записан в TLS-сокет; ответ/запуск ТВ не подтверждён";
            diagnostic("APP_LINK записан в TLS-сокет; ожидаю входящие сообщения", null);
        } catch (IOException e) {
            lastAppLinkSendStatus = "ошибка записи: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage());
            diagnostic("Ошибка записи APP_LINK", lastAppLinkSendStatus);
            throw e;
        }
    }

    private byte[] pingResponse(long value) {
        AndroidTvRemoteProto.Writer response = new AndroidTvRemoteProto.Writer().varint(1, value);
        return new AndroidTvRemoteProto.Writer().message(FIELD_PING_RESPONSE, response).toByteArray();
    }

    private void write(byte[] payload) throws IOException {
        synchronized (writeLock) {
            SSLSocket current = socket;
            if (current == null || current.isClosed() || !current.isConnected()) {
                throw new IOException("Соединение с телевизором уже закрыто");
            }
            try {
                AndroidTvRemoteProto.writeFrame(current.getOutputStream(), payload);
            } catch (IOException e) {
                throw new IOException("Ошибка записи команды в канал Android TV Remote: "
                        + e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage()), e);
            }
        }
    }

    private void readLoop() {
        String reason = "Соединение с телевизором закрыто";
        try {
            while (!closed && socket != null && !socket.isClosed()) {
                byte[] incomingFrame = AndroidTvRemoteProto.readFrame(socket.getInputStream());
                AndroidTvRemoteProto.Message message = AndroidTvRemoteProto.parse(incomingFrame);
                recordIncoming("Рабочий канал", incomingFrame, message);
                if (message.has(3)) {
                    AndroidTvRemoteProto.Message remoteError = message.message(3);
                    long errorCode = remoteError.number(1, -1);
                    String rejectedRequest = "не передан";
                    if (remoteError.has(2)) {
                        rejectedRequest = remoteError.message(2).describe();
                    }
                    String detail = "RemoteError от ТВ: code=" + errorCode
                            + "; вложенный запрос: " + rejectedRequest;
                    lastRemoteError = detail;
                    lastAppLinkSendStatus = "ТВ вернул ошибку: " + detail;
                    diagnostic("Телевизор отклонил команду Remote v2", detail);
                } else if (message.has(FIELD_PING_REQUEST)) {
                    write(pingResponse(message.number(FIELD_PING_REQUEST, 0)));
                } else if (message.has(FIELD_POWER_STATE) || message.has(FIELD_VOLUME_INFO)) {
                    // State notifications are valid TV-to-phone messages. The remote remains active.
                }
            }
        } catch (Exception e) {
            reason = e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage());
            lastReaderFailure = reason;
            diagnostic("Ошибка чтения рабочего канала", reason);
        } finally {
            boolean wasConnected = connected;
            connected = false;
            if (wasConnected && !closed) diagnostic("Соединение потеряно", reason);
            if (wasConnected && !closed && listener != null) listener.onDisconnected(reason);
            closeSocket();
        }
    }

    private void closeSocket() {
        synchronized (writeLock) {
            SSLSocket current = socket;
            socket = null;
            if (current != null) try { current.close(); } catch (IOException ignored) { }
        }
    }

    @Override public void close() {
        closed = true;
        connected = false;
        closeSocket();
    }
}
