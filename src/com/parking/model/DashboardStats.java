package com.parking.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运营总览与统计报表聚合对象。
 */
public class DashboardStats {
    public int totalSpaces, occupiedSpaces, freeSpaces, reservedSpaces, maintenanceSpaces;
    public int inParkVehicles, todayEntries, todayExits, todayCardExits;
    public BigDecimal todayRevenue = BigDecimal.ZERO, monthRevenue = BigDecimal.ZERO, totalCardRevenue = BigDecimal.ZERO;
    public int activeCards, expiringCards, expiredCards;
    public double avgDurationMinutes;
    public Map<LocalDate, BigDecimal> dailyRevenue = new LinkedHashMap<>();
    public Map<String, BigDecimal> revenueByVehicleType = new LinkedHashMap<>();
    public Map<String, BigDecimal> revenueByPaymentMethod = new LinkedHashMap<>();
    public Map<Integer, Integer> entryCountByHour = new LinkedHashMap<>();
    public Map<String, Integer> spaceCountByZone = new LinkedHashMap<>();
    public Map<String, Integer> occupiedCountByZone = new LinkedHashMap<>();

    public double getOccupancyRate() {
        int usable = totalSpaces - maintenanceSpaces;
        return usable <= 0 ? 0 : Math.min(100.0, occupiedSpaces * 100.0 / usable);
    }
}
