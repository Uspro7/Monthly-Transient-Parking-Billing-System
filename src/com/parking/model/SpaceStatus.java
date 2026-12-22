package com.parking.model;

/**
 * 车位当前占用状态枚举。
 */
public enum SpaceStatus {
    FREE("空闲", "#10B981", "#ECFDF5"),
    OCCUPIED("占用中", "#2563EB", "#EFF6FF"),
    RESERVED("已预留", "#8B5CF6", "#F5F3FF"),
    MAINTENANCE("维护中", "#64748B", "#F1F5F9");

    private final String label;
    private final String colorHex;
    private final String softBgHex;

    SpaceStatus(String label, String colorHex, String softBgHex) {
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

    public static SpaceStatus fromName(String name) {
        if (name == null || name.isBlank()) {
            return FREE;
        }
        try {
            return SpaceStatus.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return FREE;
        }
    }
}
