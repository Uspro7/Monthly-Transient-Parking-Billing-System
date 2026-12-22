package com.parking.exception;

/**
 * 计费非法异常：出场时间早于入场时间、计费规则参数非法或金额异常时抛出。
 */
public class InvalidBillingException extends ParkingException {

    public InvalidBillingException(String message) {
        super("INVALID_BILLING", message);
    }
}
