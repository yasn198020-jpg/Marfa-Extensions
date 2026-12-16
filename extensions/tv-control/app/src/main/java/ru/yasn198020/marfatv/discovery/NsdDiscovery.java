package ru.yasn198020.marfatv.discovery;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NsdDiscovery {
    public interface Listener {
        void onService(String name, String type, InetAddress address, int port);
        void onError(String message);
    }
    private final NsdManager manager;
    private final List<NsdManager.DiscoveryListener> active = new ArrayList<>();
    private final AtomicBoolean stopped = new AtomicBoolean(true);
    public NsdDiscovery(Context context) {
        manager = (NsdManager) context.getApplicationContext().getSystemService(Context.NSD_SERVICE);
    }
    public synchronized void start(final Listener callback) {
        stop(); stopped.set(false);
        if (manager == null) { callback.onError("mDNS недоступен на этом устройстве"); return; }
        for (final String type : ServiceTypeRegistry.getTypes()) {
            final NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
                @Override public void onDiscoveryStarted(String serviceType) { }
                @Override public void onStartDiscoveryFailed(String serviceType,int errorCode) {
                    synchronized (NsdDiscovery.this) { active.remove(this); }
                }
                @Override public void onStopDiscoveryFailed(String serviceType,int errorCode) {
                    try { manager.stopServiceDiscovery(this); } catch (Exception ignored) { }
                }
                @Override public void onDiscoveryStopped(String serviceType) { }
                @Override public void onServiceFound(NsdServiceInfo service) {
                    if (stopped.get()) return;
                    try {
                        manager.resolveService(service,new NsdManager.ResolveListener() {
                            @Override public void onResolveFailed(NsdServiceInfo info,int errorCode) { }
                            @Override public void onServiceResolved(NsdServiceInfo info) {
                                if (!stopped.get()) callback.onService(info.getServiceName(),
                                        info.getServiceType(),info.getHost(),info.getPort());
                            }
                        });
                    } catch (Exception ignored) { }
                }
                @Override public void onServiceLost(NsdServiceInfo service) { }
            };
            active.add(listener);
            try { manager.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,listener); }
            catch (Exception e) { active.remove(listener); }
        }
    }
    public synchronized void stop() {
        stopped.set(true);
        if (manager != null) {
            for (NsdManager.DiscoveryListener listener : new ArrayList<>(active)) {
                try { manager.stopServiceDiscovery(listener); } catch (Exception ignored) { }
            }
        }
        active.clear();
    }
}