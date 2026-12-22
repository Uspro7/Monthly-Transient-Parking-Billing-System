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
 * 新能源汽车绿牌优惠计费策略：
 * 免费时长默认更长（如 60 分钟），且叠加绿牌折扣系数（默认 8 折）。
 */
public class NewEnergyBillingStrategy extends StandardTempBillingStrategy {

    @Override
    public String getStrategyName() {
        return "新能源绿牌环保优惠策略";
    }

    @Override
    public boolean supports(Vehicle vehicle, MonthlyCard validCard) {
        return validCard == null && vehicle != null && "NEV".equals(vehicle.getVehicleTypeCode());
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
                    String.format("新能源绿牌车辆停放 %d 分钟，未超过环保免费时长 %d 分钟，本次免费。",
                            minutes, rule.getFreeMinutes())
            );
        }

        long hours = (minutes + 59) / 60;
        BigDecimal baseFee = computeTieredFee(minutes, rule);
        BigDecimal rate = rule.getDiscountRate() == null ? new BigDecimal("0.80") : rule.getDiscountRate();
        BigDecimal finalFee = baseFee.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = baseFee.subtract(finalFee).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        String explanation = String.format("新能源绿牌享 %.1f 折：%s",
                rate.multiply(BigDecimal.TEN).doubleValue(),
                buildExplanation(minutes, hours, rule, baseFee, discount, finalFee));
        return new BillingResult(duration, hours, baseFee, discount, finalFee,
                false, "", getStrategyName(), explanation);
    }
}
