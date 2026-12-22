package com.parking.exception;

/**
 * 重复入场异常：同一车牌在尚未出场时再次入场。
 */
public class DuplicateEntryException extends ParkingException {

    private final String plateNumber;

    public DuplicateEntryException(String plateNumber, String spaceCode) {
        super("DUPLICATE_ENTRY", "车辆 " + plateNumber + " 已在场内（车位 " + spaceCode + "），禁止重复入场。");
        this.plateNumber = plateNumber;
    }

    public String getPlateNumber() {
        return plateNumber;
    }
}
