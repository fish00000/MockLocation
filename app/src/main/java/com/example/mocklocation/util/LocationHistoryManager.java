package com.example.mocklocation.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.mocklocation.model.LocationPreset;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class LocationHistoryManager {

    private static final String PREFS_NAME = "mock_location_prefs";
    private static final String KEY_PRESETS = "location_presets";
    private static final String KEY_LAST_LAT = "last_latitude";
    private static final String KEY_LAST_LNG = "last_longitude";

    private final SharedPreferences prefs;
    private final Gson gson;

    public LocationHistoryManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        gson = new Gson();
    }

    public List<LocationPreset> getPresets() {
        String json = prefs.getString(KEY_PRESETS, "[]");
        Type type = new TypeToken<List<LocationPreset>>() {}.getType();
        List<LocationPreset> list = gson.fromJson(json, type);
        return list != null ? list : new ArrayList<>();
    }

    public void savePreset(LocationPreset preset) {
        List<LocationPreset> presets = getPresets();
        presets.add(0, preset);
        if (presets.size() > 20) {
            presets = presets.subList(0, 20);
        }
        String json = gson.toJson(presets);
        prefs.edit().putString(KEY_PRESETS, json).apply();
    }

    public void removePreset(int index) {
        List<LocationPreset> presets = getPresets();
        if (index >= 0 && index < presets.size()) {
            presets.remove(index);
            String json = gson.toJson(presets);
            prefs.edit().putString(KEY_PRESETS, json).apply();
        }
    }

    public void saveLastLocation(double lat, double lng) {
        prefs.edit()
                .putFloat(KEY_LAST_LAT, (float) lat)
                .putFloat(KEY_LAST_LNG, (float) lng)
                .apply();
    }

    public float[] getLastLocation() {
        float lat = prefs.getFloat(KEY_LAST_LAT, 39.9042f);
        float lng = prefs.getFloat(KEY_LAST_LNG, 116.4074f);
        return new float[]{lat, lng};
    }
}
