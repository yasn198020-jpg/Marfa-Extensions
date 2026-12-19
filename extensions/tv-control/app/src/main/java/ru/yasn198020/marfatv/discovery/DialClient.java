package ru.yasn198020.marfatv.discovery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** DIAL discovery and read-only application availability probe. */
public final class DialClient {
    private static final String[] KNOWN_APPS = {
            "YouTube", "Netflix", "AmazonInstantVideo", "YouTubeKids",
            "Spotify", "DisneyPlus", "Hulu", "PrimeVideo"
    };

    public static final class AppResult {
        public final String name;
        public final int httpStatus;
        public final String state;
        AppResult(String name, int status, String state) {
            this.name = name;
            this.httpStatus = status;
            this.state = state;
        }
    }

    public static final class Report {
        public final String applicationUrl;
        public final List<AppResult> applications;
        public final String error;
        Report(String url, List<AppResult> apps, String error) {
            applicationUrl = url;
            applications = Collections.unmodifiableList(new ArrayList<>(apps));
            this.error = error;
        }
        public String format() {
            StringBuilder out = new StringBuilder("DIAL: ");
            if (applicationUrl == null) {
                out.append("не обнаружен");
                if (error != null) out.append("\nПричина: ").append(error);
                return out.toString();
            }
            out.append("Application-URL: ").append(applicationUrl);
            out.append("\nПроверка известных приложений (GET, без запуска):");
            for (AppResult app : applications) {
                out.append("\n• ").append(app.name).append(": ");
                if (app.httpStatus == 200) out.append(app.state == null ? "доступно" : app.state);
                else if (app.httpStatus == 404) out.append("не найдено на телевизоре (HTTP 404)");
                else out.append("HTTP ").append(app.httpStatus)
                        .append(app.state == null ? "" : " — " + app.state);
            }
            out.append("\nЭто проверка только известных имён DIAL, не полный список установленных приложений.");
            if (error != null) out.append("\nДополнительно: ").append(error);
            return out.toString();
        }
    }

    public Report inspect(String location, String expectedIp) {
        if (location == null || location.trim().isEmpty())
            return new Report(null, Collections.<AppResult>emptyList(), "SSDP LOCATION отсутствует");
        HttpURLConnection root = null;
        try {
            URL rootUrl = new URL(location);
            UpnpInspector.validate(rootUrl, expectedIp);
            root = open(rootUrl, "GET");
            int status = root.getResponseCode();
            if (status < 200 || status >= 300)
                throw new IOException("описание устройства вернуло HTTP " + status);
            String applicationUrl = root.getHeaderField("Application-URL");
            if (applicationUrl == null || applicationUrl.trim().isEmpty())
                return new Report(null, Collections.<AppResult>emptyList(),
                        "в HTTP-ответе описания устройства нет заголовка Application-URL");
            URL appsBase = new URL(rootUrl, applicationUrl.trim());
            UpnpInspector.validate(appsBase, expectedIp);
            String base = appsBase.toExternalForm();
            if (!base.endsWith("/")) base += "/";
            List<AppResult> results = new ArrayList<>();
            for (String app : KNOWN_APPS) results.add(checkApp(new URL(base + app), expectedIp, app));
            return new Report(base, results, null);
        } catch (Exception e) {
            return new Report(null, Collections.<AppResult>emptyList(),
                    e.getClass().getSimpleName() + ": " + safeMessage(e));
        } finally {
            if (root != null) root.disconnect();
        }
    }

    private AppResult checkApp(URL url, String expectedIp, String app) {
        HttpURLConnection connection = null;
        try {
            UpnpInspector.validate(url, expectedIp);
            connection = open(url, "GET");
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String body = stream == null ? "" : readLimited(stream, 4096);
            String state = extractState(body);
            return new AppResult(app, status, state);
        } catch (Exception e) {
            return new AppResult(app, -1, safeMessage(e));
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static HttpURLConnection open(URL url, String method) throws Exception {
        if (!"http".equalsIgnoreCase(url.getProtocol()))
            throw new SecurityException("DIAL разрешён только по HTTP");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(2500);
        connection.setReadTimeout(2500);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Connection", "close");
        connection.setRequestProperty("Accept", "application/xml, text/xml, */*");
        connection.setRequestProperty("User-Agent", "Marfa-TV-Control/1.0 DIAL");
        return connection;
    }

    private static String readLimited(InputStream input, int limit) throws IOException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > limit) {
                    out.write(buffer, 0, limit - out.size());
                    break;
                }
                out.write(buffer, 0, count);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8)
                    .replaceAll("\\s+", " ").trim();
        }
    }

    private static String extractState(String body) {
        if (body == null || body.isEmpty()) return null;
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("<\\s*state\\s*>(.*?)<\\s*/\\s*state\\s*>",
                        java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        return matcher.find() ? matcher.group(1).trim() : body.substring(0, Math.min(180, body.length()));
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }
}
