package ru.yasn198020.marfatv.discovery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class UpnpInspector {
    public static final class ServiceResult {
        public final UpnpService service;
        public final UpnpServiceDescription description;
        public final String error;

        ServiceResult(UpnpService service, UpnpServiceDescription description, String error) {
            this.service = service;
            this.description = description;
            this.error = error;
        }
    }

    public static final class Report {
        public final DeviceDescription device;
        public final List<ServiceResult> services;

        Report(DeviceDescription device, List<ServiceResult> services) {
            this.device = device;
            this.services = Collections.unmodifiableList(services);
        }

        public ServiceResult volumeService() {
            for (ServiceResult result : services) {
                if (result.description != null
                        && result.description.supportsVolumeReadWrite()
                        && result.service.controlUrl != null
                        && result.service.serviceType != null
                        && result.service.serviceType.toLowerCase(Locale.US).contains("renderingcontrol")) {
                    return result;
                }
            }
            return null;
        }
    }

    public Report inspect(String location, String ip) throws Exception {
        if (location == null || location.trim().isEmpty()) {
            throw new IOException("Этап 1/3 — SSDP не передал LOCATION: адрес UPnP-описания отсутствует.");
        }

        final URL root;
        try {
            root = new URL(location);
        } catch (Exception e) {
            throw diagnostic("Этап 1/3 — некорректный адрес UPnP-описания", location, e);
        }

        try {
            validate(root, ip);
        } catch (Exception e) {
            throw diagnostic("Этап 1/3 — проверка адреса телевизора не пройдена", location, e);
        }

        DeviceDescription device;
        try {
            HttpURLConnection connection = open(root, "загрузка основного описания телевизора");
            try (InputStream input = connection.getInputStream()) {
                device = UpnpDeviceDescriptionParser.parse(input);
            } finally {
                connection.disconnect();
            }
        } catch (Exception e) {
            throw diagnostic("Этап 1/3 — не удалось загрузить UPnP XML телевизора", location, e);
        }

        List<ServiceResult> results = new ArrayList<>();
        for (UpnpService service : device.services) {
            if (service.scpdUrl == null || service.scpdUrl.trim().isEmpty()) {
                results.add(new ServiceResult(service, null, "SCPDURL отсутствует в XML"));
                continue;
            }

            URL serviceUrl;
            try {
                serviceUrl = new URL(root, service.scpdUrl);
                validate(serviceUrl, ip);
            } catch (Exception e) {
                results.add(new ServiceResult(service, null,
                        "Адрес описания службы отклонён: " + usefulMessage(e)));
                continue;
            }

            try {
                HttpURLConnection connection = open(serviceUrl, "загрузка описания службы");
                try (InputStream input = connection.getInputStream()) {
                    results.add(new ServiceResult(service,
                            UpnpServiceDescriptionParser.parse(input), null));
                } finally {
                    connection.disconnect();
                }
            } catch (Exception e) {
                results.add(new ServiceResult(service, null,
                        usefulMessage(e) + " [URL: " + serviceUrl + "]"));
            }
        }

        return new Report(device, results);
    }

    static void validate(URL url, String expectedIp) throws Exception {
        if (!"http".equalsIgnoreCase(url.getProtocol())) {
            throw new SecurityException("разрешён только HTTP, получено: " + url.getProtocol());
        }
        if (expectedIp == null || expectedIp.trim().isEmpty()) {
            throw new SecurityException("IP выбранного телевизора не определён");
        }

        byte[] expected = InetAddress.getByName(expectedIp).getAddress();
        boolean matches = false;
        for (InetAddress resolved : InetAddress.getAllByName(url.getHost())) {
            if (java.util.Arrays.equals(expected, resolved.getAddress())) {
                matches = true;
                break;
            }
        }
        if (!matches) {
            throw new SecurityException("адрес в SSDP LOCATION (" + url.getHost()
                    + ") не совпадает с IP найденного устройства (" + expectedIp + ")");
        }
    }

    private static HttpURLConnection open(URL url, String stage) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Connection", "close");
        connection.setRequestProperty("Accept", "text/xml, application/xml, */*");
        connection.setRequestProperty("User-Agent", "Marfa-TV-Control/1.0 UPnP-inspector");

        final int status;
        try {
            status = connection.getResponseCode();
        } catch (Exception e) {
            connection.disconnect();
            throw diagnostic("не удалось подключиться (" + stage + ")", url.toString(), e);
        }

        if (status < 200 || status >= 300) {
            String detail = readError(connection.getErrorStream());
            String message = "HTTP " + status + " (" + connection.getResponseMessage() + ")";
            if (!detail.isEmpty()) message += "; ответ телевизора: " + detail;
            connection.disconnect();
            throw new IOException(message + "; этап: " + stage + "; URL: " + url);
        }
        return connection;
    }

    private static String readError(InputStream input) {
        if (input == null) return "";
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[512];
            int count;
            while ((count = in.read(buffer)) != -1 && out.size() < 512) {
                out.write(buffer, 0, Math.min(count, 512 - out.size()));
            }
            String value = new String(out.toByteArray(), "UTF-8")
                    .replaceAll("\\s+", " ").trim();
            return value.length() > 240 ? value.substring(0, 240) : value;
        } catch (Exception ignored) {
            return "";
        }
    }

    private static IOException diagnostic(String stage, String url, Exception cause) {
        return new IOException(stage + ". " + usefulMessage(cause)
                + (url == null ? "" : "; URL: " + url), cause);
    }

    private static String usefulMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) message = error.getClass().getSimpleName();
        return error.getClass().getSimpleName() + ": " + message;
    }
}
