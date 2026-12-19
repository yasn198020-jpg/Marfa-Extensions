package ru.yasn198020.marfatv.remote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import android.graphics.BitmapFactory;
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
        out.append("TCL MagiConnect — проверка загрузки значка и снимка ТВ\n");
        out.append("Телевизор: ").append(host).append("\n");
        out.append("Все HTTP-запросы выполняются последовательно; проверяются только URL, выданные ТВ.\n\n");

        MagiConnectAppsClient.App sample = null;
        Set<Integer> ports = new LinkedHashSet<>();
        if (apps != null) {
            for (MagiConnectAppsClient.App app : apps) {
                if (app == null || app.iconUrl == null || app.iconUrl.trim().isEmpty()) continue;
                try {
                    URL u = new URL(app.iconUrl.trim());
                    if ("http".equalsIgnoreCase(u.getProtocol())
                            && host.equalsIgnoreCase(u.getHost())) {
                        ports.add(u.getPort() >= 0 ? u.getPort() : u.getDefaultPort());
                        if (sample == null) sample = app;
                    }
                } catch (Exception ignored) { }
            }
        }
        out.append("1. Каталог приложений: ").append(apps == null ? 0 : apps.size()).append("\n");
        out.append("HTTP-порты из 223>>GET: ").append(ports).append("\n");

        if (sample == null) {
            out.append("Нет подходящего URL значка для проверки.\n");
        } else {
            out.append("\n2. Загрузка одного значка: ").append(sample.displayName)
                    .append(" (").append(sample.packageName).append(")\n");
            out.append("Исходный URL: ").append(sample.iconUrl).append("\n");
            URL iconUrl = parseTvUrl(sample.iconUrl, host);
            String iconResult = iconUrl == null ? "URL отклонён: другой host или протокол"
                    : downloadWithRetry(iconUrl, host);
            out.append("Результат: ").append(iconResult).append("\n");

            if (!iconResult.startsWith("OK ")) {
                out.append("Повторно запрашиваю 223>>GET для получения свежего URL…\n");
                MagiConnectAppsClient.Result fresh = MagiConnectAppsClient.fetch(host);
                if (fresh.success) {
                    String freshUrl = null;
                    for (MagiConnectAppsClient.App app : fresh.apps) {
                        if (sample.packageName.equals(app.packageName)) {
                            freshUrl = app.iconUrl;
                            break;
                        }
                    }
                    if (freshUrl != null) {
                        out.append("Новый URL: ").append(freshUrl).append("\n");
                        URL retryUrl = parseTvUrl(freshUrl, host);
                        out.append("Повторная загрузка: ").append(retryUrl == null
                                ? "URL отклонён" : downloadWithRetry(retryUrl, host)).append("\n");
                    } else {
                        out.append("Пакет не найден в обновлённом каталоге.\n");
                    }
                } else {
                    out.append("Обновлённый 223>>GET не удался: ")
                            .append(limit(fresh.report, 500)).append("\n");
                }
            }
        }

        out.append("\n3. Получение снимка экрана через 225>>\n");
        String screenshotResponse = null;
        try {
            screenshotResponse = sendCommand(host, "225>>");
            out.append("Ответ ТВ: ").append(limit(screenshotResponse, 1000)).append("\n");
        } catch (Exception e) {
            out.append("Ошибка 225>>: ").append(error(e)).append("\n");
        }
        URL screenshotUrl = extractHttpUrl(screenshotResponse, host);
        boolean screenshotDownloaded = false;
        if (screenshotUrl != null) {
            out.append("URL снимка: ").append(screenshotUrl).append("\n");
            String screenshotResult = downloadWithRetry(screenshotUrl, host);
            screenshotDownloaded = screenshotResult.startsWith("OK ");
            out.append("Фактическая загрузка снимка: ").append(screenshotResult).append("\n");
            if (!screenshotResult.startsWith("OK ")) {
                out.append("Повторно запрашиваю 225>> для свежего URL…\n");
                try {
                    String secondResponse = sendCommand(host, "225>>");
                    URL secondUrl = extractHttpUrl(secondResponse, host);
                    if (secondUrl != null) {
                        out.append("Новый URL снимка: ").append(secondUrl).append("\n");
                        String secondResult = downloadWithRetry(secondUrl, host);
                        screenshotDownloaded = secondResult.startsWith("OK ");
                        out.append("Повторная загрузка снимка: ")
                                .append(secondResult).append("\n");
                    } else {
                        out.append("В повторном ответе URL снимка не найден.\n");
                    }
                } catch (Exception e) {
                    out.append("Повторный запрос 225>>: ").append(error(e)).append("\n");
                }
            }
        } else {
            out.append("URL снимка в ответе 225>> не найден.\n");
        }

        out.append("\n4. Итог диагностики\n");
        out.append("Проверка значка: ").append(sample == null ? "не выполнена" : "выполнена").append("\n");
        out.append("Проверка снимка: ").append(screenshotDownloaded ? "изображение успешно скачано" : "не удалось скачать изображение").append("\n");
        out.append("Время диагностики: ").append(System.currentTimeMillis() - started).append(" мс\n");
        out.append("Важно: HTTP-сервер ТВ может отключаться или менять порт; приложение не сканирует другие порты.\n");
        return out.toString();
    }

    private static URL parseTvUrl(String value, String host) {
        try {
            URL url = new URL(value);
            return "http".equalsIgnoreCase(url.getProtocol())
                    && host.equalsIgnoreCase(url.getHost()) ? url : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String downloadWithRetry(URL url, String host) {
        String last = "загрузка не выполнена";
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (attempt > 1) {
                try { Thread.sleep(400); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return "ожидание прервано";
                }
            }
            last = downloadResource(url, host);
            if (last.startsWith("OK ")) return last + " (попытка " + attempt + ")";
        }
        return last + " (2 попытки)";
    }

    private static String downloadResource(URL url, String expectedHost) {
        int port = url.getPort() >= 0 ? url.getPort() : url.getDefaultPort();
        long started = System.currentTimeMillis();
        try {
            if (!"http".equalsIgnoreCase(url.getProtocol())
                    || !expectedHost.equalsIgnoreCase(url.getHost())) {
                return "URL не принадлежит выбранному телевизору";
            }
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(url.getHost(), port), 2500);
                socket.setSoTimeout(5000);
                String path = url.getFile();
                if (path == null || path.isEmpty()) path = "/";
                String request = "GET " + path + " HTTP/1.1\r\n"
                        + "Host: " + url.getHost() + ":" + port + "\r\n"
                        + "Accept: image/png,image/*,*/*\r\n"
                        + "Connection: close\r\n"
                        + "User-Agent: Marfa-TV-Control-Diagnostic/1.0\r\n\r\n";
                socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                socket.getOutputStream().flush();
                BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
                String status = readLine(input);
                if (status == null || !status.startsWith("HTTP/")) {
                    return "HTTP-ответ отсутствует или некорректен";
                }
                String[] parts = status.split(" ", 3);
                int code = parts.length > 1 ? Integer.parseInt(parts[1]) : -1;
                String contentType = null;
                int contentLength = -1;
                boolean chunked = false;
                String line;
                while ((line = readLine(input)) != null && !line.isEmpty()) {
                    int colon = line.indexOf(':');
                    if (colon <= 0) continue;
                    String name = line.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
                    String value = line.substring(colon + 1).trim();
                    if ("content-type".equals(name)) contentType = value;
                    if ("content-length".equals(name)) {
                        try { contentLength = Integer.parseInt(value); } catch (Exception ignored) { }
                    }
                    if ("transfer-encoding".equals(name)
                            && value.toLowerCase(java.util.Locale.ROOT).contains("chunked")) chunked = true;
                }
                if (code != 200) return "HTTP " + code + (contentType == null ? "" : ", " + contentType);
                if (contentLength > 8 * 1024 * 1024) return "ресурс больше 8 МБ";
                byte[] body = chunked ? readChunkedBody(input) : readResourceBody(input, contentLength);
                if (body.length == 0) return "HTTP 200, пустое тело";
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(body, 0, body.length, options);
                if (options.outWidth <= 0 || options.outHeight <= 0) {
                    return "HTTP 200, " + body.length + " байт, не распознано как изображение";
                }
                return "OK HTTP 200, " + options.outWidth + "x" + options.outHeight
                        + ", " + body.length + " байт"
                        + (contentType == null ? "" : ", " + contentType)
                        + ", " + (System.currentTimeMillis() - started) + " мс";
            }
        } catch (Exception e) {
            return error(e) + " (" + (System.currentTimeMillis() - started) + " мс)";
        }
    }

    private static byte[] readResourceBody(BufferedInputStream input, int contentLength)
            throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        while (contentLength < 0 || total < contentLength) {
            int wanted = contentLength < 0 ? buffer.length
                    : Math.min(buffer.length, contentLength - total);
            int read = input.read(buffer, 0, wanted);
            if (read < 0) break;
            body.write(buffer, 0, read);
            total += read;
            if (total > 8 * 1024 * 1024) throw new IOException("Ресурс больше 8 МБ");
        }
        if (contentLength >= 0 && total != contentLength) {
            throw new IOException("Ожидалось " + contentLength + " байт, получено " + total);
        }
        return body.toByteArray();
    }

    private static byte[] readChunkedBody(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = readLine(input);
            if (sizeLine == null) throw new IOException("Оборван chunked-ответ");
            int semicolon = sizeLine.indexOf(';');
            String sizeText = (semicolon >= 0 ? sizeLine.substring(0, semicolon) : sizeLine).trim();
            int size;
            try { size = Integer.parseInt(sizeText, 16); }
            catch (Exception e) { throw new IOException("Некорректный размер HTTP chunk"); }
            if (size == 0) {
                while ((sizeLine = readLine(input)) != null && !sizeLine.isEmpty()) { }
                break;
            }
            if (body.size() + size > 8 * 1024 * 1024) throw new IOException("Ресурс больше 8 МБ");
            byte[] chunk = new byte[size];
            int offset = 0;
            while (offset < size) {
                int read = input.read(chunk, offset, size - offset);
                if (read < 0) throw new IOException("Оборван HTTP chunk");
                offset += read;
            }
            body.write(chunk);
            readLine(input);
        }
        return body.toByteArray();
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
