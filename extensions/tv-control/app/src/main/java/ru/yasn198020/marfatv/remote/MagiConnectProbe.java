package ru.yasn198020.marfatv.remote;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Read-only MagiConnect/T-Cast identification probe.
 *
 * It opens TCP 6553, sends only the protocol identification request (159),
 * reads the TV identification response and closes the socket. It never sends
 * remote keys, app launch requests, media commands or pairing credentials.
 */
public final class MagiConnectProbe {
    private static final int PORT = 6553;
    private static final int CONNECT_TIMEOUT_MS = 3500;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_FRAME = 1024 * 1024;

    private MagiConnectProbe() { }

    public static final class Result {
        public final boolean supported;
        public final String report;

        Result(boolean supported, String report) {
            this.supported = supported;
            this.report = report;
        }
    }

    public static Result check(String host) {
        StringBuilder report = new StringBuilder();
        report.append("TCL MagiConnect / T-Cast — диагностический отчёт\n");
        report.append("Телевизор: ").append(host == null ? "не указан" : host).append("\n");
        report.append("Протокол: TCP ").append(PORT).append("\n");
        report.append("Режим: только идентификация; команды пульта и запуска приложений не отправляются.\n\n");

        if (host == null || host.trim().isEmpty()) {
            report.append("Результат: не указан IP-адрес телевизора.\n");
            return new Result(false, report.toString());
        }

        long started = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            report.append("1. TCP-подключение: ");
            socket.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            report.append("успешно\n");

            String clientId = UUID.randomUUID().toString().replace("-", "");
            String request = "159>>Marfa TV Control>>1>>" + clientId + ">>1";
            byte[] requestBytes = request.getBytes(StandardCharsets.UTF_8);

            DataOutputStream output = new DataOutputStream(socket.getOutputStream());
            output.writeInt(requestBytes.length);
            output.write(requestBytes);
            output.flush();
            report.append("2. Запрос идентификации 159: отправлен\n");

            DataInputStream input = new DataInputStream(socket.getInputStream());
            int length;
            try {
                length = input.readInt();
            } catch (EOFException e) {
                throw new IOException("Телевизор закрыл TCP-соединение до ответа на запрос 159", e);
            }
            if (length < 1 || length > MAX_FRAME) {
                throw new IOException("Некорректная длина ответа: " + length);
            }
            byte[] responseBytes = new byte[length];
            input.readFully(responseBytes);
            String response = new String(responseBytes, StandardCharsets.UTF_8)
                    .replace("\u0000", "").trim();
            String[] fields = response.split(">>", -1);
            if (fields.length < 6 || !"159".equals(fields[0])) {
                report.append("3. Ответ телевизора: получен, но это не распознано как MagiConnect 159.\n");
                report.append("Ответ (текст): ").append(limit(response, 700)).append("\n");
                report.append("Итог: TCP-служба доступна, совместимость с MagiConnect не подтверждена.\n");
                return new Result(false, report.toString());
            }

            report.append("3. Ответ MagiConnect 159: подтверждён\n");
            appendField(report, "Тип клиента ТВ", fields, 1);
            appendField(report, "Версия приложения/службы", fields, 2);
            appendField(report, "Версия ПО", fields, 3);
            appendField(report, "Модель", fields, 4);
            appendField(report, "MAC", fields, 5);
            appendField(report, "Алгоритм шифрования", fields, 6);
            appendField(report, "Дополнительные функции", fields, 10);
            appendField(report, "Серийный номер", fields, 12);
            report.append("\nИтог: телевизор ответил на протокольный запрос MagiConnect.\n");
            report.append("Это подтверждает наличие протокола идентификации, но ещё не проверяет список приложений или их запуск.\n");
            report.append("Время проверки: ").append(System.currentTimeMillis() - started).append(" мс\n");
            return new Result(true, report.toString());
        } catch (java.net.SocketTimeoutException e) {
            report.append("\nОшибка: истекло время ожидания ответа MagiConnect.\n");
            report.append("TCP-порт мог принять соединение, но ответ протокола не получен.\n");
            report.append("Подробности: ").append(message(e)).append("\n");
        } catch (Exception e) {
            report.append("\nОшибка проверки: ").append(e.getClass().getSimpleName()).append("\n");
            report.append("Подробности: ").append(message(e)).append("\n");
        }
        report.append("Итог: совместимость с MagiConnect пока не подтверждена.\n");
        report.append("Время проверки: ").append(System.currentTimeMillis() - started).append(" мс\n");
        return new Result(false, report.toString());
    }

    private static void appendField(StringBuilder report, String label, String[] fields, int index) {
        if (fields.length > index && !fields[index].isEmpty()) {
            report.append(label).append(": ").append(limit(fields[index], 256)).append("\n");
        }
    }

    private static String message(Exception error) {
        return error.getMessage() == null ? error.toString() : error.getMessage();
    }

    private static String limit(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
