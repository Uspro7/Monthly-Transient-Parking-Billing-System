package com.parking.model;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * 计费结果明细 DTO，用于出场收银弹窗、计费试算器与小票生成。
 */
public class BillingResult {
    private final Duration duration;
    private final long durationMinutes, billableHours;
    private final BigDecimal baseFee, discountFee, finalFee;
    private final boolean monthlyCardApplied;
    private final String cardNo, strategyName, explanation;

    public BillingResult(Duration duration, long billableHours, BigDecimal baseFee,
                         BigDecimal discountFee, BigDecimal finalFee,
                         boolean monthlyCardApplied, String cardNo,
                         String strategyName, String explanation) {
        this.duration = duration;
        this.durationMinutes = Math.max(0, duration.toMinutes());
        this.billableHours = billableHours;
        this.baseFee = baseFee; this.discountFee = discountFee; this.finalFee = finalFee;
        this.monthlyCardApplied = monthlyCardApplied; this.cardNo = cardNo;
        this.strategyName = strategyName; this.explanation = explanation;
    }

    public Duration getDuration() { return duration; }
    public long getDurationMinutes() { return durationMinutes; }
    public long getBillableHours() { return billableHours; }
    public BigDecimal getBaseFee() { return baseFee; }
    public BigDecimal getDiscountFee() { return discountFee; }
    public BigDecimal getFinalFee() { return finalFee; }
    public boolean isMonthlyCardApplied() { return monthlyCardApplied; }
    public String getCardNo() { return cardNo; }
    public String getStrategyName() { return strategyName; }
    public String getExplanation() { return explanation; }
}
