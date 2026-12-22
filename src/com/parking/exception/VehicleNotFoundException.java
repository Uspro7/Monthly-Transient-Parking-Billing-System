package com.parking.exception;

/**
 * 车辆未找到异常：出场结算或查询时未找到对应在场车辆记录。
 */
public class VehicleNotFoundException extends ParkingException {

    public VehicleNotFoundException(String message) {
        super("VEHICLE_NOT_FOUND", message);
    }
}
