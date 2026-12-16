package ru.yasn198020.marfatv;

import android.app.Activity;
import android.content.Context;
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
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import ru.yasn198020.marfatv.discovery.DeviceDescription;
import ru.yasn198020.marfatv.discovery.DiscoveredDevice;
import ru.yasn198020.marfatv.discovery.DiscoveryCoordinator;
import ru.yasn198020.marfatv.discovery.NsdDiscovery;
import ru.yasn198020.marfatv.discovery.SsdpDiscovery;
import ru.yasn198020.marfatv.storage.SelectedTvStore;
import java.util.List;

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
                    java.net.InetAddress address, int port) {
                if (!scanActive) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!scanActive) return;
                        coordinator.addNsd(name, type, address, port);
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
            details.setText(info.toString());
            details.setTextSize(14);
            details.setTextColor(0xff536273);
            card.addView(details);

            Button choose = new Button(this);
            choose.setText("Выбрать этот телевизор");
            choose.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    new SelectedTvStore(MainActivity.this).save(device);
                    Toast.makeText(MainActivity.this, "Телевизор сохранён", Toast.LENGTH_SHORT).show();
                    showSavedSelection();
                }
            });
            card.addView(choose);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 12;
            resultsContainer.addView(card, lp);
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
        super.onDestroy();
    }
}
