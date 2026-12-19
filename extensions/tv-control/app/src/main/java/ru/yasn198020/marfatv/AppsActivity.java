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
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.io.InputStream;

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
            runOnUiThread(() -> {
                lastReport = result.report;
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
        loadAppIcon(app.iconUrl, icon);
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

    private void loadAppIcon(final String iconUrl, final ImageView target) {
        target.setImageDrawable(null);
        target.setTag(iconUrl);
        if (iconUrl == null || iconUrl.trim().isEmpty()) {
            recordIconResult(iconUrl, "URL отсутствует");
            return;
        }
        new Thread(() -> {
            HttpURLConnection connection = null;
            InputStream stream = null;
            Bitmap bitmap = null;
            String outcome = "неизвестная ошибка";
            String portDiagnostic = "";
            try {
                URL url = new URL(iconUrl.trim());
                String expectedHost = host == null ? "" : host.trim();
                if (!"http".equalsIgnoreCase(url.getProtocol())) {
                    outcome = "неподдерживаемый протокол: " + url.getProtocol();
                } else if (!expectedHost.equalsIgnoreCase(url.getHost())) {
                    outcome = "адрес значка не совпадает с IP ТВ (URL host="
                            + url.getHost() + ", выбран ТВ=" + expectedHost + ")";
                } else {
                    portDiagnostic = probeIconPort(url);
                    if (!portDiagnostic.startsWith("TCP ДОСТУПЕН")) {
                        outcome = portDiagnostic + "; HTTP GET не выполнялся";
                    } else {
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(6000);
                    connection.setReadTimeout(8000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestMethod("GET");
                    connection.setRequestProperty("Accept", "image/png,image/*,*/*");
                    int code = connection.getResponseCode();
                    String contentType = connection.getContentType();
                    int length = connection.getContentLength();
                    if (code != HttpURLConnection.HTTP_OK) {
                        outcome = "HTTP " + code + (contentType == null ? "" : ", " + contentType);
                    } else if (length > 2 * 1024 * 1024) {
                        outcome = "файл слишком большой: " + length + " байт";
                    } else {
                        stream = connection.getInputStream();
                        bitmap = BitmapFactory.decodeStream(stream);
                        if (bitmap == null) {
                            outcome = "HTTP 200, но ответ не декодируется как изображение"
                                    + (contentType == null ? "" : " (" + contentType + ")");
                        } else {
                            outcome = "OK " + bitmap.getWidth() + "x" + bitmap.getHeight()
                                    + (contentType == null ? "" : ", " + contentType);
                        }
                    }
                    }
                }
            } catch (Exception e) {
                outcome = e.getClass().getSimpleName() + ": "
                        + (e.getMessage() == null ? "без описания" : e.getMessage());
            } finally {
                if (stream != null) try { stream.close(); } catch (Exception ignored) { }
                if (connection != null) connection.disconnect();
            }
            if (!portDiagnostic.isEmpty() && !outcome.startsWith(portDiagnostic)) {
                outcome = portDiagnostic + "; " + outcome;
            }
            final Bitmap loadedBitmap = bitmap;
            final String result = outcome;
            runOnUiThread(() -> {
                if (loadedBitmap != null && !isFinishing()
                        && target.getParent() != null
                        && iconUrl.equals(target.getTag())) {
                    target.setImageBitmap(loadedBitmap);
                }
                recordIconResult(iconUrl, result);
            });
        }, "Marfa-TV-App-Icon").start();
    }

    /** Tests the exact host/port advertised by the TV; ports are never hardcoded. */
    private String probeIconPort(URL url) {
        int port = url.getPort() >= 0 ? url.getPort() : url.getDefaultPort();
        String endpoint = url.getHost() + ":" + port;
        synchronized (iconPortProbeResults) {
            String cached = iconPortProbeResults.get(endpoint);
            if (cached != null) return cached;
            String result;
            long started = System.currentTimeMillis();
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(url.getHost(), port), 4000);
                result = "TCP ДОСТУПЕН " + endpoint + " ("
                        + (System.currentTimeMillis() - started) + " мс)";
            } catch (Exception e) {
                result = "TCP НЕДОСТУПЕН " + endpoint + " — "
                        + e.getClass().getSimpleName() + ": "
                        + (e.getMessage() == null ? "без описания" : e.getMessage());
            }
            iconPortProbeResults.put(endpoint, result);
            return result;
        }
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
