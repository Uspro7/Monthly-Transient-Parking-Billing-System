package com.parking.model;

import java.math.BigDecimal;

/**
 * 计费规则配置实体，支持按车型分别配置并持久化到 SQLite。
 */
public class BillingRule {
    private int id, freeMinutes;
    private String vehicleType, ruleName, description = "";
    private BigDecimal firstHourFee = new BigDecimal("5.00");
    private BigDecimal extraHourFee = new BigDecimal("3.00");
    private BigDecimal dailyCap = new BigDecimal("40.00");
    private BigDecimal discountRate = BigDecimal.ONE;
    private boolean enabled = true;

    public BillingRule() {}

    public BillingRule(String vehicleType, String ruleName, int freeMinutes,
                       BigDecimal firstHourFee, BigDecimal extraHourFee,
                       BigDecimal dailyCap, BigDecimal discountRate, String description) {
        this.vehicleType = vehicleType; this.ruleName = ruleName; this.freeMinutes = freeMinutes;
        this.firstHourFee = firstHourFee; this.extraHourFee = extraHourFee;
        this.dailyCap = dailyCap; this.discountRate = discountRate; this.description = description;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }
    public int getFreeMinutes() { return freeMinutes; }
    public void setFreeMinutes(int freeMinutes) { this.freeMinutes = freeMinutes; }
    public BigDecimal getFirstHourFee() { return firstHourFee; }
    public void setFirstHourFee(BigDecimal firstHourFee) { this.firstHourFee = firstHourFee; }
    public BigDecimal getExtraHourFee() { return extraHourFee; }
    public void setExtraHourFee(BigDecimal extraHourFee) { this.extraHourFee = extraHourFee; }
    public BigDecimal getDailyCap() { return dailyCap; }
    public void setDailyCap(BigDecimal dailyCap) { this.dailyCap = dailyCap; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public void setDiscountRate(BigDecimal discountRate) { this.discountRate = discountRate; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
