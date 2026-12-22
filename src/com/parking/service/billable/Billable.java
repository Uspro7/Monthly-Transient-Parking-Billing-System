package com.parking.service.billable;

import com.parking.exception.InvalidBillingException;
import com.parking.model.BillingResult;
import com.parking.model.BillingRule;
import com.parking.model.MonthlyCard;
import com.parking.model.Vehicle;

import java.time.Duration;

/**
 * 可计费接口（体现面向接口编程思想）。
 */
public interface Billable {

    /**
     * 根据车辆、停放时长、计费规则及可选月卡计算停车费用。
     */
    BillingResult calculate(Vehicle vehicle, Duration duration, BillingRule rule, MonthlyCard validCard)
            throws InvalidBillingException;
}
