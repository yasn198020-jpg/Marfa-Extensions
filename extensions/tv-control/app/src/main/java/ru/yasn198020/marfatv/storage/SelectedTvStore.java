package ru.yasn198020.marfatv.storage;

import android.content.Context;
import android.content.SharedPreferences;
import ru.yasn198020.marfatv.discovery.DiscoveredDevice;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class SelectedTvStore {
    private static final String PREFS = "selected_tv";
    private final SharedPreferences prefs;
    public SelectedTvStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }
    public void save(DiscoveredDevice d) {
        prefs.edit().putString("key",d.key).putString("name",d.name)
                .putString("manufacturer",d.manufacturer).putString("model",d.model)
                .putString("ip",d.ipAddress).putInt("port",d.port).putString("udn",d.udn)
                .putStringSet("sources",new LinkedHashSet<>(d.sources)).apply();
    }
    public SavedTv load() {
        if (!prefs.contains("key")) return null;
        return new SavedTv(prefs.getString("key",null),prefs.getString("name",null),
                prefs.getString("manufacturer",null),prefs.getString("model",null),
                prefs.getString("ip",null),prefs.getInt("port",0),prefs.getString("udn",null),
                prefs.getStringSet("sources",Collections.<String>emptySet()));
    }
    public void clear() { prefs.edit().clear().apply(); }
    public static final class SavedTv {
        public final String key,name,manufacturer,model,ip,udn;
        public final int port; public final Set<String> sources;
        SavedTv(String key,String name,String manufacturer,String model,String ip,int port,
                String udn,Set<String> sources) {
            this.key=key;this.name=name;this.manufacturer=manufacturer;this.model=model;
            this.ip=ip;this.port=port;this.udn=udn;this.sources=new LinkedHashSet<>(sources);
        }
    }
}