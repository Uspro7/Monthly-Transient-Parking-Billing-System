package com.parking.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 月卡（含季卡、年卡）实体类。
 */
public class MonthlyCard {
    private int id;
    private String cardNo, plateNumber, vehicleType = "CAR", ownerName, phone, boundSpaceCode, remark = "";
    private PlateType plateType = PlateType.BLUE;
    private CardType cardType = CardType.MONTHLY;
    private LocalDate startDate, endDate;
    private BigDecimal totalPaid = BigDecimal.ZERO;
    private CardStatus status = CardStatus.ACTIVE;
    private LocalDateTime createdAt = LocalDateTime.now();

    public CardStatus computeEffectiveStatus(LocalDate today) {
        if (status == CardStatus.SUSPENDED) return CardStatus.SUSPENDED;
        if (endDate == null || today.isAfter(endDate)) return CardStatus.EXPIRED;
        return ChronoUnit.DAYS.between(today, endDate) <= 7 ? CardStatus.EXPIRING_SOON : CardStatus.ACTIVE;
    }

    public boolean isValidOn(LocalDate date) {
        return status != CardStatus.SUSPENDED && startDate != null && endDate != null && date != null
                && !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public long getRemainingDays(LocalDate today) {
        return (endDate == null || today == null) ? 0 : ChronoUnit.DAYS.between(today, endDate);
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getCardNo() { return cardNo; }
    public void setCardNo(String cardNo) { this.cardNo = cardNo; }
    public String getPlateNumber() { return plateNumber; }
    public void setPlateNumber(String p) { this.plateNumber = p == null ? "" : p.trim().toUpperCase(); }
    public PlateType getPlateType() { return plateType; }
    public void setPlateType(PlateType plateType) { this.plateType = plateType; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) { this.ownerName = ownerName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getBoundSpaceCode() { return boundSpaceCode; }
    public void setBoundSpaceCode(String boundSpaceCode) { this.boundSpaceCode = boundSpaceCode; }
    public CardType getCardType() { return cardType; }
    public void setCardType(CardType cardType) { this.cardType = cardType; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getTotalPaid() { return totalPaid; }
    public void setTotalPaid(BigDecimal v) { this.totalPaid = v == null ? BigDecimal.ZERO : v; }
    public CardStatus getStatus() { return status; }
    public void setStatus(CardStatus status) { this.status = status; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
