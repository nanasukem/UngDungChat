package com.cocotalk.application.testutil;

import static org.junit.Assert.*;

import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class FakePreferences implements SharedPreferences, SharedPreferences.Editor {
    private final Map<String, Object> values = new HashMap<>();

    @SuppressWarnings("unchecked")
    private <V> V read(String key, V fallback) {
        return values.containsKey(key) ? (V) values.get(key) : fallback;
    }

    private FakePreferences write(String key, Object value) {
        values.put(key, value);
        return this;
    }

    @Override public Map<String, ?> getAll() { return new HashMap<>(values); }
    @Override public String getString(String key, String fallback) { return read(key, fallback); }
    @Override public Set<String> getStringSet(String key, Set<String> fallback) { return read(key, fallback); }
    @Override public int getInt(String key, int fallback) { return read(key, fallback); }
    @Override public long getLong(String key, long fallback) { return read(key, fallback); }
    @Override public float getFloat(String key, float fallback) { return read(key, fallback); }
    @Override public boolean getBoolean(String key, boolean fallback) { return read(key, fallback); }
    @Override public boolean contains(String key) { return values.containsKey(key); }
    @Override public SharedPreferences.Editor edit() { return this; }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { }

    @Override public SharedPreferences.Editor putString(String key, String value) { return write(key, value); }
    @Override public SharedPreferences.Editor putStringSet(String key, Set<String> value) { return write(key, new HashSet<>(value)); }
    @Override public SharedPreferences.Editor putInt(String key, int value) { return write(key, value); }
    @Override public SharedPreferences.Editor putLong(String key, long value) { return write(key, value); }
    @Override public SharedPreferences.Editor putFloat(String key, float value) { return write(key, value); }
    @Override public SharedPreferences.Editor putBoolean(String key, boolean value) { return write(key, value); }
    @Override public SharedPreferences.Editor remove(String key) { values.remove(key); return this; }
    @Override public SharedPreferences.Editor clear() { values.clear(); return this; }
    @Override public boolean commit() { return true; }
    @Override public void apply() { }
}
