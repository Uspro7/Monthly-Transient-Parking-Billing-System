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
 * 月卡抵扣计费策略：持有有效月卡时本次停车全额抵扣（0 元放行）。
 */
public class MonthlyCardBillingStrategy implements BillingStrategy {

    @Override
    public String getStrategyName() {
        return "月卡会员全额抵扣";
    }

    @Override
    public boolean supports(Vehicle vehicle, MonthlyCard validCard) {
        return validCard != null;
    }

    @Override
    public BillingResult calculate(Vehicle vehicle, Duration duration, BillingRule rule, MonthlyCard validCard)
            throws InvalidBillingException {
        if (duration == null || duration.isNegative()) {
            throw new InvalidBillingException("停车时长非法，无法执行月卡抵扣。");
        }
        long minutes = Math.max(0, duration.toMinutes());
        long billableHours = minutes == 0 ? 0 : (minutes + 59) / 60;
        // 估算原本临停参考金额，作为抵扣优惠金额展示
        BigDecimal referenceFee = StandardTempBillingStrategy.computeTieredFee(minutes, rule);
        BigDecimal discount = referenceFee.setScale(2, RoundingMode.HALF_UP);
        String cardNo = validCard == null ? "" : validCard.getCardNo();
        String explanation = String.format("有效%s（%s）覆盖本次停车，原参考费 ¥%s，实付 ¥0.00。",
                validCard != null ? validCard.getCardType().getLabel() : "月卡",
                cardNo, discount.toPlainString());
        return new BillingResult(
                duration,
                billableHours,
                discount,
                discount,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                true,
                cardNo,
                getStrategyName(),
                explanation
        );
    }
}
