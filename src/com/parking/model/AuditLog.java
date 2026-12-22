package com.parking.model;

import java.time.LocalDateTime;

/**
 * 系统操作审计日志实体。
 */
public class AuditLog {
    private int id;
    private LocalDateTime createdAt = LocalDateTime.now();
    private String category, action, target, detail;

    public AuditLog() {}

    public AuditLog(String category, String action, String target, String detail) {
        this.category = category; this.action = action; this.target = target; this.detail = detail;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
}
