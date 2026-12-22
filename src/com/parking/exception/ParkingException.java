package com.parking.exception;

/**
 * 停车场管理系统业务异常基类。
 * 所有自定义业务异常均继承此类，携带统一错误码以便界面与日志统一处理。
 */
public class ParkingException extends Exception {

    private final String errorCode;

    public ParkingException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ParkingException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
