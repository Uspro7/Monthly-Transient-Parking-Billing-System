package com.parking.exception;

/**
 * 月卡业务异常：办理重复、续费非法、状态不允许等情况。
 */
public class CardOperationException extends ParkingException {

    public CardOperationException(String message) {
        super("CARD_OPERATION_ERROR", message);
    }
}
