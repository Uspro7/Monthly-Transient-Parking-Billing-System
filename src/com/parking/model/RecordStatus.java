package com.parking.model;

/**
 * 停车记录状态枚举。
 */
public enum RecordStatus {
    IN_PARK("在场中", "#2563EB", "#EFF6FF"),
    COMPLETED("已出场", "#10B981", "#ECFDF5"),
    CANCELLED("已作废", "#94A3B8", "#F1F5F9");

    private final String label;
    private final String colorHex;
    private final String softBgHex;

    RecordStatus(String label, String colorHex, String softBgHex) {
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

    public static RecordStatus fromName(String name) {
        if (name == null || name.isBlank()) {
            return IN_PARK;
        }
        try {
            return RecordStatus.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return IN_PARK;
        }
    }
}
