package com.parking.model;

import java.math.BigDecimal;

/**
 * 月卡套餐类型枚举（支持月卡、季卡、年卡扩展）。
 */
public enum CardType {
    MONTHLY("月卡", 30, new BigDecimal("300.00")),
    QUARTERLY("季卡", 90, new BigDecimal("820.00")),
    YEARLY("年卡", 365, new BigDecimal("2980.00"));

    private final String label;
    private final int durationDays;
    private final BigDecimal suggestedFee;

    CardType(String label, int durationDays, BigDecimal suggestedFee) {
        this.label = label;
        this.durationDays = durationDays;
        this.suggestedFee = suggestedFee;
    }

    public String getLabel() {
        return label;
    }

    public int getDurationDays() {
        return durationDays;
    }

    public BigDecimal getSuggestedFee() {
        return suggestedFee;
    }

    public static CardType fromName(String name) {
        if (name == null || name.isBlank()) {
            return MONTHLY;
        }
        try {
            return CardType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return MONTHLY;
        }
    }
}
