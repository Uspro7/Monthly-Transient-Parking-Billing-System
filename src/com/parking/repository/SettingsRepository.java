package com.parking.repository;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统设置键值仓库（SQLite）。
 */
public class SettingsRepository {
    private final DatabaseManager db;
    public SettingsRepository(DatabaseManager db) { this.db = db; }

    public Map<String, String> findAll() {
        Map<String, String> map = new LinkedHashMap<>();
        db.query("SELECT key, value FROM app_settings", rs -> map.put(rs.getString("key"), rs.getString("value")));
        return map;
    }

    public String get(String key, String defaultValue) {
        return db.queryOne("SELECT value FROM app_settings WHERE key = ?", rs -> rs.getString("value"), key)
                .orElse(defaultValue);
    }

    public void set(String key, String value) {
        db.update("INSERT INTO app_settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                key, value == null ? "" : value);
    }
}
