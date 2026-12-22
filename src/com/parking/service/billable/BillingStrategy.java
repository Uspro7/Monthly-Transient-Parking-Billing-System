package com.parking.service.billable;

import com.parking.model.MonthlyCard;
import com.parking.model.Vehicle;

/**
 * 计费策略接口（策略模式 Strategy Pattern），继承自 Billable。
 * 不同车型或月卡状态可动态切换对应策略，符合开闭原则。
 */
public interface BillingStrategy extends Billable {

    /** 策略名称（用于界面展示与小票打印） */
    String getStrategyName();

    /** 判断当前策略是否适用于该车辆与月卡组合 */
    boolean supports(Vehicle vehicle, MonthlyCard validCard);
}
