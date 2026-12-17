package ru.yasn198020.marfatv.remote;

import java.net.InetSocketAddress;
import java.net.Socket;

/** Network reachability check for Android TV Remote v2 endpoints. */
public final class AndroidTvRemoteProbe {
    private static final int TIMEOUT_MS = 2500;

    private AndroidTvRemoteProbe() { }

    public static Result check(String host, int discoveredPort) {
        if (host == null || host.trim().isEmpty()) {
            return new Result(false, false, "IP-адрес телевизора не определён");
        }
        int remotePort = discoveredPort > 0 ? discoveredPort : 6466;
        boolean remote = canConnect(host, remotePort);
        boolean pairing = canConnect(host, 6467);
        StringBuilder report = new StringBuilder();
        report.append("Android TV Remote v2 — проверка TCP");
        report.append("\\nКанал управления (").append(remotePort).append("): ")
                .append(remote ? "доступен" : "не отвечает");
        report.append("\\nКанал сопряжения (6467): ")
                .append(pairing ? "доступен" : "не отвечает");
        if (remote && pairing) {
            report.append("\\nОба порта доступны. Следующий шаг — TLS-сопряжение с кодом на экране ТВ.");
        } else {
            report.append("\\nПроверка TCP не выполняет сопряжение. Убедитесь, что телефон и ТВ в одной сети Wi-Fi.");
        }
        return new Result(remote, pairing, report.toString());
    }

    private static boolean canConnect(String host, int port) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
            return true;
        } catch (Exception ignored) {
            return false;
        } finally {
            try { socket.close(); } catch (Exception ignored) { }
        }
    }

    public static final class Result {
        public final boolean remoteAvailable;
        public final boolean pairingAvailable;
        public final String report;

        Result(boolean remoteAvailable, boolean pairingAvailable, String report) {
            this.remoteAvailable = remoteAvailable;
            this.pairingAvailable = pairingAvailable;
            this.report = report;
        }
    }
}
