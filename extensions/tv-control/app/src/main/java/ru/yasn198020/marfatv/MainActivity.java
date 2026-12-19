package ru.yasn198020.marfatv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.text.InputType;
import android.text.InputFilter;
import ru.yasn198020.marfatv.discovery.DeviceDescription;
import ru.yasn198020.marfatv.discovery.DiscoveredDevice;
import ru.yasn198020.marfatv.discovery.DiscoveryCoordinator;
import ru.yasn198020.marfatv.discovery.NsdDiscovery;
import ru.yasn198020.marfatv.discovery.SsdpDiscovery;
import ru.yasn198020.marfatv.discovery.UpnpInspector;
import ru.yasn198020.marfatv.discovery.UpnpControlClient;
import ru.yasn198020.marfatv.discovery.DialClient;
import ru.yasn198020.marfatv.discovery.UpnpService;
import ru.yasn198020.marfatv.storage.SelectedTvStore;
import ru.yasn198020.marfatv.remote.AndroidTvRemoteProbe;
import ru.yasn198020.marfatv.adb.AdbPairingClient;
import ru.yasn198020.marfatv.remote.AndroidTvRemotePairing;
import ru.yasn198020.marfatv.remote.AndroidTvRemoteControl;
import ru.yasn198020.marfatv.remote.MagiConnectProbe;
import ru.yasn198020.marfatv.remote.MagiConnectAppsClient;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground-only, manually started TV discovery screen. */
public class MainActivity extends Activity {
    private static final int REQUEST_LOCAL_NETWORK = 4107;
    private static final long SCAN_TIMEOUT_MS = 10500L;
    private Button scanButton;
    private ProgressBar progressBar;
    private TextView statusText;
    private LinearLayout resultsContainer;
    private ScanState state = ScanState.IDLE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WifiManager.MulticastLock multicastLock;
    private SsdpDiscovery ssdp;
    private NsdDiscovery nsd;
    private DiscoveryCoordinator coordinator;
    private boolean scanActive;
    private LinearLayout remotePanel;
    private AndroidTvRemoteControl remoteControl;
    private TextView remoteDiagnosticView;
    // Network writes must never run on Android's UI thread; preserve key order.
    private final ExecutorService remoteCommandExecutor = Executors.newSingleThreadExecutor();
    private BroadcastReceiver networkReceiver;
    private final Runnable scanTimeout = new Runnable() {
        @Override public void run() { finishScan("Поиск завершён"); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        scanButton = (Button) findViewById(R.id.scan_button);
        progressBar = (ProgressBar) findViewById(R.id.scan_progress);
        statusText = (TextView) findViewById(R.id.status_text);
        resultsContainer = (LinearLayout) findViewById(R.id.results_container);
        scanButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                if (scanActive) finishScan("Поиск остановлен");
                else beginUserRequestedScan();
            }
        });
        renderState(ScanState.IDLE);
        showSavedSelection();
        refreshRemotePanel();
    }

    private void beginUserRequestedScan() {
        if (Build.VERSION.SDK_INT >= 37 &&
                checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")
                        != PackageManager.PERMISSION_GRANTED) {
            renderState(ScanState.PERMISSION_REQUIRED);
            requestPermissions(new String[]{"android.permission.ACCESS_LOCAL_NETWORK"},
                    REQUEST_LOCAL_NETWORK);
            return;
        }
        if (!isWifiConnected()) {
            renderState(ScanState.NO_NETWORK);
            return;
        }
        startScan();
    }

    private void startScan() {
        if (scanActive) return;
        scanActive = true;
        coordinator = new DiscoveryCoordinator();
        resultsContainer.removeAllViews();
        renderState(ScanState.SCANNING);
        statusText.setText("Поиск через SSDP/UPnP и mDNS/DNS-SD…");
        acquireMulticastLock();
        registerNetworkMonitor();

        nsd = new NsdDiscovery(this);
        nsd.start(new NsdDiscovery.Listener() {
            @Override public void onService(String name, String type,
                    java.net.InetAddress address, int port, java.util.Map<String,String> attributes) {
                if (!scanActive) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!scanActive) return;
                        coordinator.addNsd(name, type, address, port, attributes);
                        renderResults();
                    }
                });
            }
            @Override public void onError(String message) {
                if (scanActive) runOnUiThread(new Runnable() {
                    @Override public void run() { if (scanActive) statusText.setText("mDNS: " + message); }
                });
            }
        });

        ssdp = new SsdpDiscovery();
        ssdp.start(new SsdpDiscovery.Listener() {
            @Override public void onDevice(ru.yasn198020.marfatv.discovery.SsdpResponse response,
                    DeviceDescription description) {
                if (!scanActive) return;
                coordinator.addSsdp(response, description);
                renderResults();
            }
            @Override public void onFinished() { }
            @Override public void onError(String message) {
                if (scanActive && coordinator.snapshot().isEmpty()) {
                    statusText.setText(message + ". Ожидаю mDNS…");
                }
            }
        });
        handler.removeCallbacks(scanTimeout);
        handler.postDelayed(scanTimeout, SCAN_TIMEOUT_MS);
    }

    private void finishScan(String message) {
        if (!scanActive) return;
        scanActive = false;
        handler.removeCallbacks(scanTimeout);
        unregisterNetworkMonitor();
        if (ssdp != null) { ssdp.cancel(); ssdp = null; }
        if (nsd != null) { nsd.stop(); nsd = null; }
        releaseMulticastLock();
        renderState(ScanState.COMPLETE);
        List<DiscoveredDevice> found = coordinator == null
                ? java.util.Collections.<DiscoveredDevice>emptyList() : coordinator.snapshot();
        statusText.setText(found.isEmpty()
                ? message + ". Устройства не найдены. Проверьте одну Wi-Fi сеть и изоляцию клиентов роутера."
                : message + ". Найдено устройств: " + found.size());
        renderResults();
    }

    private void renderResults() {
        if (coordinator == null) return;
        resultsContainer.removeAllViews();
        for (final DiscoveredDevice device : coordinator.snapshot()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(18, 14, 18, 14);
            card.setBackgroundResource(android.R.drawable.dialog_holo_light_frame);

            TextView title = new TextView(this);
            title.setText(device.displayName());
            title.setTextSize(18);
            title.setTextColor(0xff17212b);
            card.addView(title);

            TextView details = new TextView(this);
            StringBuilder info = new StringBuilder();
            if (device.manufacturer != null) info.append(device.manufacturer).append(" ");
            if (device.model != null) info.append(device.model);
            if (info.length() > 0) info.append("\n");
            info.append("IP: ").append(device.ipAddress == null ? "не определён" : device.ipAddress);
            info.append("\nИсточник: ").append(join(device.sources));
            info.append("\nТип: ").append(device.classification);
            if (!device.serviceTypes.isEmpty()) info.append("\nСлужбы: ").append(join(device.serviceTypes));
            if (!device.attributes.isEmpty()) info.append("\nДанные служб: ").append(device.attributes.toString());
            details.setText(info.toString());
            details.setTextSize(14);
            details.setTextColor(0xff536273);
            card.addView(details);

            Button choose = new Button(this);
            choose.setText("Выбрать этот телевизор");
            choose.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    new SelectedTvStore(MainActivity.this).save(device);
                    refreshRemotePanel();
                    Toast.makeText(MainActivity.this, "Телевизор сохранён", Toast.LENGTH_SHORT).show();
                    showSavedSelection();
                }
            });
            card.addView(choose);

            Button inspect = new Button(this);
            inspect.setText("Исследовать возможности");
            inspect.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { inspectDevice(device, card); }
            });
            card.addView(inspect);

            // TCL discovery metadata is inconsistent across SSDP and mDNS.
            // Check every user-visible and UPnP field, not only manufacturer/model.
            if (isTclDevice(device) && device.ipAddress != null) {
                Button magiCheck = new Button(this);
                magiCheck.setText("Проверить TCL MagiConnect");
                magiCheck.setOnClickListener(v -> {
                    magiCheck.setEnabled(false);
                    magiCheck.setText("Проверка MagiConnect…");
                    final TextView magiReport = new TextView(MainActivity.this);
                    magiReport.setText("Подключаюсь к TCP 6553 и отправляю только запрос идентификации 159…");
                    magiReport.setTextSize(14);
                    magiReport.setTextColor(0xff263746);
                    card.addView(magiReport);
                    addCopyButton(card, magiReport, "Копировать отчёт MagiConnect");
                    new Thread(() -> {
                        final MagiConnectProbe.Result result = MagiConnectProbe.check(device.ipAddress);
                        runOnUiThread(() -> {
                            magiReport.setText(result.report);
                            magiCheck.setEnabled(true);
                            magiCheck.setText(result.supported
                                    ? "Повторить проверку MagiConnect"
                                    : "Повторить проверку MagiConnect");
                        });
                    }, "Marfa-MagiConnect-Probe").start();
                });
                card.addView(magiCheck);

                Button appsButton = new Button(this);
                appsButton.setText("Открыть приложения  →");
                appsButton.setOnClickListener(v -> {
                    new SelectedTvStore(MainActivity.this).save(device);
                    startActivity(new Intent(MainActivity.this, AppsActivity.class));
                });
                card.addView(appsButton);
            }

            if (shouldShowAdbPairing(device)) {
                final int adbPairingPort = getAdbPairingPort(device);
                final boolean adbServiceFound = hasAdbPairingService(device);
                Button pairAdb = new Button(this);
                boolean adbAlreadyPaired = device.ipAddress != null
                        && getSharedPreferences("adb_wireless", MODE_PRIVATE)
                        .getBoolean("paired_" + device.ipAddress, false);
                if (adbAlreadyPaired) {
                    pairAdb.setText("ADB-сопряжение уже выполнено");
                    pairAdb.setEnabled(false);
                } else if (adbServiceFound && adbPairingPort > 0) {
                    pairAdb.setText("Сопрячь ADB для списка приложений");
                    pairAdb.setEnabled(true);
                    pairAdb.setOnClickListener(v ->
                            showAdbPairingDialog(device, adbPairingPort, pairAdb));
                } else {
                    pairAdb.setText(adbServiceFound
                            ? "ADB-служба найдена, но порт не определён"
                            : "ADB не обнаружен — включите «Беспроводную отладку» и повторите поиск");
                    pairAdb.setEnabled(false);
                }
                card.addView(pairAdb);
            }

            if (hasAndroidTvRemote(device)) {
                Button remoteCheck = new Button(this);
                remoteCheck.setText("Проверить Android TV Remote");
                remoteCheck.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) {
                        remoteCheck.setEnabled(false);
                        remoteCheck.setText("Проверка портов…");
                        final TextView remoteReport = new TextView(MainActivity.this);
                        remoteReport.setText("Проверяю сетевые каналы Android TV Remote v2…");
                        remoteReport.setTextSize(14);
                        remoteReport.setTextColor(0xff263746);
                        card.addView(remoteReport);
                        addCopyButton(card, remoteReport, "Копировать отчёт");
                        new Thread(new Runnable() {
                            @Override public void run() {
                                final AndroidTvRemoteProbe.Result result =
                                        AndroidTvRemoteProbe.check(device.ipAddress, device.port);
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        remoteReport.setText(result.report);
                                        remoteCheck.setEnabled(true);
                                        remoteCheck.setText("Повторить проверку Android TV Remote");
                                    }
                                });
                            }
                        }, "Marfa-AndroidTVRemote-Probe").start();
                    }
                });
                card.addView(remoteCheck);

                Button pairRemote = new Button(this);
                final String pairedHost = device.ipAddress == null ? "" : device.ipAddress;
                boolean alreadyPaired = !pairedHost.isEmpty()
                        && getSharedPreferences("android_tv_remote", MODE_PRIVATE)
                        .getBoolean("paired_" + pairedHost, false);
                pairRemote.setText(alreadyPaired
                        ? "Android TV Remote уже сопряжён" : "Сопрячь Android TV Remote");
                pairRemote.setEnabled(!alreadyPaired);
                pairRemote.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) {
                        pairRemote.setEnabled(false);
                        pairRemote.setText("Подключение для сопряжения…");
                        startAndroidTvPairing(device, pairRemote);
                    }
                });
                card.addView(pairRemote);
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 12;
            resultsContainer.addView(card, lp);
        }
        refreshRemotePanel();
    }


    private boolean isTclDevice(DiscoveredDevice device) {
        if (device == null) return false;
        StringBuilder metadata = new StringBuilder();
        appendMetadata(metadata, device.name);
        appendMetadata(metadata, device.manufacturer);
        appendMetadata(metadata, device.model);
        appendMetadata(metadata, device.udn);
        appendMetadata(metadata, device.classification);
        for (String source : device.sources) appendMetadata(metadata, source);
        for (String service : device.serviceTypes) appendMetadata(metadata, service);
        for (java.util.Map.Entry<String, String> entry : device.attributes.entrySet()) {
            appendMetadata(metadata, entry.getKey());
            appendMetadata(metadata, entry.getValue());
        }
        String value = metadata.toString().toLowerCase(java.util.Locale.US);
        return value.contains("tcl") || value.contains("beyondtv")
                || value.contains("r851t02") || value.contains("592143970");
    }

    private void appendMetadata(StringBuilder target, String value) {
        if (value != null) target.append(' ').append(value);
    }

    private void addMagiConnectAppRows(final String host,
            List<MagiConnectAppsClient.App> apps,
            LinearLayout container, final TextView reportView) {
        TextView heading = new TextView(this);
        heading.setText("Приложения телевизора — нажмите «Запустить»");
        heading.setTextSize(16);
        heading.setTextColor(0xff17212b);
        heading.setPadding(0, 14, 0, 6);
        container.addView(heading);

        for (final MagiConnectAppsClient.App app : apps) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, 5, 0, 5);

            LinearLayout labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(app.displayName);
            name.setTextSize(15);
            name.setTextColor(0xff17212b);
            labels.addView(name);
            TextView packageId = new TextView(this);
            packageId.setText(app.packageName);
            packageId.setTextSize(11);
            packageId.setTextColor(0xff647487);
            labels.addView(packageId);
            row.addView(labels, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            final TextView launchStatus = new TextView(this);
            launchStatus.setText("");
            launchStatus.setTextSize(11);
            launchStatus.setTextColor(0xff536273);

            Button launch = new Button(this);
            launch.setText("Запустить");
            launch.setOnClickListener(v -> {
                launch.setEnabled(false);
                launchStatus.setText("Отправка команды…");
                new Thread(() -> {
                    final MagiConnectAppsClient.LaunchResult result =
                            MagiConnectAppsClient.launch(host, app.packageName);
                    runOnUiThread(() -> {
                        launch.setEnabled(true);
                        launchStatus.setText(result.commandSent
                                ? "Команда отправлена; проверьте ТВ"
                                : "Не удалось отправить");
                        CharSequence previous = reportView.getText();
                        reportView.setText(previous + "\n\n" + result.report);
                    });
                }, "Marfa-MagiConnect-Launch").start();
            });
            row.addView(launch);

            Button close = new Button(this);
            close.setText("Закрыть");
            close.setOnClickListener(v -> {
                close.setEnabled(false);
                launchStatus.setText("Отправка команды «Назад» для текущего приложения…");
                new Thread(() -> {
                    final MagiConnectAppsClient.LaunchResult result =
                            MagiConnectAppsClient.sendBack(host);
                    runOnUiThread(() -> {
                        close.setEnabled(true);
                        launchStatus.setText(result.commandSent
                                ? "Команда «Назад» отправлена; проверьте экран ТВ"
                                : "Не удалось отправить команду закрытия");
                        CharSequence previous = reportView.getText();
                        reportView.setText(previous + "\n\n" + result.report);
                    });
                }, "Marfa-MagiConnect-Close").start();
            });
            row.addView(close);

            container.addView(row);
            container.addView(launchStatus);
            View separator = new View(this);
            separator.setBackgroundColor(0xffd8dee5);
            container.addView(separator, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private void startAndroidTvPairing(final DiscoveredDevice device, final Button button) {
        new Thread(new Runnable() {
            @Override public void run() {
                AndroidTvRemotePairing session = null;
                try {
                    session = AndroidTvRemotePairing.begin(MainActivity.this, device.ipAddress);
                    final AndroidTvRemotePairing activeSession = session;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            button.setEnabled(true);
                            button.setText("Ожидание кода на телевизоре…");
                            final EditText codeInput = new EditText(MainActivity.this);
                            codeInput.setSingleLine(true);
                            codeInput.setInputType(InputType.TYPE_CLASS_TEXT
                                    | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
                            codeInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
                            codeInput.setHint("Например, A1B2C3");
                            AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("Сопряжение с телевизором")
                                    .setMessage("На экране телевизора должен появиться шестизначный код. Введите его здесь.")
                                    .setView(codeInput)
                                    .setNegativeButton("Отмена", (d, which) -> activeSession.close())
                                    .setPositiveButton("Подтвердить", null)
                                    .create();
                            dialog.setOnCancelListener(d -> activeSession.close());
                            dialog.setOnDismissListener(d -> {
                                if (!dialog.isShowing()) {
                                    // The session is closed by the cancel path or after successful pairing.
                                }
                            });
                            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                    .setOnClickListener(v -> {
                                        final String code = codeInput.getText().toString().trim();
                                        if (!code.matches("[0-9a-fA-F]{6}")) {
                                            codeInput.setError("Нужно ровно 6 символов 0–9 или A–F");
                                            return;
                                        }
                                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                                        button.setText("Проверка кода…");
                                        new Thread(new Runnable() {
                                            @Override public void run() {
                                                try {
                                                    activeSession.finish(code);
                                                    runOnUiThread(new Runnable() {
                                                        @Override public void run() {
                                                            dialog.dismiss();
                                                            button.setText("Android TV Remote сопряжён");
                                                            button.setEnabled(false);
                                                            getSharedPreferences("android_tv_remote", MODE_PRIVATE)
                                                                    .edit().putBoolean("paired_" + device.ipAddress, true).apply();
                                                            new SelectedTvStore(MainActivity.this).save(device);
                                                            refreshRemotePanel();
                                                            Toast.makeText(MainActivity.this,
                                                                    "Телевизор успешно сопряжён", Toast.LENGTH_LONG).show();
                                                        }
                                                    });
                                                } catch (final Exception e) {
                                                    activeSession.close();
                                                    runOnUiThread(new Runnable() {
                                                        @Override public void run() {
                                                            dialog.dismiss();
                                                            button.setEnabled(true);
                                                            button.setText("Повторить сопряжение");
                                                            showPairingError("Не удалось выполнить сопряжение", e);
                                                        }
                                                    });
                                                }
                                            }
                                        }, "Marfa-AndroidTVRemote-FinishPairing").start();
                                    }));
                            dialog.show();
                        }
                    });
                } catch (final Exception e) {
                    if (session != null) session.close();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            button.setEnabled(true);
                            button.setText("Повторить сопряжение");
                            showPairingError("Не удалось начать TLS-сопряжение", e);
                        }
                    });
                }
            }
        }, "Marfa-AndroidTVRemote-Pairing").start();
    }

    private void addCopyButton(LinearLayout parent, final TextView source, String label) {
        Button copy = new Button(this);
        copy.setText(label);
        copy.setOnClickListener(v -> {
            String report = source.getText() == null ? "" : source.getText().toString();
            if (report.trim().isEmpty()) {
                Toast.makeText(MainActivity.this, "Отчёт пока пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipboardManager clipboard = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) {
                Toast.makeText(MainActivity.this, "Буфер обмена недоступен", Toast.LENGTH_SHORT).show();
                return;
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("Marfa TV Control report", report));
            Toast.makeText(MainActivity.this, "Отчёт скопирован", Toast.LENGTH_SHORT).show();
        });
        parent.addView(copy);
    }

    private void showPairingError(String title, Exception error) {
        final String report = title + "\n"
                + (error.getMessage() == null ? error.getClass().getName() : error.getMessage())
                + "\nТип исключения: " + error.getClass().getName();
        new AlertDialog.Builder(MainActivity.this).setTitle(title).setMessage(report)
                .setPositiveButton("Скопировать ошибку", (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Marfa TV Control error", report));
                        Toast.makeText(MainActivity.this, "Ошибка скопирована", Toast.LENGTH_SHORT).show();
                    }
                }).setNegativeButton("Закрыть", null).show();
    }
    private boolean shouldShowAdbPairing(DiscoveredDevice device) {
        // Do not advertise ADB pairing on devices that do not publish its
        // pairing service. Keep the ADB path available for compatible TVs.
        return hasAdbPairingService(device);
    }

    private boolean hasAdbPairingService(DiscoveredDevice device) {
        for (String type : device.serviceTypes) {
            if (type != null && type.toLowerCase(java.util.Locale.US)
                    .contains("_adb-tls-pairing._tcp")) return true;
        }
        return false;
    }

    private int getAdbPairingPort(DiscoveredDevice device) {
        for (String type : device.serviceTypes) {
            if (type == null || !type.toLowerCase(java.util.Locale.US)
                    .contains("_adb-tls-pairing._tcp")) continue;
            String value = device.attributes.get("marfa.internal.servicePort."
                    + type.toLowerCase(java.util.Locale.US));
            if (value == null) continue;
            try {
                int port = Integer.parseInt(value);
                if (port > 0 && port <= 65535) return port;
            } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    private void showAdbPairingDialog(final DiscoveredDevice device,
                                      final int pairingPort, final Button button) {
        if (device.ipAddress == null || pairingPort <= 0) {
            Toast.makeText(this, "Не найден адрес или порт ADB pairing", Toast.LENGTH_LONG).show();
            return;
        }
        final EditText codeInput = new EditText(this);
        codeInput.setSingleLine(true);
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        codeInput.setHint("Шестизначный код с экрана ТВ");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Сопряжение ADB")
                .setMessage("Откройте на телевизоре «Для разработчиков → Беспроводная отладка → Сопрячь устройство». Введите шестизначный код.")
                .setView(codeInput)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сопрячь", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    final String code = codeInput.getText().toString().trim();
                    if (!code.matches("[0-9]{6}")) {
                        codeInput.setError("Введите ровно 6 цифр");
                        return;
                    }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                    button.setEnabled(false);
                    button.setText("Выполняется ADB-сопряжение…");
                    new Thread(() -> {
                        try {
                            final AdbPairingClient.PairingResult result =
                                    AdbPairingClient.pair(MainActivity.this, device.ipAddress,
                                            pairingPort, code);
                            runOnUiThread(() -> {
                                dialog.dismiss();
                                getSharedPreferences("adb_wireless", MODE_PRIVATE).edit()
                                        .putBoolean("paired_" + device.ipAddress, true)
                                        .putString("guid_" + device.ipAddress, result.deviceGuid)
                                        .putString("key_sha256_" + device.ipAddress, result.publicKeySha256)
                                        .apply();
                                button.setText("ADB-сопряжение выполнено");
                                button.setEnabled(false);
                                Toast.makeText(MainActivity.this,
                                        "ADB-сопряжение успешно. GUID: " + result.deviceGuid,
                                        Toast.LENGTH_LONG).show();
                            });
                        } catch (final Exception error) {
                            runOnUiThread(() -> {
                                button.setEnabled(true);
                                button.setText("Повторить ADB-сопряжение");
                                dialog.dismiss();
                                showPairingError("Не удалось выполнить ADB-сопряжение", error);
                            });
                        }
                    }, "Marfa-ADB-Pairing").start();
                }));
        dialog.show();
    }

    private boolean hasAndroidTvRemote(DiscoveredDevice device) {
        for (String type : device.serviceTypes) {
            if (type != null && type.toLowerCase(java.util.Locale.US).contains("androidtvremote")) return true;
        }
        return false;
    }

    private void inspectDevice(final DiscoveredDevice device, final LinearLayout card) {
        final TextView reportView = new TextView(this);
        reportView.setText("Исследование устройства…");
        reportView.setTextSize(14);
        reportView.setTextColor(0xff263746);
        card.addView(reportView);
        addCopyButton(card, reportView, "Копировать отчёт");
        if (device.descriptionUrl == null) {
            StringBuilder hint = new StringBuilder("UPnP-описание не объявлено. Сетевые службы: ");
            hint.append(device.serviceTypes.isEmpty() ? "не определены" : join(device.serviceTypes));
            for (String type : device.serviceTypes) {
                String t = type.toLowerCase(java.util.Locale.US);
                if (t.contains("androidtvremote")) hint.append("\\nAndroid TV Remote v2: обнаружен протокол управления; для команд и громкости требуется защищённое сопряжение с кодом на экране. Сопряжение в этой версии ещё не реализовано.");
                else if (t.contains("googlecast")) hint.append("\\nGoogle Cast: обнаружен приёмник трансляции. Это не подтверждает наличие команд управления громкостью телевизора.");
                else if (t.contains("airplay")) hint.append("\\nAirPlay: обнаружена служба передачи/трансляции; управление телевизором не подтверждено.");
                else if (t.contains("roku-ecp")) hint.append("\\nRoku ECP: обнаружена служба. Управляющие команды не включены; доступность ограничивается настройками и правилами платформы.");
                else if (t.contains("samsung")) hint.append("\\nSamsung: обнаружена фирменная служба; для управления может требоваться подтверждение на экране и токен.");
                else if (t.contains("webos") || t.contains("lgsmarttv")) hint.append("\\nLG webOS: обнаружена служба; управление обычно требует подтверждения сопряжения.");
            }
            hint.append("\\nЭто не означает, что телевизор не умеет управлять громкостью: сейчас нет доступного UPnP-адреса управления.");
            reportView.setText(hint.toString());
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                final DialClient.Report dialReport =
                        new DialClient().inspect(device.descriptionUrl, device.ipAddress);
                try {
                    UpnpInspector.Report report = new UpnpInspector().inspect(device.descriptionUrl, device.ipAddress);
                    final UpnpInspector.ServiceResult volume = report.volumeService();
                    final int[] currentVolume = new int[]{-1};
                    if (volume != null) {
                        try { currentVolume[0] = new UpnpControlClient().getVolume(
                                new java.net.URL(device.descriptionUrl), device.ipAddress, volume.service); }
                        catch (Exception ignored) { currentVolume[0] = -1; }
                    }
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            StringBuilder text = new StringBuilder();
                            text.append("Производитель: ").append(report.device.manufacturer == null ? "не определён" : report.device.manufacturer);
                            text.append("\nМодель: ").append(report.device.modelName == null ? "не определена" : report.device.modelName);
                            text.append("\nТип UPnP: ").append(report.device.deviceType == null ? "не указан" : report.device.deviceType);
                            text.append("\nОбнаружено служб: ").append(report.services.size());
                            text.append("\n\n").append(dialReport.format());
                            for (UpnpInspector.ServiceResult item : report.services) {
                                text.append("\n\n• ").append(item.service.serviceType == null ? "Служба без типа" : item.service.serviceType);
                                if (item.description != null) {
                                    text.append("\nДействия: ").append(join(item.description.actions));
                                } else {
                                    text.append("\nОписание действий: ").append(item.error == null ? "не получено" : item.error);
                                }
                            }
                            if (volume == null) {
                                text.append("\n\nГромкость по UPnP: не обнаружена.");
                                text.append("\nЭто не доказывает отсутствие громкости: может требоваться протокол производителя или сопряжение.");
                            } else if (currentVolume[0] >= 0) {
                                text.append("\n\nГромкость UPnP: ").append(currentVolume[0]).append("/100. Ниже доступен регулятор.");
                            } else {
                                text.append("\n\nКоманды GetVolume и SetVolume объявлены, но чтение громкости не удалось. Возможны ограничения прошивки или SOAP.");
                            }
                            reportView.setText(text.toString());
                            if (volume != null) {
                                TextView label = new TextView(MainActivity.this);
                                label.setText("Громкость телевизора");
                                card.addView(label);
                                final SeekBar slider = new SeekBar(MainActivity.this);
                                slider.setMax(100);
                                if (currentVolume[0] >= 0) slider.setProgress(currentVolume[0]);
                                card.addView(slider);
                                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                                    private boolean userTracking;
                                    @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { }
                                    @Override public void onStartTrackingTouch(SeekBar bar) { userTracking = true; }
                                    @Override public void onStopTrackingTouch(final SeekBar bar) {
                                        if (!userTracking) return;
                                        userTracking = false;
                                        final int value = bar.getProgress();
                                        new Thread(new Runnable() {
                                            @Override public void run() {
                                                try {
                                                    new UpnpControlClient().setVolume(new java.net.URL(device.descriptionUrl),
                                                            device.ipAddress, volume.service, value);
                                                    runOnUiThread(new Runnable() {
                                                        @Override public void run() {
                                                            Toast.makeText(MainActivity.this, "Громкость установлена: " + value, Toast.LENGTH_SHORT).show();
                                                        }
                                                    });
                                                } catch (final Exception e) {
                                                    runOnUiThread(new Runnable() {
                                                        @Override public void run() {
                                                            Toast.makeText(MainActivity.this, "Не удалось изменить громкость: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                                        }
                                                    });
                                                }
                                            }
                                        }).start();
                                    }
                                });
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { reportView.setText("Не удалось исследовать UPnP: " + e.getMessage() + "\n\n" + dialReport.format()); }
                    });
                }
            }
        }, "Marfa-TV-Inspector").start();
    }


    private void refreshRemotePanel() {
        if (remotePanel != null && remotePanel.getParent() instanceof LinearLayout) {
            ((LinearLayout) remotePanel.getParent()).removeView(remotePanel);
        }
        remotePanel = null;
        SelectedTvStore.SavedTv saved = new SelectedTvStore(this).load();
        if (saved == null || saved.ip == null) return;
        boolean remotePaired = getSharedPreferences("android_tv_remote", MODE_PRIVATE)
                .getBoolean("paired_" + saved.ip, false);
        if (!remotePaired) {
            if (!isTclSavedTv(saved)) return;
            remotePanel = new LinearLayout(this);
            remotePanel.setOrientation(LinearLayout.VERTICAL);
            remotePanel.setPadding(dp(18), dp(16), dp(18), dp(16));
            android.graphics.drawable.GradientDrawable appsPanelBg =
                    new android.graphics.drawable.GradientDrawable();
            appsPanelBg.setColor(0xff111a26);
            appsPanelBg.setCornerRadius(dp(20));
            appsPanelBg.setStroke(dp(1), 0xff263647);
            remotePanel.setBackground(appsPanelBg);
            TextView appsTitle = new TextView(this);
            appsTitle.setText("Приложения телевизора");
            appsTitle.setTextSize(18);
            appsTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            appsTitle.setTextColor(0xfff4f7fb);
            remotePanel.addView(appsTitle);
            Button openApps = createRemoteButton("Открыть список приложений  →", true);
            openApps.setOnClickListener(v ->
                    startActivity(new Intent(MainActivity.this, AppsActivity.class)));
            LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            appsLp.topMargin = dp(12);
            remotePanel.addView(openApps, appsLp);
            LinearLayout.LayoutParams panelLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            panelLp.topMargin = dp(14);
            resultsContainer.addView(remotePanel, panelLp);
            return;
        }

        final int ink = 0xff17212b;
        final int muted = 0xff8b98a8;
        final int accent = 0xff75e0d0;
        remotePanel = new LinearLayout(this);
        remotePanel.setOrientation(LinearLayout.VERTICAL);
        remotePanel.setPadding(dp(18), dp(18), dp(18), dp(18));
        android.graphics.drawable.GradientDrawable panelBg =
                new android.graphics.drawable.GradientDrawable();
        panelBg.setColor(0xff111a26);
        panelBg.setCornerRadius(dp(24));
        panelBg.setStroke(dp(1), 0xff263647);
        remotePanel.setBackground(panelBg);
        if (Build.VERSION.SDK_INT >= 21) remotePanel.setElevation(dp(5));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView mark = new TextView(this);
        mark.setText("M");
        mark.setTextSize(20);
        mark.setTypeface(null, android.graphics.Typeface.BOLD);
        mark.setTextColor(0xff111a26);
        mark.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable markBg =
                new android.graphics.drawable.GradientDrawable();
        markBg.setColor(accent);
        markBg.setCornerRadius(dp(14));
        mark.setBackground(markBg);
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        header.addView(mark, markLp);

        LinearLayout titleStack = new LinearLayout(this);
        titleStack.setOrientation(LinearLayout.VERTICAL);
        titleStack.setPadding(dp(12), 0, 0, 0);
        TextView eyebrow = new TextView(this);
        eyebrow.setText("MARFA  /  TV CONTROL");
        eyebrow.setTextSize(10);
        eyebrow.setLetterSpacing(0.12f);
        eyebrow.setTextColor(muted);
        titleStack.addView(eyebrow);
        TextView heading = new TextView(this);
        heading.setText("Пульт управления");
        heading.setTextSize(21);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        heading.setTextColor(0xfff4f7fb);
        titleStack.addView(heading);
        header.addView(titleStack, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        remotePanel.addView(header);

        TextView target = new TextView(this);
        target.setText((saved.name == null ? "Телевизор" : saved.name) + "   ·   " + saved.ip);
        target.setTextSize(13);
        target.setTextColor(muted);
        target.setPadding(dp(58), dp(2), 0, dp(14));
        remotePanel.addView(target);
        if (isTclSavedTv(saved)) {
            Button openApps = createRemoteButton("Приложения  →", true);
            openApps.setOnClickListener(v ->
                    startActivity(new Intent(MainActivity.this, AppsActivity.class)));
            LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            appsLp.bottomMargin = dp(14);
            remotePanel.addView(openApps, appsLp);
        }

        final TextView connectionStatus = new TextView(this);
        connectionStatus.setText("●   Не подключено");
        connectionStatus.setTextSize(12);
        connectionStatus.setTypeface(null, android.graphics.Typeface.BOLD);
        connectionStatus.setTextColor(0xffffd18a);
        connectionStatus.setGravity(android.view.Gravity.CENTER_VERTICAL);
        connectionStatus.setPadding(dp(13), 0, dp(13), 0);
        android.graphics.drawable.GradientDrawable statusBg =
                new android.graphics.drawable.GradientDrawable();
        statusBg.setColor(0xff28313d);
        statusBg.setCornerRadius(dp(18));
        connectionStatus.setBackground(statusBg);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
        statusLp.bottomMargin = dp(12);
        remotePanel.addView(connectionStatus, statusLp);

        remoteDiagnosticView = new TextView(this);
        remoteDiagnosticView.setText("Диагностика Android TV Remote появится после подключения или попытки подключения.");
        remoteDiagnosticView.setTextSize(12);
        remoteDiagnosticView.setTextColor(muted);
        remoteDiagnosticView.setPadding(0, dp(8), 0, dp(8));

        final Button connect = createRemoteButton("Подключить пульт", true);
        connect.setOnClickListener(v -> {
            connect.setEnabled(false);
            connect.setText("Подключение…");
            connectionStatus.setText("●   Подключаюсь к телевизору…");
            connectionStatus.setTextColor(0xffffd18a);
            if (remoteControl != null) remoteControl.close();
            try {
                remoteControl = new AndroidTvRemoteControl(MainActivity.this, saved.ip,
                        new AndroidTvRemoteControl.Listener() {
                            @Override public void onReady() {
                                runOnUiThread(() -> {
                                    connectionStatus.setText("●   Подключено · пульт готов");
                                    connectionStatus.setTextColor(0xff75e0a6);
                                    remoteDiagnosticView.setText(clientDiagnosticReport());
                                    connect.setText("Переподключить");
                                    connect.setEnabled(true);
                                });
                            }
                            @Override public void onDisconnected(String reason) {
                                runOnUiThread(() -> {
                                    connectionStatus.setText("●   Связь потеряна: " + reason);
                                    connectionStatus.setTextColor(0xffff8f8f);
                                    remoteDiagnosticView.setText(remoteControl == null
                                            ? "Причина: " + reason : remoteControl.getDiagnosticReport());
                                    connect.setText("Подключить снова");
                                    connect.setEnabled(true);
                                });
                            }
                        });
                final AndroidTvRemoteControl client = remoteControl;
                new Thread(() -> {
                    try {
                        client.connect();
                    } catch (Exception e) {
                        client.close();
                        runOnUiThread(() -> {
                            connectionStatus.setText("●   Ошибка подключения");
                            connectionStatus.setTextColor(0xffff8f8f);
                            remoteDiagnosticView.setText("Ошибка подключения: " + e.getClass().getSimpleName()
                                    + ": " + e.getMessage() + "\n\n" + client.getDiagnosticReport());
                            connect.setText("Повторить подключение");
                            connect.setEnabled(true);
                        });
                    }
                }, "Marfa-AndroidTVRemote-Connect").start();
            } catch (Exception e) {
                connectionStatus.setText("●   Ошибка подключения");
                connectionStatus.setTextColor(0xffff8f8f);
                remoteDiagnosticView.setText("Ошибка: " + e.getClass().getSimpleName()
                        + ": " + e.getMessage() + "\n\n"
                        + (remoteControl == null ? "Клиент не создан" : remoteControl.getDiagnosticReport()));
                connect.setText("Повторить подключение");
                connect.setEnabled(true);
            }
        });
        LinearLayout.LayoutParams connectLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        connectLp.bottomMargin = dp(18);
        remotePanel.addView(connect, connectLp);

        addRemoteSectionTitle(remotePanel, "НАВИГАЦИЯ", "Управление телевизором");
        addRemoteRow(remotePanel,
                new String[]{"⏻", "Назад", "Домой"},
                new int[]{AndroidTvRemoteControl.KEY_POWER, AndroidTvRemoteControl.KEY_BACK,
                        AndroidTvRemoteControl.KEY_HOME});
        addRemoteDpad(remotePanel);

        addRemoteSectionTitle(remotePanel, "БЫСТРЫЙ ДОСТУП", "Громкость и каналы");
        addRemoteRow(remotePanel,
                new String[]{"−  Громкость", "Без звука", "Громкость  +"},
                new int[]{AndroidTvRemoteControl.KEY_VOLUME_DOWN, AndroidTvRemoteControl.KEY_MUTE,
                        AndroidTvRemoteControl.KEY_VOLUME_UP});
        addRemoteRow(remotePanel,
                new String[]{"Канал −", "ТВ", "Канал +"},
                new int[]{AndroidTvRemoteControl.KEY_CHANNEL_DOWN, AndroidTvRemoteControl.KEY_TV,
                        AndroidTvRemoteControl.KEY_CHANNEL_UP});

        final LinearLayout extraControls = new LinearLayout(this);
        extraControls.setOrientation(LinearLayout.VERTICAL);
        extraControls.setVisibility(View.GONE);
        Button moreButton = createRemoteButton("Все кнопки пульта   ↓", false);
        moreButton.setOnClickListener(v -> {
            boolean show = extraControls.getVisibility() != View.VISIBLE;
            extraControls.setVisibility(show ? View.VISIBLE : View.GONE);
            moreButton.setText(show ? "Скрыть дополнительные кнопки   ↑" : "Все кнопки пульта   ↓");
        });
        LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46));
        moreLp.topMargin = dp(8);
        moreLp.bottomMargin = dp(8);
        remotePanel.addView(moreButton, moreLp);

        addRemoteRow(extraControls,
                new String[]{"Вход", "Настройки", "Меню"},
                new int[]{AndroidTvRemoteControl.KEY_TV_INPUT, AndroidTvRemoteControl.KEY_SETTINGS,
                        AndroidTvRemoteControl.KEY_MENU});
        addRemoteRow(extraControls,
                new String[]{"Гид", "Инфо", "Все приложения"},
                new int[]{AndroidTvRemoteControl.KEY_GUIDE, AndroidTvRemoteControl.KEY_INFO,
                        AndroidTvRemoteControl.KEY_ALL_APPS});
        addRemoteRow(extraControls,
                new String[]{"Телетекст", "Субтитры", "Питание ТВ"},
                new int[]{AndroidTvRemoteControl.KEY_TELETEXT, AndroidTvRemoteControl.KEY_CAPTIONS,
                        AndroidTvRemoteControl.KEY_TV_POWER});
        addRemoteRow(extraControls,
                new String[]{"DVR", "Радио", "Поиск"},
                new int[]{AndroidTvRemoteControl.KEY_DVR, AndroidTvRemoteControl.KEY_RADIO, 84});
        addRemoteRow(extraControls,
                new String[]{"Предыдущий", "⏪", "▶", "⏸", "⏩", "Следующий", "Стоп"},
                new int[]{AndroidTvRemoteControl.KEY_MEDIA_PREVIOUS,
                        AndroidTvRemoteControl.KEY_MEDIA_REWIND, AndroidTvRemoteControl.KEY_MEDIA_PLAY,
                        AndroidTvRemoteControl.KEY_MEDIA_PAUSE, AndroidTvRemoteControl.KEY_MEDIA_FAST_FORWARD,
                        AndroidTvRemoteControl.KEY_MEDIA_NEXT, AndroidTvRemoteControl.KEY_MEDIA_STOP});
        addRemoteRow(extraControls,
                new String[]{"Красная", "Зелёная", "Жёлтая", "Синяя"},
                new int[]{AndroidTvRemoteControl.KEY_PROG_RED, AndroidTvRemoteControl.KEY_PROG_GREEN,
                        AndroidTvRemoteControl.KEY_PROG_YELLOW, AndroidTvRemoteControl.KEY_PROG_BLUE});
        addRemoteRow(extraControls, new String[]{"1", "2", "3"},
                new int[]{AndroidTvRemoteControl.KEY_1, AndroidTvRemoteControl.KEY_2, AndroidTvRemoteControl.KEY_3});
        addRemoteRow(extraControls, new String[]{"4", "5", "6"},
                new int[]{AndroidTvRemoteControl.KEY_4, AndroidTvRemoteControl.KEY_5, AndroidTvRemoteControl.KEY_6});
        addRemoteRow(extraControls, new String[]{"7", "8", "9"},
                new int[]{AndroidTvRemoteControl.KEY_7, AndroidTvRemoteControl.KEY_8, AndroidTvRemoteControl.KEY_9});
        addRemoteRow(extraControls, new String[]{"", "0", ""},
                new int[]{0, AndroidTvRemoteControl.KEY_0, 0});
        remotePanel.addView(extraControls);

        final LinearLayout diagnostics = new LinearLayout(this);
        diagnostics.setOrientation(LinearLayout.VERTICAL);
        diagnostics.setVisibility(View.GONE);
        diagnostics.addView(remoteDiagnosticView);
        addCopyButton(diagnostics, remoteDiagnosticView, "Копировать отчёт подключения");
        Button diagnosticsToggle = createRemoteButton("Диагностика подключения   +", false);
        diagnosticsToggle.setOnClickListener(v -> {
            boolean show = diagnostics.getVisibility() != View.VISIBLE;
            diagnostics.setVisibility(show ? View.VISIBLE : View.GONE);
            diagnosticsToggle.setText(show ? "Скрыть диагностику   −" : "Диагностика подключения   +");
        });
        LinearLayout.LayoutParams diagnosticLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        diagnosticLp.topMargin = dp(6);
        remotePanel.addView(diagnosticsToggle, diagnosticLp);
        remotePanel.addView(diagnostics);

        LinearLayout.LayoutParams panelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        panelLp.topMargin = dp(14);
        resultsContainer.addView(remotePanel, panelLp);
    }

    private boolean isTclSavedTv(SelectedTvStore.SavedTv tv) {
        if (tv == null) return false;
        String metadata = ((tv.name == null ? "" : tv.name) + " "
                + (tv.manufacturer == null ? "" : tv.manufacturer) + " "
                + (tv.model == null ? "" : tv.model)).toLowerCase(java.util.Locale.US);
        return metadata.contains("tcl") || metadata.contains("beyondtv")
                || metadata.contains("r851t02") || metadata.contains("592143970");
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void addRemoteSectionTitle(LinearLayout parent, String title, String subtitle) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(2), dp(7), dp(2), dp(5));
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(11);
        label.setLetterSpacing(0.12f);
        label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setTextColor(0xff75e0d0);
        block.addView(label);
        TextView hint = new TextView(this);
        hint.setText(subtitle);
        hint.setTextSize(12);
        hint.setTextColor(0xff8b98a8);
        block.addView(hint);
        parent.addView(block);
    }

    private Button createRemoteButton(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(primary ? 15 : 12);
        button.setTypeface(null, primary ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        button.setTextColor(primary ? 0xff10232a : 0xffe6edf5);
        button.setMinHeight(dp(44));
        button.setPadding(dp(8), dp(5), dp(8), dp(5));
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(primary ? 0xff75e0d0 : 0xff263647);
        bg.setCornerRadius(dp(primary ? 15 : 13));
        if (!primary) bg.setStroke(dp(1), 0xff35495d);
        button.setBackground(bg);
        if (Build.VERSION.SDK_INT >= 21) button.setElevation(dp(primary ? 2 : 1));
        return button;
    }

    private void addRemoteDpad(LinearLayout parent) {
        String[][] labels = new String[][]{
                {"", "▲", ""},
                {"◀", "OK", "▶"},
                {"", "▼", ""}
        };
        int[][] keys = new int[][]{
                {0, AndroidTvRemoteControl.KEY_UP, 0},
                {AndroidTvRemoteControl.KEY_LEFT, AndroidTvRemoteControl.KEY_OK,
                        AndroidTvRemoteControl.KEY_RIGHT},
                {0, AndroidTvRemoteControl.KEY_DOWN, 0}
        };
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final int key = keys[r][c];
                String label = labels[r][c];
                if (label.length() == 0) {
                    View spacer = new View(this);
                    LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(dp(62), dp(58));
                    spacerLp.setMargins(dp(4), dp(3), dp(4), dp(3));
                    row.addView(spacer, spacerLp);
                    continue;
                }
                Button button = createRemoteButton(label, "OK".equals(label));
                button.setTextSize("OK".equals(label) ? 16 : 20);
                button.setGravity(android.view.Gravity.CENTER);
                android.graphics.drawable.GradientDrawable circle =
                        new android.graphics.drawable.GradientDrawable();
                circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                circle.setColor("OK".equals(label) ? 0xff75e0d0 : 0xff263647);
                circle.setStroke(dp(1), "OK".equals(label) ? 0xff75e0d0 : 0xff40556a);
                button.setBackground(circle);
                button.setTextColor("OK".equals(label) ? 0xff10232a : 0xfff4f7fb);
                button.setOnClickListener(v -> sendRemoteKey(key));
                LinearLayout.LayoutParams buttonLp = new LinearLayout.LayoutParams(dp(62), dp(58));
                buttonLp.setMargins(dp(4), dp(3), dp(4), dp(3));
                row.addView(button, buttonLp);
            }
            parent.addView(row);
        }
    }

    private void addRemoteRow(LinearLayout parent, String[] labels, int[] keys) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER);
        for (int i = 0; i < labels.length; i++) {
            final int key = keys[i];
            String label = labels[i];
            Button button = createRemoteButton(label == null ? "" : label, "OK".equals(label));
            button.setTextSize("OK".equals(label) ? 17 : (labels.length > 4 ? 10 : 12));
            if (label == null || label.length() == 0) {
                button.setVisibility(View.INVISIBLE);
                button.setEnabled(false);
            } else {
                button.setOnClickListener(v -> sendRemoteKey(key));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(labels.length == 3 ? 48 : 44), 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(button, lp);
        }
        parent.addView(row);
    }

    private void sendRemoteAppLink(final String appLink) {
        final AndroidTvRemoteControl client = remoteControl;
        if (client == null || !client.isConnected()) {
            if (remoteDiagnosticView != null) remoteDiagnosticView.setText(client == null
                    ? "APP_LINK не отправлен: объект пульта отсутствует."
                    : client.getDiagnosticReport() + "\nAPP_LINK не отправлен: соединение не активно.");
            Toast.makeText(this, "Сначала подключите пульт к телевизору", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            remoteCommandExecutor.execute(new Runnable() {
                @Override public void run() {
                    try {
                        client.sendAppLink(appLink);
                        runOnUiThread(() -> {
                            if (remoteDiagnosticView != null) remoteDiagnosticView.setText(client.getDiagnosticReport());
                            scheduleRemoteDiagnosticRefresh(client);
                            Toast.makeText(MainActivity.this,
                                "Команда APP_LINK записана. Запуск приложения телевизором пока не подтверждён.",
                                Toast.LENGTH_LONG).show();
                        });
                    } catch (final Exception e) {
                        final String detail = e.getClass().getSimpleName()
                                + (e.getMessage() == null ? "" : ": " + e.getMessage());
                        runOnUiThread(() -> {
                            if (remoteDiagnosticView != null) remoteDiagnosticView.setText(
                                    "Ошибка отправки APP_LINK: " + detail + "\n\n" + client.getDiagnosticReport());
                            Toast.makeText(MainActivity.this,
                                    "Не удалось отправить запуск приложения: " + detail,
                                    Toast.LENGTH_LONG).show();
                        });
                    }
                }
            });
        } catch (RuntimeException e) {
            Toast.makeText(this, "Очередь команд недоступна: " + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void scheduleRemoteDiagnosticRefresh(final AndroidTvRemoteControl client) {
        final long[] delays = new long[]{400L, 1200L, 3000L, 7000L};
        for (long delay : delays) {
            handler.postDelayed(() -> {
                if (remoteControl == client && remoteDiagnosticView != null) {
                    remoteDiagnosticView.setText(client.getDiagnosticReport());
                }
            }, delay);
        }
    }

    private String clientDiagnosticReport() {
        return remoteControl == null ? "Клиент Android TV Remote не создан."
                : remoteControl.getDiagnosticReport();
    }

    private void sendRemoteKey(int keyCode) {
        final AndroidTvRemoteControl client = remoteControl;
        if (client == null || !client.isConnected()) {
            Toast.makeText(this, "Сначала подключите пульт к телевизору", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            remoteCommandExecutor.execute(new Runnable() {
                @Override public void run() {
                    try {
                        client.sendKey(keyCode);
                    } catch (final Exception e) {
                        final String detail = e.getClass().getSimpleName()
                                + (e.getMessage() == null ? "" : ": " + e.getMessage());
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MainActivity.this,
                                        "Не удалось отправить команду: " + detail,
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }
            });
        } catch (RuntimeException e) {
            Toast.makeText(this, "Очередь команд недоступна: " + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void showSavedSelection() {
        SelectedTvStore.SavedTv saved = new SelectedTvStore(this).load();
        if (saved != null && !scanActive) {
            statusText.setText("Выбран телевизор: " +
                    (saved.name == null ? "Устройство" : saved.name) +
                    (saved.ip == null ? "" : " (" + saved.ip + ")"));
        }
    }

    private String join(java.util.Set<String> values) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(", ");
            out.append(value);
        }
        return out.toString();
    }

    private void registerNetworkMonitor() {
        if (networkReceiver != null) return;
        networkReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (scanActive && !isWifiConnected()) finishScan("Wi-Fi отключился");
            }
        };
        IntentFilter filter = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        registerReceiver(networkReceiver, filter);
    }

    private void unregisterNetworkMonitor() {
        if (networkReceiver != null) {
            try { unregisterReceiver(networkReceiver); } catch (IllegalArgumentException ignored) { }
            networkReceiver = null;
        }
    }

    private void acquireMulticastLock() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                multicastLock = wifi.createMulticastLock("MarfaTvDiscovery");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
            }
        } catch (Exception e) { releaseMulticastLock(); }
    }

    private void releaseMulticastLock() {
        if (multicastLock != null) {
            try { if (multicastLock.isHeld()) multicastLock.release(); }
            catch (RuntimeException ignored) { }
            multicastLock = null;
        }
    }

    private boolean isWifiConnected() {
        ConnectivityManager connectivity = (ConnectivityManager)
                getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity == null) return false;
        NetworkInfo active = connectivity.getActiveNetworkInfo();
        if (active == null || !active.isConnected()
                || active.getType() != ConnectivityManager.TYPE_WIFI) return false;
        WifiManager wifi = (WifiManager) getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        return wifi != null && wifi.isWifiEnabled();
    }

    @Override public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCAL_NETWORK) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) beginUserRequestedScan();
            else renderState(ScanState.PERMISSION_REQUIRED);
        }
    }

    private void renderState(ScanState newState) {
        state = newState;
        statusText.setText(ScanPresentation.labelFor(state));
        scanButton.setText(state == ScanState.SCANNING
                ? R.string.cancel_search : R.string.find_tv);
        scanButton.setEnabled(ScanPresentation.isScanButtonEnabled(state));
        progressBar.setVisibility(ScanPresentation.isProgressVisible(state)
                ? View.VISIBLE : View.GONE);
        if (state == ScanState.SCANNING) scanButton.setEnabled(true);
    }

    @Override protected void onStop() {
        if (scanActive) finishScan("Поиск остановлен при уходе с экрана");
        super.onStop();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(scanTimeout);
        if (scanActive) {
            scanActive = false;
            if (ssdp != null) ssdp.cancel();
            if (nsd != null) nsd.stop();
        }
        unregisterNetworkMonitor();
        releaseMulticastLock();
        remoteCommandExecutor.shutdownNow();
        if (remoteControl != null) { remoteControl.close(); remoteControl = null; }
        super.onDestroy();
    }
}
