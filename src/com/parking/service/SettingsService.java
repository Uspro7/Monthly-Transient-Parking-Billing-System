package com.parking.service;

import com.parking.model.AuditLog;
import com.parking.repository.AuditLogRepository;
import com.parking.repository.DatabaseManager;
import com.parking.repository.SettingsRepository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 系统配置与运维服务（车场名称、摄像头模式、OCR 引擎、备份与重置）。
 */
public class SettingsService {

    private final SettingsRepository settingsRepo;
    private final AuditLogRepository logRepo;
    private final DatabaseManager dbManager;

    public SettingsService(SettingsRepository settingsRepo,
                           AuditLogRepository logRepo,
                           DatabaseManager dbManager) {
        this.settingsRepo = settingsRepo;
        this.logRepo = logRepo;
        this.dbManager = dbManager;
    }

    public String get(String key, String defaultValue) {
        return settingsRepo.get(key, defaultValue);
    }

    public Map<String, String> getAll() {
        return settingsRepo.findAll();
    }

    public void set(String key, String value) {
        settingsRepo.set(key, value);
    }

    public void saveBatch(Map<String, String> values) {
        for (Map.Entry<String, String> e : values.entrySet()) {
            settingsRepo.set(e.getKey(), e.getValue());
        }
        logRepo.insert(new AuditLog("SYSTEM", "更新系统设置", "配置中心", "已保存 " + values.size() + " 项系统参数"));
    }

    public List<AuditLog> getRecentLogs(int limit) {
        return logRepo.findRecent(limit);
    }

    public void backupDatabase(Path targetPath) throws IOException {
        dbManager.backupTo(targetPath);
        logRepo.insert(new AuditLog("SYSTEM", "备份数据库", targetPath.getFileName().toString(),
                "已导出 SQLite 备份至：" + targetPath));
    }

    public void clearAllBusinessData() {
        dbManager.clearAllBusinessData();
    }

    public Path getDatabasePath() {
        return dbManager.getDbPath();
    }
}
