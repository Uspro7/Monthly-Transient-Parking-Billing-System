package com.parking.exception;

/**
 * 车位操作异常：车位编码重复、占用中不可删除/维护等状态非法情况。
 */
public class SpaceOperationException extends ParkingException {

    public SpaceOperationException(String message) {
        super("SPACE_OPERATION_ERROR", message);
    }
}
