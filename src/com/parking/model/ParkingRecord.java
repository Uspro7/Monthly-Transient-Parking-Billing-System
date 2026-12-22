package com.parking.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 车辆停车记录实体（包含入场、出场、计费明细与识别信息）。
 */
public class ParkingRecord {
    private int id;
    private String recordNo, plateNumber, vehicleType = "CAR", spaceCode, cardNo;
    private String entryGate = "入口", exitGate = "", recognitionSource = "手动录入", remark = "";
    private PlateType plateType = PlateType.BLUE;
    private LocalDateTime entryTime, exitTime;
    private long durationMinutes;
    private boolean monthlyCardUsed;
    private BigDecimal baseFee = BigDecimal.ZERO, discountFee = BigDecimal.ZERO, finalFee = BigDecimal.ZERO;
    private PaymentMethod paymentMethod = PaymentMethod.FREE;
    private RecordStatus status = RecordStatus.IN_PARK;
    private double confidence;

    public Duration getElapsedDuration(LocalDateTime now) {
        if (entryTime == null) return Duration.ZERO;
        LocalDateTime end = (status == RecordStatus.COMPLETED && exitTime != null) ? exitTime : now;
        return (end == null || end.isBefore(entryTime)) ? Duration.ZERO : Duration.between(entryTime, end);
    }

    public String getFormattedDuration(LocalDateTime now) {
        return formatMinutes(status == RecordStatus.COMPLETED && durationMinutes > 0
                ? durationMinutes : getElapsedDuration(now).toMinutes());
    }

    public static String formatMinutes(long totalMin) {
        if (totalMin <= 0) return "不足1分钟";
        long days = totalMin / 1440, hours = (totalMin % 1440) / 60, mins = totalMin % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("天");
        if (hours > 0) sb.append(hours).append("小时");
        if (mins > 0 || sb.isEmpty()) sb.append(mins).append("分钟");
        return sb.toString();
    }

    public String getVehicleTypeLabel() {
        return switch (vehicleType == null ? "CAR" : vehicleType.toUpperCase()) {
            case "NEV" -> "新能源车";
            case "TRUCK" -> "大型货车";
            default -> "小型汽车";
        };
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getRecordNo() { return recordNo; }
    public void setRecordNo(String recordNo) { this.recordNo = recordNo; }
    public String getPlateNumber() { return plateNumber; }
    public void setPlateNumber(String plateNumber) { this.plateNumber = plateNumber; }
    public PlateType getPlateType() { return plateType; }
    public void setPlateType(PlateType plateType) { this.plateType = plateType; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getSpaceCode() { return spaceCode; }
    public void setSpaceCode(String spaceCode) { this.spaceCode = spaceCode; }
    public LocalDateTime getEntryTime() { return entryTime; }
    public void setEntryTime(LocalDateTime entryTime) { this.entryTime = entryTime; }
    public LocalDateTime getExitTime() { return exitTime; }
    public void setExitTime(LocalDateTime exitTime) { this.exitTime = exitTime; }
    public long getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(long durationMinutes) { this.durationMinutes = durationMinutes; }
    public boolean isMonthlyCardUsed() { return monthlyCardUsed; }
    public void setMonthlyCardUsed(boolean monthlyCardUsed) { this.monthlyCardUsed = monthlyCardUsed; }
    public String getCardNo() { return cardNo; }
    public void setCardNo(String cardNo) { this.cardNo = cardNo; }
    public BigDecimal getBaseFee() { return baseFee; }
    public void setBaseFee(BigDecimal v) { this.baseFee = v == null ? BigDecimal.ZERO : v; }
    public BigDecimal getDiscountFee() { return discountFee; }
    public void setDiscountFee(BigDecimal v) { this.discountFee = v == null ? BigDecimal.ZERO : v; }
    public BigDecimal getFinalFee() { return finalFee; }
    public void setFinalFee(BigDecimal v) { this.finalFee = v == null ? BigDecimal.ZERO : v; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public RecordStatus getStatus() { return status; }
    public void setStatus(RecordStatus status) { this.status = status; }
    public String getEntryGate() { return entryGate; }
    public void setEntryGate(String entryGate) { this.entryGate = entryGate; }
    public String getExitGate() { return exitGate; }
    public void setExitGate(String exitGate) { this.exitGate = exitGate; }
    public String getRecognitionSource() { return recognitionSource; }
    public void setRecognitionSource(String recognitionSource) { this.recognitionSource = recognitionSource; }
    public double getConfidence() { return confidence; }
    public void setConfidence(double confidence) { this.confidence = confidence; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
