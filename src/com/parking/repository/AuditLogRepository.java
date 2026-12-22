package com.parking.repository;

import com.parking.model.AuditLog;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 操作审计日志仓库（DAO）。
 */
public class AuditLogRepository {
    private final DatabaseManager db;
    public AuditLogRepository(DatabaseManager db) { this.db = db; }

    public void insert(AuditLog log) {
        db.update("INSERT INTO audit_logs (created_at, category, action, target, detail) VALUES (?, ?, ?, ?, ?)",
                log.getCreatedAt().format(DatabaseManager.DT_FMT), log.getCategory(), log.getAction(),
                log.getTarget() == null ? "" : log.getTarget(), log.getDetail() == null ? "" : log.getDetail());
    }

    public List<AuditLog> findRecent(int limit) {
        return db.query("SELECT * FROM audit_logs ORDER BY id DESC LIMIT ?", rs -> {
            AuditLog log = new AuditLog();
            log.setId(rs.getInt("id"));
            log.setCreatedAt(LocalDateTime.parse(rs.getString("created_at"), DatabaseManager.DT_FMT));
            log.setCategory(rs.getString("category"));
            log.setAction(rs.getString("action"));
            log.setTarget(rs.getString("target"));
            log.setDetail(rs.getString("detail"));
            return log;
        }, limit);
    }
}
