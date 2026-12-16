package ru.yasn198020.marfatv;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Standalone TV Control screen. Discovery adapters are connected in subsequent
 * implementation steps; this activity deliberately does not scan automatically.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_LOCAL_NETWORK = 4107;

    private Button scanButton;
    private ProgressBar progressBar;
    private TextView statusText;
    private ScanState state = ScanState.IDLE;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        scanButton = (Button) findViewById(R.id.scan_button);
        progressBar = (ProgressBar) findViewById(R.id.scan_progress);
        statusText = (TextView) findViewById(R.id.status_text);

        scanButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                beginUserRequestedScan();
            }
        });
        renderState(ScanState.IDLE);
    }

    private void beginUserRequestedScan() {
        if (Build.VERSION.SDK_INT >= 37 &&
                checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")
                        != PackageManager.PERMISSION_GRANTED) {
            renderState(ScanState.PERMISSION_REQUIRED);
            requestPermissions(
                    new String[]{"android.permission.ACCESS_LOCAL_NETWORK"},
                    REQUEST_LOCAL_NETWORK);
            return;
        }

        if (!isWifiConnected()) {
            renderState(ScanState.NO_NETWORK);
            return;
        }

        // The real SSDP + NSD session is added in the discovery implementation.
        renderState(ScanState.IDLE);
        Toast.makeText(this, R.string.discovery_not_ready, Toast.LENGTH_LONG).show();
    }

    private boolean isWifiConnected() {
        ConnectivityManager connectivity =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity == null) return false;

        NetworkInfo active = connectivity.getActiveNetworkInfo();
        if (active == null || !active.isConnected()) return false;

        if (Build.VERSION.SDK_INT >= 23) {
            return active.getType() == ConnectivityManager.TYPE_WIFI;
        }

        WifiManager wifi = (WifiManager) getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        return wifi != null && wifi.isWifiEnabled()
                && active.getType() == ConnectivityManager.TYPE_WIFI;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCAL_NETWORK) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                renderState(ScanState.IDLE);
                beginUserRequestedScan();
            } else {
                renderState(ScanState.PERMISSION_REQUIRED);
            }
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
    }
}
