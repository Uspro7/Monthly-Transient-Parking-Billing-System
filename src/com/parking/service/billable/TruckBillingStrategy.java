package com.parking.service.billable;

import com.parking.exception.InvalidBillingException;
import com.parking.model.BillingResult;
import com.parking.model.BillingRule;
import com.parking.model.MonthlyCard;
import com.parking.model.Vehicle;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/**
 * 大型客/货车（黄牌）专用计费策略：
 * 按大型车位独立阶梯规则计费（通常首小时、续时、封顶金额更高）。
 */
public class TruckBillingStrategy extends StandardTempBillingStrategy {

    @Override
    public String getStrategyName() {
        return "大型车辆专项计费策略";
    }

    @Override
    public boolean supports(Vehicle vehicle, MonthlyCard validCard) {
        return validCard == null && vehicle != null && "TRUCK".equals(vehicle.getVehicleTypeCode());
    }

    @Override
    public BillingResult calculate(Vehicle vehicle, Duration duration, BillingRule rule, MonthlyCard validCard)
            throws InvalidBillingException {
        validateInputs(duration, rule);
        long minutes = duration.toMinutes();
        if (minutes <= rule.getFreeMinutes()) {
            return new BillingResult(
                    duration, 0,
                    zero(), zero(), zero(),
                    false, "", getStrategyName(),
                    String.format("大型车辆停放 %d 分钟，未超过装卸免费时长 %d 分钟，本次免费。",
                            minutes, rule.getFreeMinutes())
            );
        }

        long hours = (minutes + 59) / 60;
        BigDecimal baseFee = computeTieredFee(minutes, rule);
        BigDecimal rate = rule.getDiscountRate() == null ? BigDecimal.ONE : rule.getDiscountRate();
        BigDecimal finalFee = baseFee.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = baseFee.subtract(finalFee).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        String explanation = "大型车位计费｜" + buildExplanation(minutes, hours, rule, baseFee, discount, finalFee);
        return new BillingResult(duration, hours, baseFee, discount, finalFee,
                false, "", getStrategyName(), explanation);
    }
}
