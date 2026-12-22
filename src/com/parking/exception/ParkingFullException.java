package com.parking.exception;

/**
 * 车位已满异常：当前区域或停车场无可用空闲车位时抛出。
 */
public class ParkingFullException extends ParkingException {

    public ParkingFullException(String message) {
        super("PARKING_FULL", message);
    }
}
