package com.parking.model;

/**
 * 车牌颜色/制式枚举，对应中国机动车常见号牌类型。
 */
public enum PlateType {
    BLUE("蓝牌", "小型燃油车", "#1D4ED8", "#FFFFFF"),
    GREEN("绿牌", "新能源汽车", "#16A34A", "#0F172A"),
    YELLOW("黄牌", "大型客/货车", "#EAB308", "#111827"),
    UNKNOWN("未知", "待确认", "#64748B", "#FFFFFF");

    private final String label;
    private final String description;
    private final String bgHex;
    private final String fgHex;

    PlateType(String label, String description, String bgHex, String fgHex) {
        this.label = label;
        this.description = description;
        this.bgHex = bgHex;
        this.fgHex = fgHex;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public String getBgHex() {
        return bgHex;
    }

    public String getFgHex() {
        return fgHex;
    }

    /**
     * 根据车牌号码长度与结构推断默认车牌制式。
     */
    public static PlateType inferFromPlate(String plateNumber) {
        if (plateNumber == null) {
            return UNKNOWN;
        }
        String clean = plateNumber.trim().toUpperCase();
        if (clean.length() == 8) {
            return GREEN;
        }
        if (clean.length() == 7) {
            return BLUE;
        }
        return UNKNOWN;
    }

    public static PlateType fromName(String name) {
        if (name == null || name.isBlank()) {
            return BLUE;
        }
        try {
            return PlateType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return BLUE;
        }
    }
}
