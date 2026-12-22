package com.parking.exception;

/**
 * 车牌格式非法异常：车牌号为空或不符合中国机动车号牌规范。
 */
public class InvalidPlateException extends ParkingException {

    public InvalidPlateException(String message) {
        super("INVALID_PLATE", message);
    }
}
