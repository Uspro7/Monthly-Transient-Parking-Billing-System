package com.parking.model;

/**
 * 支付方式枚举。
 */
public enum PaymentMethod {
    MONTHLY_CARD("月卡抵扣", "#7C3AED"),
    WECHAT("微信支付", "#16A34A"),
    ALIPAY("支付宝", "#0284C7"),
    CASH("现金收费", "#D97706"),
    FREE("免费放行", "#64748B");

    private final String label;
    private final String colorHex;

    PaymentMethod(String label, String colorHex) {
        this.label = label;
        this.colorHex = colorHex;
    }

    public String getLabel() {
        return label;
    }

    public String getColorHex() {
        return colorHex;
    }

    public static PaymentMethod fromName(String name) {
        if (name == null || name.isBlank()) {
            return FREE;
        }
        try {
            return PaymentMethod.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return FREE;
        }
    }
}
