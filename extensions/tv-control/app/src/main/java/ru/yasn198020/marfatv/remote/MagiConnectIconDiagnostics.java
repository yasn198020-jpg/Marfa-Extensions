package ru.yasn198020.marfatv.remote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Read-only diagnostics for dynamic HTTP resources advertised by TCL MagiConnect.
 * PACKAGEINFO is exploratory; 225 screenshot URL is documented by protocol research.
 */
public final class MagiConnectIconDiagnostics {
    private static final int TCP_PORT = 6553;
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_FRAME = 1024 * 1024;
    private static final byte[] AES_KEY = "tnscreentnscreen".getBytes(StandardCharsets.UTF_8);
    private static final byte[] AES_IV = hex("1234567890abcdef1234567890abcdef");

    private MagiConnectIconDiagnostics() { }

    public static String run(String host, List<MagiConnectAppsClient.App> apps) {
        StringBuilder out = new StringBuilder();
        long started = System.currentTimeMillis();
        out.append("TCL MagiConnect — диагностика динамических HTTP-ресурсов\n");
        out.append("Телевизор: ").append(host).append("\n");
        out.append("TCP-команды: 6553; проверяются только адреса, выданные телевизором.\n");
        out.append("Сканирование диапазонов портов не выполняется.\n\n");

        Set<Integer> iconPorts = new LinkedHashSet<>();
        List<URL> iconUrls = new ArrayList<>();
        if (apps != null) {
            for (MagiConnectAppsClient.App app : apps) {
                if (app == null || app.iconUrl == null || app.iconUrl.trim().isEmpty()) continue;
                try {
                    URL url = new URL(app.iconUrl.trim());
                    if (!"http".equalsIgnoreCase(url.getProtocol())
                            || !host.equalsIgnoreCase(url.getHost())) {
                        out.append("URL значка пропущен (не HTTP или другой host): ")
                                .append(app.packageName).append("\n");
                        continue;
                    }
                    iconUrls.add(url);
                    iconPorts.add(url.getPort() >= 0 ? url.getPort() : url.getDefaultPort());
                } catch (Exception e) {
                    out.append("Некорректный URL значка для ")
                            .append(app.packageName).append(": ").append(e.getMessage()).append("\n");
                }
            }
        }
        out.append("1. URL из 223>>GET: ").append(iconUrls.size()).append("\n");
        out.append("Динамические HTTP-порты из ответа: ").append(iconPorts).append("\n");

        if (!iconUrls.isEmpty()) {
            int tested = 0;
            for (URL url : iconUrls) {
                if (tested++ >= 3) break;
                out.append("Проверка значка ").append(url.getPort() >= 0 ? url.getPort() : 80)
                        .append(" / ").append(shortPath(url.getPath())).append(": ")
                        .append(probeHttp(url, host)).append("\n");
            }
        } else {
            out.append("Нет URL значков для проверки.\n");
        }

        String samplePackage = apps != null && !apps.isEmpty()
                ? apps.get(0).packageName : "ru.kinopoisk.tv";
        String packageResponse = null;
        try {
            packageResponse = sendCommand(host, "223>>PACKAGEINFO>>" + samplePackage);
            out.append("\n2. Экспериментальный запрос PACKAGEINFO для ")
                    .append(samplePackage).append(":\n");
            out.append(limit(packageResponse, 1800)).append("\n");
        } catch (Exception e) {
            out.append("\n2. PACKAGEINFO: ").append(error(e)).append("\n");
        }

        URL packageUrl = extractHttpUrl(packageResponse, host);
        if (packageUrl != null) {
            out.append("URL из PACKAGEINFO: ").append(packageUrl).append("\n");
            out.append("Проверка URL PACKAGEINFO: ").append(probeHttp(packageUrl, host)).append("\n");
        } else {
            out.append("URL из ответа PACKAGEINFO не извлечён.\n");
        }

        String screenshotResponse = null;
        try {
            screenshotResponse = sendCommand(host, "225>>");
            out.append("\n3. Запрос снимка 225>> (только получение URL):\n");
            out.append(limit(screenshotResponse, 1200)).append("\n");
        } catch (Exception e) {
            out.append("\n3. Запрос 225>>: ").append(error(e)).append("\n");
        }

        URL screenshotUrl = extractHttpUrl(screenshotResponse, host);
        if (screenshotUrl != null) {
            out.append("URL снимка: ").append(screenshotUrl).append("\n");
            out.append("Проверка HTTP снимка: ").append(probeHttp(screenshotUrl, host)).append("\n");
        } else {
            out.append("URL снимка не найден в ответе 225.\n");
        }

        out.append("\n4. Итог диагностики\n");
        out.append("Порты значков из 223>>GET: ").append(iconPorts).append("\n");
        out.append("PACKAGEINFO: ").append(packageResponse == null ? "нет ответа" : "ответ получен").append("\n");
        out.append("225 screenshot: ").append(screenshotResponse == null ? "нет ответа" : "ответ получен").append("\n");
        out.append("Время диагностики: ").append(System.currentTimeMillis() - started).append(" мс\n");
        out.append("Примечание: 273 не отправляется — его формат и назначение не подтверждены для этой модели.\n");
        return out.toString();
    }

    private static String sendCommand(String host, String command) throws Exception {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, TCP_PORT), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());

            String clientId = UUID.randomUUID().toString().replace("-", "");
            writeFrame(output, ("159>>Marfa TV Control>>1>>" + clientId + ">>1")
                    .getBytes(StandardCharsets.UTF_8));
            String identity = new String(readFrame(input), StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            String[] fields = identity.split(">>", -1);
            if (fields.length == 0 || !"159".equals(fields[0])) {
                throw new IOException("Идентификация отклонена: " + limit(identity, 300));
            }
            int algorithm = -1;
            if (fields.length > 6 && !fields[6].trim().isEmpty()) {
                algorithm = Integer.parseInt(fields[6].trim());
            }
            if (algorithm != -1 && algorithm != 0 && algorithm != 1) {
                throw new IOException("Неподдерживаемый алгоритм: " + algorithm);
            }
            byte[] payload = command.getBytes(StandardCharsets.UTF_8);
            if (algorithm == 1) payload = crypt(Cipher.ENCRYPT_MODE, payload);
            writeFrame(output, payload);
            byte[] response = readFrame(input);
            if (algorithm == 1) response = crypt(Cipher.DECRYPT_MODE, response);
            return new String(response, StandardCharsets.UTF_8).replace("\u0000", "").trim();
        }
    }

    private static String probeHttp(URL url, String expectedHost) {
        int port = url.getPort() >= 0 ? url.getPort() : url.getDefaultPort();
        long started = System.currentTimeMillis();
        try {
            if (!"http".equalsIgnoreCase(url.getProtocol())
                    || !expectedHost.equalsIgnoreCase(url.getHost())) {
                return "пропуск: протокол/адрес не совпадает с ТВ";
            }
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(url.getHost(), port), 2500);
                socket.setSoTimeout(3000);
                String path = url.getFile();
                if (path == null || path.isEmpty()) path = "/";
                String request = "GET " + path + " HTTP/1.1\r\n"
                        + "Host: " + url.getHost() + ":" + port + "\r\n"
                        + "Accept: image/png,image/*,*/*\r\n"
                        + "Connection: close\r\n"
                        + "User-Agent: Marfa-TV-Control-Diagnostic/1.0\r\n\r\n";
                socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().flush();
                String status = readLine(new BufferedInputStream(socket.getInputStream()));
                if (status == null) return "TCP подключён, HTTP-ответ пустой ("
                        + (System.currentTimeMillis() - started) + " мс)";
                return status + " (" + (System.currentTimeMillis() - started) + " мс)";
            }
        } catch (Exception e) {
            return error(e) + " (" + (System.currentTimeMillis() - started) + " мс)";
        }
    }

    private static URL extractHttpUrl(String response, String host) {
        if (response == null) return null;
        int start = response.indexOf("http://");
        if (start < 0) return null;
        int end = start;
        while (end < response.length()) {
            char c = response.charAt(end);
            if (c == '>' || c == '\\' || Character.isWhitespace(c)) break;
            end++;
        }
        try {
            URL url = new URL(response.substring(start, end));
            return host.equalsIgnoreCase(url.getHost()) ? url : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String readLine(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') break;
            if (value != '\r') line.write(value);
            if (line.size() > 8192) throw new IOException("HTTP status line too long");
        }
        if (value == -1 && line.size() == 0) return null;
        return new String(line.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static String shortPath(String path) {
        if (path == null) return "/";
        return path.length() > 54 ? path.substring(0, 54) + "…" : path;
    }

    private static String error(Exception e) {
        return e.getClass().getSimpleName() + ": "
                + (e.getMessage() == null ? "без описания" : e.getMessage());
    }

    private static String limit(String value, int max) {
        if (value == null) return "(нет ответа)";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static void writeFrame(DataOutputStream output, byte[] payload) throws IOException {
        if (payload == null || payload.length < 1 || payload.length > MAX_FRAME) {
            throw new IOException("Некорректный размер кадра");
        }
        output.writeInt(payload.length);
        output.write(payload);
        output.flush();
    }

    private static byte[] readFrame(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length < 1 || length > MAX_FRAME) throw new IOException("Некорректная длина кадра: " + length);
        byte[] frame = new byte[length];
        input.readFully(frame);
        return frame;
    }

    private static byte[] crypt(int mode, byte[] data) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(mode, new SecretKeySpec(AES_KEY, "AES"), new IvParameterSpec(AES_IV));
        return cipher.doFinal(data);
    }

    private static byte[] hex(String value) {
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }
}
