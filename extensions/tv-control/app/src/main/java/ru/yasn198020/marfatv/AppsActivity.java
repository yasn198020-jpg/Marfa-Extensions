package ru.yasn198020.marfatv;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import ru.yasn198020.marfatv.remote.MagiConnectAppsClient;
import ru.yasn198020.marfatv.storage.SelectedTvStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;

/** Separate searchable catalogue of applications reported by the selected TV. */
public final class AppsActivity extends Activity {
    private static final int BG = 0xff101923;
    private static final int PANEL = 0xff1a2734;
    private static final int TEXT = 0xfff1f5f9;
    private static final int MUTED = 0xff91a1b2;
    private static final int ACCENT = 0xff75e0d0;

    private final List<MagiConnectAppsClient.App> allApps = new ArrayList<>();
    private LinearLayout list;
    private EditText search;
    private TextView status;
    private TextView count;
    private ProgressBar progress;
    private Button refresh;
    private String host;
    private String lastReport = "Отчёт ещё не получен. Нажмите «Обновить».";
    private int iconsLoaded;
    private int iconsFailed;
    private final Map<String, String> iconPortProbeResults = new HashMap<>();
    // TCL exposes one short-lived HTTP endpoint for all resources; never fetch icons concurrently.
    private final ExecutorService iconExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, Bitmap> iconBitmapCache = new ConcurrentHashMap<>();
    private final Map<String, String> iconUrlsByPackage = new HashMap<>();
    private final java.util.Set<String> attemptedIconPackages = new java.util.HashSet<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SelectedTvStore.SavedTv tv = new SelectedTvStore(this).load();
        if (tv == null || tv.ip == null || tv.ip.trim().isEmpty()) {
            Toast.makeText(this, "Сначала выберите телевизор", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        host = tv.ip;
        buildScreen(tv);
        loadApps();
    }

    private void buildScreen(SelectedTvStore.SavedTv tv) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(12));
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(34);
        back.setTextColor(ACCENT);
        back.setGravity(Gravity.CENTER);
        header.addView(back, new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> finish());

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow = text("MARFA  /  TV CONTROL", 10, MUTED, true);
        titles.addView(eyebrow);
        titles.addView(text("Приложения", 25, TEXT, true));
        header.addView(titles, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        TextView tvName = text((tv.name == null || tv.name.trim().isEmpty()
                ? "Телевизор" : tv.name) + "  ·  " + host, 13, MUTED, false);
        tvName.setPadding(dp(44), 0, 0, dp(16));
        root.addView(tvName);

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(14), 0, dp(8), 0);
        searchBox.setBackground(round(PANEL, 15, 0xff2b3b4b));
        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        search.setHint("Поиск приложения или package ID");
        search.setTextSize(14);
        search.setBackgroundColor(0x00000000);
        searchBox.addView(search, new LinearLayout.LayoutParams(0, dp(50), 1f));
        TextView clear = text("×", 25, MUTED, false);
        clear.setGravity(Gravity.CENTER);
        searchBox.addView(clear, new LinearLayout.LayoutParams(dp(38), dp(48)));
        clear.setOnClickListener(v -> search.setText(""));
        root.addView(searchBox);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(0, dp(14), 0, dp(10));
        count = text("Ожидание списка…", 13, MUTED, true);
        toolbar.addView(count, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button copyReport = actionButton("Копировать отчёт", false);
        copyReport.setOnClickListener(v -> copyReportToClipboard());
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44));
        copyLp.rightMargin = dp(7);
        toolbar.addView(copyReport, copyLp);
        refresh = actionButton("Обновить", true);
        refresh.setOnClickListener(v -> loadApps());
        toolbar.addView(refresh);
        root.addView(toolbar);

        progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(3)));

        status = text("Список будет загружен с телевизора.", 12, MUTED, false);
        status.setPadding(0, dp(8), 0, dp(8));
        root.addView(status);

        Button diagnose = actionButton("Диагностика значков и портов", false);
        diagnose.setOnClickListener(v -> {
            if (allApps.isEmpty()) {
                Toast.makeText(this, "Сначала загрузите список приложений", Toast.LENGTH_SHORT).show();
                return;
            }
            diagnose.setEnabled(false);
            progress.setVisibility(View.VISIBLE);
            status.setText("Проверяю динамические адреса телевизора…");
            iconExecutor.execute(() -> {
                String diagnostic = ru.yasn198020.marfatv.remote.MagiConnectIconDiagnostics
                        .run(host, new ArrayList<>(allApps));
                runOnUiThread(() -> {
                    lastReport += "\n\n========== ДИАГНОСТИКА ДИНАМИЧЕСКИХ РЕСУРСОВ ==========\n";
                    lastReport += diagnostic;
                    progress.setVisibility(View.GONE);
                    diagnose.setEnabled(true);
                    status.setText("Диагностика завершена. Отчёт можно скопировать.");
                    new AlertDialog.Builder(this)
                            .setTitle("Диагностика MagiConnect")
                            .setMessage(diagnostic)
                            .setPositiveButton("Закрыть", null)
                            .show();
                });
            });
        });
        root.addView(diagnose, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int c) {
                renderApps();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        setContentView(root);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
    }

    private void loadApps() {
        if (host == null || host.trim().isEmpty()) return;
        synchronized (iconPortProbeResults) { iconPortProbeResults.clear(); }
        refresh.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        status.setText("Связываюсь с телевизором и запрашиваю список…");
        count.setText("Загрузка");
        new Thread(() -> {
            final MagiConnectAppsClient.Result result = MagiConnectAppsClient.fetch(host);
            final MagiConnectAppsClient.Result iconCatalog =
                    result.success ? MagiConnectAppsClient.fetch(host) : null;
            synchronized (iconUrlsByPackage) {
                iconUrlsByPackage.clear();
                attemptedIconPackages.clear();
                if (iconCatalog != null && iconCatalog.success) {
                    for (MagiConnectAppsClient.App iconApp : iconCatalog.apps) {
                        if (iconApp != null && iconApp.packageName != null
                                && iconApp.iconUrl != null && !iconApp.iconUrl.trim().isEmpty()) {
                            iconUrlsByPackage.put(iconApp.packageName, iconApp.iconUrl);
                        }
                    }
                }
            }
            runOnUiThread(() -> {
                lastReport = result.report;
                if (iconCatalog != null) {
                    lastReport += "\n\nОбновление каталога значков одним запросом 223>>GET: "
                            + (iconCatalog.success
                                ? iconUrlsByPackage.size() + " адресов получено; загрузка будет идти последовательно с одного временного порта."
                                : "не удалось обновить адреса; используются URL первого ответа.")
                            + "\n";
                }
                iconsLoaded = 0;
                iconsFailed = 0;
                refresh.setEnabled(true);
                progress.setVisibility(View.GONE);
                if (result.success) {
                    allApps.clear();
                    allApps.addAll(result.apps);
                    status.setText("Список получен непосредственно от телевизора.");
                    renderApps();
                } else {
                    allApps.clear();
                    renderApps();
                    count.setText("Список недоступен");
                    status.setText("Не удалось получить приложения. Проверьте подключение к Wi‑Fi.");
                    new AlertDialog.Builder(this)
                            .setTitle("Не удалось загрузить приложения")
                            .setMessage(result.report)
                            .setPositiveButton("Повторить", (d, w) -> loadApps())
                            .setNegativeButton("Закрыть", null)
                            .show();
                }
            });
        }, "Marfa-TV-Apps-Load").start();
    }

    private void renderApps() {
        if (list == null) return;
        list.removeAllViews();
        String query = search == null ? "" : search.getText().toString().trim()
                .toLowerCase(java.util.Locale.ROOT);
        int shown = 0;
        for (MagiConnectAppsClient.App app : allApps) {
            String name = app.displayName == null ? "" : app.displayName;
            String pkg = app.packageName == null ? "" : app.packageName;
            if (!query.isEmpty() && !name.toLowerCase(java.util.Locale.ROOT).contains(query)
                    && !pkg.toLowerCase(java.util.Locale.ROOT).contains(query)) continue;
            shown++;
            addAppCard(app);
        }
        count.setText(query.isEmpty()
                ? "НАЙДЕНО  ·  " + allApps.size()
                : "ПОКАЗАНО  ·  " + shown + " ИЗ " + allApps.size());
        if (allApps.isEmpty()) {
            list.addView(emptyState("Пока нет списка приложений",
                    "Нажмите «Обновить», чтобы запросить каталог у телевизора."));
        } else if (shown == 0) {
            list.addView(emptyState("Ничего не найдено",
                    "Попробуйте изменить название или package ID."));
        }
    }

    private void addAppCard(final MagiConnectAppsClient.App app) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(13), dp(15), dp(12));
        card.setBackground(round(PANEL, 17, 0xff2b3b4b));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(9);
        list.addView(card, cardLp);

        LinearLayout identity = new LinearLayout(this);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setBackground(round(0xff263647, 12, 0xff40556a));
        icon.setPadding(dp(5), dp(5), dp(5), dp(5));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(54), dp(54));
        iconLp.rightMargin = dp(13);
        identity.addView(icon, iconLp);
        loadAppIcon(app.packageName, app.iconUrl, icon);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(app.displayName, 16, TEXT, true);
        labels.addView(name);
        TextView packageId = text(app.packageName, 11, MUTED, false);
        packageId.setPadding(0, dp(4), 0, 0);
        labels.addView(packageId);
        identity.addView(labels, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(identity);
        View gap = new View(this);
        card.addView(gap, new LinearLayout.LayoutParams(1, dp(10)));

        TextView result = text("", 11, ACCENT, false);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Button launch = actionButton("Запустить", true);
        launch.setOnClickListener(v -> {
            launch.setEnabled(false);
            result.setText("Отправка команды запуска…");
            new Thread(() -> {
                MagiConnectAppsClient.LaunchResult r =
                        MagiConnectAppsClient.launch(host, app.packageName);
                runOnUiThread(() -> {
                    launch.setEnabled(true);
                    result.setText(r.commandSent
                            ? "Команда отправлена · проверьте экран ТВ"
                            : "Не удалось отправить команду");
                    if (!r.commandSent) showOperationReport("Ошибка запуска", r.report);
                });
            }, "Marfa-TV-App-Launch").start();
        });
        actions.addView(launch, new LinearLayout.LayoutParams(0, dp(44), 1f));
        Button back = actionButton("Назад", false);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        backLp.leftMargin = dp(8);
        actions.addView(back, backLp);
        back.setOnClickListener(v -> {
            back.setEnabled(false);
            result.setText("Отправка команды «Назад»…");
            new Thread(() -> {
                MagiConnectAppsClient.LaunchResult r = MagiConnectAppsClient.sendBack(host);
                runOnUiThread(() -> {
                    back.setEnabled(true);
                    result.setText(r.commandSent
                            ? "Команда «Назад» отправлена текущему приложению"
                            : "Не удалось отправить команду");
                    if (!r.commandSent) showOperationReport("Ошибка команды «Назад»", r.report);
                });
            }, "Marfa-TV-App-Back").start();
        });
        card.addView(actions);
        result.setPadding(0, dp(7), 0, 0);
        card.addView(result);
    }

    private void loadAppIcon(final String packageName, final String iconUrl,
                             final ImageView target) {
        target.setImageDrawable(null);
        final String viewTag = packageName + "|" + iconUrl;
        target.setTag(viewTag);
        if (iconUrl == null || iconUrl.trim().isEmpty()) {
            recordIconResult(iconUrl, "URL отсутствует");
            return;
        }

        // Use the fresh URL set from one catalogue response; all icons share its temporary port.
        final String batchUrl;
        synchronized (iconUrlsByPackage) {
            String freshUrl = iconUrlsByPackage.get(packageName);
            batchUrl = freshUrl == null || freshUrl.trim().isEmpty() ? iconUrl : freshUrl;
            if (!attemptedIconPackages.add(packageName)) return;
        }
        iconExecutor.execute(() -> {
            String currentUrl = batchUrl;
            Bitmap cached = iconBitmapCache.get(currentUrl);
            if (cached != null) {
                runOnUiThread(() -> {
                    if (!isFinishing() && target.getParent() != null
                            && viewTag.equals(target.getTag())) target.setImageBitmap(cached);
                });
                return;
            }
            StringBuilder trace = new StringBuilder();
            Bitmap bitmap = downloadIconWithRetries(packageName, currentUrl, trace, 1);
            if (bitmap == null) {
                trace.append("; без индивидуального 223>>GET: используется общий URL каталога");
            }

            if (bitmap != null) iconBitmapCache.put(currentUrl, bitmap);
            final Bitmap loadedBitmap = bitmap;
            final String result = bitmap == null
                    ? "Не загружен: " + trace
                    : "OK " + bitmap.getWidth() + "x" + bitmap.getHeight()
                        + "; " + trace;
            final String reportUrl = currentUrl;
            runOnUiThread(() -> {
                if (loadedBitmap != null && !isFinishing()
                        && target.getParent() != null
                        && viewTag.equals(target.getTag())) {
                    target.setImageBitmap(loadedBitmap);
                }
                recordIconResult(reportUrl, result);
            });
        });
    }

    private Bitmap downloadIconWithRetries(String packageName, String iconUrl,
                                           StringBuilder trace, int maxAttempts) {
        if (iconUrl == null || iconUrl.trim().isEmpty()) {
            trace.append("; URL пустой");
            return null;
        }
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                // Give TCL's temporary HTTP server a moment to finish opening the fresh endpoint.
                try {
                    Thread.sleep(300L);
                    trace.append("; повторная попытка ").append(attempt)
                            .append(" после паузы 300 мс");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    trace.append("; повторы прерваны");
                    return null;
                }
            }
            try {
                URL url = new URL(iconUrl.trim());
                String expectedHost = host == null ? "" : host.trim();
                if (!"http".equalsIgnoreCase(url.getProtocol())
                        || !expectedHost.equalsIgnoreCase(url.getHost())) {
                    trace.append("; URL не соответствует адресу ТВ");
                    return null;
                }
                IconHttpResult response = fetchIconOverSocket(url);
                if (response.statusCode == 200 && response.body != null
                        && response.body.length > 0) {
                    Bitmap bitmap = BitmapFactory.decodeByteArray(
                            response.body, 0, response.body.length);
                    if (bitmap != null) {
                        trace.append("; попытка ").append(attempt)
                                .append(", ").append(response.tcpDiagnostic)
                                .append(", ").append(response.body.length).append(" байт");
                        return bitmap;
                    }
                    trace.append("; попытка ").append(attempt)
                            .append(": HTTP 200, но тело не изображение");
                } else {
                    trace.append("; попытка ").append(attempt).append(": HTTP ")
                            .append(response.statusCode);
                }
            } catch (Exception e) {
                trace.append("; попытка ").append(attempt).append(": ")
                        .append(e.getClass().getSimpleName()).append(": ")
                        .append(e.getMessage() == null ? "без описания" : e.getMessage());
            }
        }
        return null;
    }

    private static final class IconHttpResult {
        int statusCode;
        String contentType;
        String tcpDiagnostic;
        byte[] body;
    }

    private IconHttpResult fetchIconOverSocket(URL url) throws Exception {
        int port = url.getPort() >= 0 ? url.getPort() : url.getDefaultPort();
        String endpoint = url.getHost() + ":" + port;
        long started = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(url.getHost(), port), 1800);
            socket.setSoTimeout(8000);
            String tcp = "TCP ДОСТУПЕН " + endpoint + " ("
                    + (System.currentTimeMillis() - started) + " мс)";
            OutputStream output = socket.getOutputStream();
            String path = url.getFile();
            if (path == null || path.isEmpty()) path = "/";
            String request = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + url.getHost() + ":" + port + "\r\n"
                    + "Accept: image/png,image/*,*/*\r\n"
                    + "Connection: close\r\n"
                    + "User-Agent: Marfa-TV-Control/1.0\r\n\r\n";
            output.write(request.getBytes("US-ASCII"));
            output.flush();

            BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
            String statusLine = readHttpLine(input);
            if (statusLine == null || !statusLine.startsWith("HTTP/")) {
                throw new IOException("Некорректная HTTP-строка ответа: " + statusLine);
            }
            String[] statusParts = statusLine.split(" ", 3);
            IconHttpResult result = new IconHttpResult();
            result.statusCode = statusParts.length > 1 ? Integer.parseInt(statusParts[1]) : -1;
            result.tcpDiagnostic = tcp;
            int contentLength = -1;
            boolean chunked = false;
            String line;
            while ((line = readHttpLine(input)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = line.substring(colon + 1).trim();
                if ("content-type".equals(name)) result.contentType = value;
                if ("content-length".equals(name)) {
                    try { contentLength = Integer.parseInt(value); } catch (Exception ignored) { }
                }
                if ("transfer-encoding".equals(name) && value.toLowerCase(Locale.ROOT).contains("chunked")) {
                    chunked = true;
                }
            }
            if (contentLength > 2 * 1024 * 1024) {
                throw new IOException("Значок слишком большой: " + contentLength + " байт");
            }
            result.body = chunked ? readChunkedBody(input) : readHttpBody(input, contentLength);
            if (result.body.length > 2 * 1024 * 1024) {
                throw new IOException("Значок превышает 2 МБ");
            }
            return result;
        }
    }

    private static String readHttpLine(InputStream input) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') break;
            if (value != '\r') line.write(value);
            if (line.size() > 8192) throw new IOException("Слишком длинный HTTP-заголовок");
        }
        if (value == -1 && line.size() == 0) return null;
        return new String(line.toByteArray(), "ISO-8859-1");
    }

    private static byte[] readHttpBody(InputStream input, int contentLength) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        while (contentLength < 0 || total < contentLength) {
            int wanted = contentLength < 0 ? buffer.length : Math.min(buffer.length, contentLength - total);
            int read = input.read(buffer, 0, wanted);
            if (read < 0) break;
            body.write(buffer, 0, read);
            total += read;
            if (total > 2 * 1024 * 1024) throw new IOException("Тело ответа больше 2 МБ");
        }
        if (contentLength >= 0 && total != contentLength) {
            throw new IOException("Ожидалось " + contentLength + " байт, получено " + total);
        }
        return body.toByteArray();
    }

    private static byte[] readChunkedBody(InputStream input) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = readHttpLine(input);
            if (sizeLine == null) throw new IOException("Оборван chunked-ответ");
            int semicolon = sizeLine.indexOf(';');
            String sizeText = (semicolon >= 0 ? sizeLine.substring(0, semicolon) : sizeLine).trim();
            int size;
            try { size = Integer.parseInt(sizeText, 16); }
            catch (Exception e) { throw new IOException("Некорректный размер HTTP chunk: " + sizeText); }
            if (size == 0) {
                while ((sizeLine = readHttpLine(input)) != null && !sizeLine.isEmpty()) { }
                break;
            }
            if (body.size() + size > 2 * 1024 * 1024) throw new IOException("Тело ответа больше 2 МБ");
            byte[] chunk = new byte[size];
            int offset = 0;
            while (offset < size) {
                int read = input.read(chunk, offset, size - offset);
                if (read < 0) throw new IOException("Оборван HTTP chunk");
                offset += read;
            }
            body.write(chunk);
            readHttpLine(input); // trailing CRLF
        }
        return body.toByteArray();
    }

    private void recordIconResult(String iconUrl, String outcome) {
        runOnUiThread(() -> {
            if (outcome != null && (outcome.startsWith("OK ") || outcome.contains("; OK "))) {
                iconsLoaded++;
            } else {
                iconsFailed++;
            }
            String shortUrl = iconUrl == null ? "(без URL)" : iconUrl;
            if (shortUrl.length() > 220) shortUrl = shortUrl.substring(0, 220) + "…";
            lastReport += "\nЗначок: " + shortUrl + "\nРезультат: " + outcome + "\n";
            status.setText("Значки: " + iconsLoaded + " загружено, "
                    + iconsFailed + " не загружено");
        });
    }

    private View emptyState(String title, String subtitle) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(38), dp(20), dp(38));
        box.setBackground(round(PANEL, 18, 0xff2b3b4b));
        TextView heading = text(title, 17, TEXT, true);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading);
        TextView hint = text(subtitle, 13, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(8), 0, 0);
        box.addView(hint);
        return box;
    }

    private void copyReportToClipboard() {
        String report = lastReport == null || lastReport.trim().isEmpty()
                ? "Отчёт ещё не получен. Нажмите «Обновить»." : lastReport;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, "Не удалось открыть буфер обмена", Toast.LENGTH_LONG).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("TCL MagiConnect report", report));
        Toast.makeText(this, "Отчёт скопирован. Можно вставить его в чат.", Toast.LENGTH_LONG).show();
    }

    private void showOperationReport(String title, String report) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(report)
                .setPositiveButton("Закрыть", null).show();
    }

    private Button actionButton(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(primary ? 0xff10232a : TEXT);
        b.setMinHeight(dp(42));
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setBackground(round(primary ? ACCENT : 0xff263647, 12,
                primary ? ACCENT : 0xff40556a));
        return b;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value == null ? "" : value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private GradientDrawable round(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
