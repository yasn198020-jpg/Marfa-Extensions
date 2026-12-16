package ru.yasn198020.marfatv.discovery;

import android.os.Handler;
import android.os.Looper;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.URL;
import java.net.HttpURLConnection;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SsdpDiscovery {
    public interface Listener {
        void onDevice(SsdpResponse response, DeviceDescription description);
        void onFinished();
        void onError(String message);
    }
    private static final String GROUP = "239.255.255.250";
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile DatagramSocket socket;
    private Thread worker;

    public synchronized void start(final Listener listener) {
        cancel(); cancelled.set(false);
        worker = new Thread(() -> run(listener), "Marfa-SSDP");
        worker.setDaemon(true); worker.start();
    }
    public void cancel() {
        cancelled.set(true);
        DatagramSocket current = socket;
        if (current != null) current.close();
        Thread t = worker; if (t != null) t.interrupt();
    }
    private void run(Listener listener) {
        Handler main = new Handler(Looper.getMainLooper());
        try (DatagramSocket s = new DatagramSocket()) {
            socket = s; s.setSoTimeout(350);
            InetAddress group = InetAddress.getByName(GROUP);
            String[] targets = {"ssdp:all","upnp:rootdevice","urn:schemas-upnp-org:device:MediaRenderer:1"};
            for (String target : targets) {
                if (cancelled.get()) break;
                String request = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: "
                        + target + "\r\n\r\n";
                byte[] bytes = request.getBytes("US-ASCII");
                s.send(new DatagramPacket(bytes,bytes.length,group,1900));
            }
            long deadline = System.currentTimeMillis() + 8500;
            int acceptedResponses = 0;
            byte[] buffer = new byte[16384];
            while (!cancelled.get() && System.currentTimeMillis() < deadline) {
                DatagramPacket packet = new DatagramPacket(buffer,buffer.length);
                try { s.receive(packet); } catch (java.net.SocketTimeoutException timeout) { continue; }
                String raw = new String(packet.getData(),packet.getOffset(),packet.getLength(),"US-ASCII");
                SsdpResponse parsed = SsdpResponseParser.parse(raw,packet.getAddress());
                if (parsed == null || acceptedResponses >= 48) continue;
                acceptedResponses++;
                DeviceDescription description = acceptedResponses <= 8 ? fetchDescription(parsed) : null;
                final SsdpResponse result = parsed; final DeviceDescription info = description;
                main.post(() -> { if (!cancelled.get()) listener.onDevice(result,info); });
            }
            if (!cancelled.get()) main.post(listener::onFinished);
        } catch (Exception e) {
            if (!cancelled.get()) main.post(() -> listener.onError("SSDP: " + e.getMessage()));
        } finally { socket = null; }
    }
    private DeviceDescription fetchDescription(SsdpResponse response) {
        String location = response.getLocation();
        if (location == null || location.length() > 2048) return null;
        HttpURLConnection connection = null;
        try {
            URL url = new URL(location);
            if (!"http".equalsIgnoreCase(url.getProtocol())) return null;
            String host = url.getHost();
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1,host.length() - 1);
            if (!(host.matches("[0-9.]+") || host.indexOf(":") >= 0)) return null;
            InetAddress target = InetAddress.getByName(host);
            if (!target.equals(response.getSourceAddress())) return null;
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(600); connection.setReadTimeout(600);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Connection","close");
            try (InputStream in = connection.getInputStream()) {
                return UpnpDeviceDescriptionParser.parse(in);
            }
        } catch (Exception ignored) { return null; }
        finally { if (connection != null) connection.disconnect(); }
    }
}