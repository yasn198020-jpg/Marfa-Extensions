package ru.yasn198020.marfatv.remote;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Read-only TCL MagiConnect app catalogue request.
 * It performs the 159 identification exchange and then sends only 223>>GET.
 * It never sends app-launch, install, remote-key or media commands.
 */
public final class MagiConnectAppsClient {
    private static final int PORT = 6553;
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 7000;
    private static final int MAX_FRAME = 1024 * 1024;
    // Keep diagnostic output copyable and bounded even if the TV returns an unexpectedly large frame.
    private static final int MAX_RAW_REPORT_CHARS = 32 * 1024;
    private static final byte[] AES_KEY =
            "tnscreentnscreen".getBytes(StandardCharsets.UTF_8);
    // The protocol documentation gives this IV as a 16-byte hexadecimal value.
    private static final byte[] AES_IV = hex("1234567890abcdef1234567890abcdef");

    private MagiConnectAppsClient() { }

    public static final class App {
        public final String packageName;
        public final String displayName;
        public final String iconUrl;

        App(String packageName, String displayName, String iconUrl) {
            this.packageName = packageName;
            this.displayName = displayName;
            this.iconUrl = iconUrl;
        }
    }

    public static final class Result {
        public final boolean success;
        public final List<App> apps;
        public final String report;

        Result(boolean success, List<App> apps, String report) {
            this.success = success;
            this.apps = apps;
            this.report = report;
        }
    }

    public static Result fetch(String host) {
        StringBuilder report = new StringBuilder();
        List<App> apps = new ArrayList<>();
        report.append("TCL MagiConnect — список приложений\n");
        report.append("Телевизор: ").append(host == null ? "не указан" : host).append("\n");
        report.append("Протокол: TCP 6553; запрос только на чтение 223>>GET\n\n");
        if (host == null || host.trim().isEmpty()) {
            report.append("Ошибка: не указан IP-адрес телевизора.\n");
            return new Result(false, apps, report.toString());
        }

        long started = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            report.append("1. TCP-подключение: успешно\n");

            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());

            String clientId = UUID.randomUUID().toString().replace("-", "");
            String identify = "159>>Marfa TV Control>>1>>" + clientId + ">>1";
            writeFrame(output, identify.getBytes(StandardCharsets.UTF_8));
            report.append("2. Запрос идентификации 159: отправлен\n");

            String identity = new String(readFrame(input), StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            String[] identityFields = identity.split(">>", -1);
            if (identityFields.length < 1 || !"159".equals(identityFields[0])) {
                throw new IOException("Неожиданный ответ идентификации: " + limit(identity, 300));
            }

            int algorithm = -1;
            if (identityFields.length > 6 && !identityFields[6].trim().isEmpty()) {
                try {
                    algorithm = Integer.parseInt(identityFields[6].trim());
                } catch (NumberFormatException e) {
                    throw new IOException("Неизвестный алгоритм шифрования: "
                            + identityFields[6], e);
                }
            }
            report.append("3. Ответ идентификации: подтверждён\n");
            appendIdentity(report, "Модель", identityFields, 4);
            appendIdentity(report, "Версия ПО", identityFields, 3);
            report.append("Алгоритм шифрования: ").append(algorithm).append("\n");
            if (algorithm != -1 && algorithm != 0 && algorithm != 1) {
                throw new IOException("Алгоритм " + algorithm + " не поддерживается; запрос списка не отправлен");
            }

            byte[] request = "223>>GET".getBytes(StandardCharsets.UTF_8);
            if (algorithm == 1) request = crypt(Cipher.ENCRYPT_MODE, request);
            writeFrame(output, request);
            report.append("4. Запрос 223>>GET: отправлен");
            report.append(algorithm == 1 ? " (AES-CBC)\n" : " (без шифрования)\n");

            byte[] responseBytes = readFrame(input);
            if (algorithm == 1) responseBytes = crypt(Cipher.DECRYPT_MODE, responseBytes);
            String response = new String(responseBytes, StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            if (!response.startsWith("223>>GET>>")) {
                throw new IOException("Ответ не похож на список приложений: " + limit(response, 500));
            }

            String body = response.substring("223>>GET>>".length());
            int rawLength = response.length();
            report.append("\n========== ПОЛНЫЙ ОТВЕТ ТЕЛЕВИЗОРА 223>>GET ==========\n");
            report.append("Размер после расшифровки: ").append(responseBytes.length)
                    .append(" байт; текст: ").append(rawLength).append(" символов\n");
            report.append("Формат: UTF-8; управляющие нулевые байты удалены, остальной текст сохранён.\n");
            if (rawLength <= MAX_RAW_REPORT_CHARS) {
                report.append(response).append("\n");
                report.append("========== КОНЕЦ ОТВЕТА ТЕЛЕВИЗОРА ==========\n");
            } else {
                report.append(response, 0, MAX_RAW_REPORT_CHARS).append("\n");
                report.append("[ОБРЕЗАНО: отчёт ограничен ").append(MAX_RAW_REPORT_CHARS)
                        .append(" символами из-за размера ответа]\n");
                report.append("========== КОНЕЦ ФРАГМЕНТА ОТВЕТА ==========\n");
            }
            String[] entries = body.split(">", -1);
            for (String entry : entries) {
                if (entry == null || entry.trim().isEmpty()) continue;
                String[] fields = entry.split("::", -1);
                String packageName = fields.length > 0 ? fields[0].trim() : "";
                String displayName = fields.length > 1 ? fields[1].trim() : "";
                String iconUrl = fields.length > 2 ? fields[2].trim() : "";
                if (packageName.isEmpty()) continue;
                if (displayName.isEmpty()) displayName = packageName;
                apps.add(new App(packageName, displayName, iconUrl));
            }

            report.append("5. Список приложений: получен\n");
            report.append("Количество записей: ").append(apps.size()).append("\n\n");
            if (apps.isEmpty()) {
                report.append("Телевизор ответил, но список пуст или формат ответа отличается.\n");
                report.append("Ответ (фрагмент): ").append(limit(response, 1200)).append("\n");
            } else {
                for (int i = 0; i < apps.size(); i++) {
                    App app = apps.get(i);
                    report.append(i + 1).append(". ").append(app.displayName)
                            .append("\n   Пакет: ").append(app.packageName).append("\n");
                }
            }
            report.append("\nВремя запроса: ").append(System.currentTimeMillis() - started).append(" мс\n");
            return new Result(!apps.isEmpty(), apps, report.toString());
        } catch (Exception e) {
            report.append("\nОшибка: ").append(e.getClass().getSimpleName()).append("\n");
            report.append("Подробности: ").append(e.getMessage() == null ? e.toString() : e.getMessage()).append("\n");
            report.append("Итог: получить список приложений не удалось.\n");
            report.append("Время запроса: ").append(System.currentTimeMillis() - started).append(" мс\n");
            return new Result(false, apps, report.toString());
        }
    }

    public static final class LaunchResult {
        public final boolean commandSent;
        public final String report;

        LaunchResult(boolean commandSent, String report) {
            this.commandSent = commandSent;
            this.report = report;
        }
    }

    /**
     * Sends a MagiConnect OPEN command for one package returned by the TV catalogue.
     * A successful socket write is not treated as proof that the app actually opened.
     */
    public static LaunchResult launch(String host, String packageName) {
        StringBuilder report = new StringBuilder();
        report.append("TCL MagiConnect — запуск приложения\n");
        report.append("Телевизор: ").append(host == null ? "не указан" : host).append("\n");
        report.append("Пакет: ").append(packageName == null ? "не указан" : packageName).append("\n");
        boolean commandSent = false;
        long started = System.currentTimeMillis();
        if (host == null || host.trim().isEmpty()
                || packageName == null
                || !packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) {
            report.append("Ошибка: некорректный адрес телевизора или package ID.\n");
            return new LaunchResult(false, report.toString());
        }

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());

            String clientId = UUID.randomUUID().toString().replace("-", "");
            String identify = "159>>Marfa TV Control>>1>>" + clientId + ">>1";
            writeFrame(output, identify.getBytes(StandardCharsets.UTF_8));
            String identity = new String(readFrame(input), StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            String[] identityFields = identity.split(">>", -1);
            if (identityFields.length < 1 || !"159".equals(identityFields[0])) {
                throw new IOException("Неожиданный ответ идентификации: " + limit(identity, 300));
            }

            int algorithm = -1;
            if (identityFields.length > 6 && !identityFields[6].trim().isEmpty()) {
                try {
                    algorithm = Integer.parseInt(identityFields[6].trim());
                } catch (NumberFormatException e) {
                    throw new IOException("Неизвестный алгоритм шифрования: "
                            + identityFields[6], e);
                }
            }
            if (algorithm != -1 && algorithm != 0 && algorithm != 1) {
                throw new IOException("Алгоритм шифрования не поддерживается: " + algorithm);
            }

            byte[] request = ("223>>OPEN>>" + packageName).getBytes(StandardCharsets.UTF_8);
            if (algorithm == 1) request = crypt(Cipher.ENCRYPT_MODE, request);
            writeFrame(output, request);
            commandSent = true;
            report.append("Команда 223>>OPEN отправлена");
            report.append(algorithm == 1 ? " (AES-CBC).\n" : ".\n");
            try {
                byte[] responseBytes = readFrame(input);
                if (algorithm == 1) responseBytes = crypt(Cipher.DECRYPT_MODE, responseBytes);
                String response = new String(responseBytes, StandardCharsets.UTF_8)
                        .replace("\u0000", "").trim();
                report.append("Ответ телевизора: ").append(limit(response, 700)).append("\n");
                report.append("Ответ получен; фактическое открытие приложения нужно проверить на экране ТВ.\n");
            } catch (java.net.SocketTimeoutException timeout) {
                report.append("Ответ телевизора не получен за ")
                        .append(READ_TIMEOUT_MS).append(" мс. Команда отправлена, запуск не подтверждён.\n");
            }
        } catch (Exception e) {
            report.append(commandSent
                    ? "Команда была отправлена, но получить подтверждение не удалось.\n"
                    : "Команда не отправлена.\n");
            report.append("Ошибка: ").append(e.getClass().getSimpleName()).append(": ")
                    .append(e.getMessage() == null ? "" : e.getMessage()).append("\n");
        }
        report.append("Время операции: ").append(System.currentTimeMillis() - started).append(" мс\n");
        return new LaunchResult(commandSent, report.toString());
    }

    /**
     * Sends one MagiConnect BACK key. This navigates back from the foreground app;
     * it is not a force-stop and the TV may require another press or confirmation.
     */
    public static LaunchResult sendBack(String host) {
        StringBuilder report = new StringBuilder();
        report.append("TCL MagiConnect — закрытие текущего приложения\n");
        report.append("Телевизор: ").append(host == null ? "не указан" : host).append("\n");
        boolean commandSent = false;
        long started = System.currentTimeMillis();
        if (host == null || host.trim().isEmpty()) {
            report.append("Ошибка: не указан IP-адрес телевизора.\n");
            return new LaunchResult(false, report.toString());
        }

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());

            String clientId = UUID.randomUUID().toString().replace("-", "");
            String identify = "159>>Marfa TV Control>>1>>" + clientId + ">>1";
            writeFrame(output, identify.getBytes(StandardCharsets.UTF_8));
            String identity = new String(readFrame(input), StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            String[] identityFields = identity.split(">>", -1);
            if (identityFields.length < 1 || !"159".equals(identityFields[0])) {
                throw new IOException("Неожиданный ответ идентификации: " + limit(identity, 300));
            }

            int algorithm = -1;
            if (identityFields.length > 6 && !identityFields[6].trim().isEmpty()) {
                try {
                    algorithm = Integer.parseInt(identityFields[6].trim());
                } catch (NumberFormatException e) {
                    throw new IOException("Неизвестный алгоритм шифрования: "
                            + identityFields[6], e);
                }
            }
            if (algorithm != -1 && algorithm != 0 && algorithm != 1) {
                throw new IOException("Алгоритм шифрования не поддерживается: " + algorithm);
            }

            // MagiConnect IpMessageConst: BACK = 16 (not Android KEYCODE_BACK = 4).
            byte[] request = "149>>16".getBytes(StandardCharsets.UTF_8);
            if (algorithm == 1) request = crypt(Cipher.ENCRYPT_MODE, request);
            writeFrame(output, request);
            commandSent = true;
            report.append("Команда BACK (149>>16) отправлена");
            report.append(algorithm == 1 ? " (AES-CBC).\n" : ".\n");
            report.append("Это одно нажатие «Назад» для приложения на переднем плане. ");
            report.append("Если телевизор покажет запрос подтверждения или приложение не выйдет, ");
            report.append("может потребоваться ещё одно нажатие. Принудительная остановка процесса не выполняется.\n");
        } catch (Exception e) {
            report.append(commandSent
                    ? "Команда отправлена, но завершить операцию подтверждением не удалось.\n"
                    : "Команда не отправлена.\n");
            report.append("Ошибка: ").append(e.getClass().getSimpleName()).append(": ")
                    .append(e.getMessage() == null ? "" : e.getMessage()).append("\n");
        }
        report.append("Время операции: ").append(System.currentTimeMillis() - started).append(" мс\n");
        return new LaunchResult(commandSent, report.toString());
    }

    private static void writeFrame(DataOutputStream output, byte[] payload) throws IOException {
        if (payload == null || payload.length < 1 || payload.length > MAX_FRAME) {
            throw new IOException("Некорректный размер исходящего кадра");
        }
        output.writeInt(payload.length);
        output.write(payload);
        output.flush();
    }

    private static byte[] readFrame(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length < 1 || length > MAX_FRAME) {
            throw new IOException("Некорректная длина кадра от ТВ: " + length);
        }
        byte[] frame = new byte[length];
        input.readFully(frame);
        return frame;
    }

    private static byte[] crypt(int mode, byte[] input) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(mode, new SecretKeySpec(AES_KEY, "AES"), new IvParameterSpec(AES_IV));
        return cipher.doFinal(input);
    }

    private static byte[] hex(String value) {
        if (value == null || (value.length() & 1) != 0) throw new IllegalArgumentException("Invalid hex");
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    private static void appendIdentity(StringBuilder out, String label, String[] fields, int index) {
        if (fields.length > index && !fields[index].trim().isEmpty()) {
            out.append(label).append(": ").append(limit(fields[index], 160)).append("\n");
        }
    }

    private static String limit(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
