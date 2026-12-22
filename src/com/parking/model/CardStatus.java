package com.parking.model;

/**
 * 月卡状态枚举。
 */
public enum CardStatus {
    ACTIVE("正常生效", "#10B981", "#ECFDF5"),
    EXPIRING_SOON("即将到期", "#F59E0B", "#FFFBEB"),
    EXPIRED("已过期", "#EF4444", "#FEF2F2"),
    SUSPENDED("已停用", "#64748B", "#F1F5F9");

    private final String label;
    private final String colorHex;
    private final String softBgHex;

    CardStatus(String label, String colorHex, String softBgHex) {
        this.label = label;
        this.colorHex = colorHex;
        this.softBgHex = softBgHex;
    }

    public String getLabel() {
        return label;
    }

    public String getColorHex() {
        return colorHex;
    }

    public String getSoftBgHex() {
        return softBgHex;
    }

    public static CardStatus fromName(String name) {
        if (name == null || name.isBlank()) {
            return ACTIVE;
        }
        try {
            return CardStatus.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ACTIVE;
        }
    }
}
