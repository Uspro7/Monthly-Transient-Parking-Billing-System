package com.parking.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 道闸实时事件流单条日志（供双路监控首页底部实时滚动显示）。
 */
public record GateEvent(
        LocalDateTime timestamp,
        String laneCode,    // IN-01 / OUT-01 / SYS
        String plate,
        String message,
        boolean warning
) {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public String formatLine() {
        String p = (plate == null || plate.isBlank()) ? "" : (" " + plate);
        return String.format("[%s] [%s]%s  %s",
                timestamp.format(FMT), laneCode, p, message);
    }
}
