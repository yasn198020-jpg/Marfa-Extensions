package ru.yasn198020.marfatv.discovery;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.LinkedHashMap;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NsdDiscovery {
    public interface Listener {
        void onService(String name, String type, InetAddress address, int port, Map<String,String> attributes);
        void onError(String message);
    }
    private final NsdManager manager;
    private final List<NsdManager.DiscoveryListener> active = new ArrayList<>();
    private final Queue<NsdServiceInfo> resolveQueue = new ArrayDeque<>();
    private final Set<String> seenServices = new HashSet<>();
    private final AtomicBoolean stopped = new AtomicBoolean(true);
    private Listener callback;
    private boolean resolving;

    public NsdDiscovery(Context context) {
        manager = (NsdManager) context.getApplicationContext().getSystemService(Context.NSD_SERVICE);
    }

    public synchronized void start(final Listener listener) {
        stop();
        callback = listener;
        stopped.set(false);
        if (manager == null) { listener.onError("mDNS недоступен на этом устройстве"); return; }
        for (final String type : ServiceTypeRegistry.getTypes()) {
            final NsdManager.DiscoveryListener discoveryListener = new NsdManager.DiscoveryListener() {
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
                    synchronized (NsdDiscovery.this) {
                        String identity = service.getServiceName() + "|" + service.getServiceType();
                        if (seenServices.add(identity)) resolveQueue.add(service);
                        resolveNext();
                    }
                }
                @Override public void onServiceLost(NsdServiceInfo service) { }
            };
            active.add(discoveryListener);
            try { manager.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,discoveryListener); }
            catch (Exception e) { active.remove(discoveryListener); }
        }
    }

    private synchronized void resolveNext() {
        if (stopped.get() || resolving || resolveQueue.isEmpty() || manager == null) return;
        final NsdServiceInfo next = resolveQueue.poll();
        resolving = true;
        try {
            manager.resolveService(next,new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo info,int errorCode) {
                    synchronized (NsdDiscovery.this) {
                        resolving = false;
                        resolveNext();
                    }
                }
                @Override public void onServiceResolved(NsdServiceInfo info) {
                    synchronized (NsdDiscovery.this) {
                        resolving = false;
                        if (!stopped.get() && callback != null) {
                            Map<String,String> attributes=new LinkedHashMap<>();
                            if(info.getAttributes()!=null) for(Map.Entry<String,byte[]> entry:info.getAttributes().entrySet()) if(entry.getValue()!=null) attributes.put(entry.getKey(),new String(entry.getValue(),StandardCharsets.UTF_8));
                            callback.onService(info.getServiceName(),info.getServiceType(),
                                    info.getHost(),info.getPort(),attributes);
                        }
                        resolveNext();
                    }
                }
            });
        } catch (Exception e) {
            resolving = false;
            resolveNext();
        }
    }

    public synchronized void stop() {
        stopped.set(true);
        resolveQueue.clear();
        seenServices.clear();
        resolving = false;
        if (manager != null) {
            for (NsdManager.DiscoveryListener listener : new ArrayList<>(active)) {
                try { manager.stopServiceDiscovery(listener); } catch (Exception ignored) { }
            }
        }
        active.clear();
        callback = null;
    }
}
