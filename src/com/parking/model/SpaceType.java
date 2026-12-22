package com.parking.model;

/**
 * 车位类型枚举。
 */
public enum SpaceType {
    STANDARD("普通车位", "#2563EB"),
    EV_CHARGING("充电车位", "#16A34A"),
    LARGE("大型车位", "#D97706"),
    MONTHLY_RESERVED("月卡专位", "#7C3AED");

    private final String label;
    private final String accentHex;

    SpaceType(String label, String accentHex) {
        this.label = label;
        this.accentHex = accentHex;
    }

    public String getLabel() {
        return label;
    }

    public String getAccentHex() {
        return accentHex;
    }

    public static SpaceType fromName(String name) {
        if (name == null || name.isBlank()) {
            return STANDARD;
        }
        try {
            return SpaceType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return STANDARD;
        }
    }
}
