package com.parking.service;

import com.parking.model.CardStatus;
import com.parking.model.DashboardStats;
import com.parking.model.MonthlyCard;
import com.parking.model.ParkingRecord;
import com.parking.model.ParkingSpace;
import com.parking.model.PaymentMethod;
import com.parking.model.RecordStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 数据统计与报表聚合服务。
 */
public class StatisticsService {

    private final ParkingService parkingService;
    private final MonthlyCardService cardService;

    public StatisticsService(ParkingService parkingService, MonthlyCardService cardService) {
        this.parkingService = parkingService;
        this.cardService = cardService;
    }

    public DashboardStats computeStats(int trendDays) {
        DashboardStats st = new DashboardStats();
        LocalDate today = LocalDate.now();
        int days = Math.max(7, trendDays);

        // 初始化趋势日期轴
        for (int i = days - 1; i >= 0; i--) {
            st.dailyRevenue.put(today.minusDays(i), BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }
        // 初始化 24 小时入场流量桶（6:00 ~ 23:00）
        for (int h = 6; h <= 23; h++) {
            st.entryCountByHour.put(h, 0);
        }

        // 1. 车位统计
        List<ParkingSpace> spaces = parkingService.getAllSpaces();
        st.totalSpaces = spaces.size();
        for (ParkingSpace s : spaces) {
            st.spaceCountByZone.merge(s.getZone(), 1, Integer::sum);
            switch (s.getStatus()) {
                case OCCUPIED -> {
                    st.occupiedSpaces++;
                    st.occupiedCountByZone.merge(s.getZone(), 1, Integer::sum);
                }
                case FREE -> st.freeSpaces++;
                case RESERVED -> st.reservedSpaces++;
                case MAINTENANCE -> st.maintenanceSpaces++;
            }
        }

        // 2. 月卡统计
        List<MonthlyCard> cards = cardService.getAllCards();
        for (MonthlyCard c : cards) {
            CardStatus status = c.computeEffectiveStatus(today);
            if (status == CardStatus.ACTIVE) st.activeCards++;
            else if (status == CardStatus.EXPIRING_SOON) {
                st.activeCards++;
                st.expiringCards++;
            } else if (status == CardStatus.EXPIRED) st.expiredCards++;
            st.totalCardRevenue = st.totalCardRevenue.add(c.getTotalPaid());
        }

        // 3. 停车记录与营收统计
        List<ParkingRecord> records = parkingService.getAllRecords();
        long totalDuration = 0;
        int completedCount = 0;
        LocalDate monthStart = today.withDayOfMonth(1);

        st.revenueByVehicleType.put("小型汽车", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        st.revenueByVehicleType.put("新能源车", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        st.revenueByVehicleType.put("大型货车", BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

        for (ParkingRecord r : records) {
            if (r.getStatus() == RecordStatus.CANCELLED) continue;

            if (r.getStatus() == RecordStatus.IN_PARK) {
                st.inParkVehicles++;
            }
            if (r.getEntryTime().toLocalDate().equals(today)) {
                st.todayEntries++;
            }
            int hour = r.getEntryTime().getHour();
            if (hour >= 6 && hour <= 23) {
                st.entryCountByHour.merge(hour, 1, Integer::sum);
            }

            if (r.getStatus() == RecordStatus.COMPLETED && r.getExitTime() != null) {
                completedCount++;
                totalDuration += r.getDurationMinutes();
                LocalDate exitDay = r.getExitTime().toLocalDate();
                BigDecimal fee = r.getFinalFee();

                if (exitDay.equals(today)) {
                    st.todayExits++;
                    st.todayRevenue = st.todayRevenue.add(fee);
                    if (r.isMonthlyCardUsed()) st.todayCardExits++;
                }
                if (!exitDay.isBefore(monthStart)) {
                    st.monthRevenue = st.monthRevenue.add(fee);
                }
                if (st.dailyRevenue.containsKey(exitDay)) {
                    st.dailyRevenue.merge(exitDay, fee, BigDecimal::add);
                }

                String vLabel = r.getVehicleTypeLabel();
                st.revenueByVehicleType.merge(vLabel, fee, BigDecimal::add);

                if (fee.compareTo(BigDecimal.ZERO) > 0) {
                    PaymentMethod pm = r.getPaymentMethod();
                    st.revenueByPaymentMethod.merge(pm.getLabel(), fee, BigDecimal::add);
                }
            }
        }

        if (completedCount > 0) {
            st.avgDurationMinutes = (double) totalDuration / completedCount;
        }
        st.todayRevenue = st.todayRevenue.setScale(2, RoundingMode.HALF_UP);
        st.monthRevenue = st.monthRevenue.setScale(2, RoundingMode.HALF_UP);
        st.totalCardRevenue = st.totalCardRevenue.setScale(2, RoundingMode.HALF_UP);
        // 清理 0 元支付方式键，避免饼图出现空标签
        st.revenueByPaymentMethod.entrySet().removeIf(e -> e.getValue().compareTo(BigDecimal.ZERO) <= 0);
        return st;
    }

    public List<Map.Entry<String, BigDecimal>> getTopVehicleRevenue() {
        return List.copyOf(computeStats(14).revenueByVehicleType.entrySet());
    }
}
