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
 * 标准临停阶梯计费策略（普通小型汽车）：
 * 免费时长内 0 元；超出后首小时按 firstHourFee，之后每满/不足 1 小时按 extraHourFee 累加，
 * 每 24 小时按 dailyCap 封顶（若 dailyCap > 0）。
 */
public class StandardTempBillingStrategy implements BillingStrategy {

    @Override
    public String getStrategyName() {
        return "标准临停阶梯计费";
    }

    @Override
    public boolean supports(Vehicle vehicle, MonthlyCard validCard) {
        return validCard == null && (vehicle == null || "CAR".equals(vehicle.getVehicleTypeCode()));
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
                    String.format("停放 %d 分钟，未超过免费时长 %d 分钟，本次免费。", minutes, rule.getFreeMinutes())
            );
        }

        long hours = (minutes + 59) / 60;
        BigDecimal baseFee = computeTieredFee(minutes, rule);
        BigDecimal rate = rule.getDiscountRate() == null ? BigDecimal.ONE : rule.getDiscountRate();
        BigDecimal finalFee = baseFee.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = baseFee.subtract(finalFee).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        String explanation = buildExplanation(minutes, hours, rule, baseFee, discount, finalFee);
        return new BillingResult(duration, hours, baseFee, discount, finalFee,
                false, "", getStrategyName(), explanation);
    }

    /**
     * 核心阶梯计费公式（按每 24 小时独立计算单日封顶）。
     */
    public static BigDecimal computeTieredFee(long totalMinutes, BillingRule rule) {
        if (rule == null || totalMinutes <= rule.getFreeMinutes()) {
            return zero();
        }
        long totalHours = (totalMinutes + 59) / 60;
        long fullDays = totalHours / 24;
        long remHours = totalHours % 24;

        BigDecimal first = rule.getFirstHourFee() == null ? new BigDecimal("5.00") : rule.getFirstHourFee();
        BigDecimal extra = rule.getExtraHourFee() == null ? new BigDecimal("3.00") : rule.getExtraHourFee();
        BigDecimal cap = rule.getDailyCap() == null ? BigDecimal.ZERO : rule.getDailyCap();

        BigDecimal oneDayMax = first.add(extra.multiply(BigDecimal.valueOf(23)));
        if (cap.compareTo(BigDecimal.ZERO) > 0 && oneDayMax.compareTo(cap) > 0) {
            oneDayMax = cap;
        }

        BigDecimal fee = oneDayMax.multiply(BigDecimal.valueOf(fullDays));
        if (remHours > 0) {
            BigDecimal remFee = first;
            if (remHours > 1) {
                remFee = remFee.add(extra.multiply(BigDecimal.valueOf(remHours - 1)));
            }
            if (cap.compareTo(BigDecimal.ZERO) > 0 && remFee.compareTo(cap) > 0) {
                remFee = cap;
            }
            fee = fee.add(remFee);
        }
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    protected static void validateInputs(Duration duration, BillingRule rule) throws InvalidBillingException {
        if (duration == null || duration.isNegative()) {
            throw new InvalidBillingException("停车时长非法（出场时间不能早于入场时间）。");
        }
        if (rule == null) {
            throw new InvalidBillingException("缺少对应的计费规则配置。");
        }
        if (rule.getFirstHourFee() == null || rule.getFirstHourFee().compareTo(BigDecimal.ZERO) < 0
                || rule.getExtraHourFee() == null || rule.getExtraHourFee().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBillingException("计费规则单价不能为负数。");
        }
        if (rule.getDailyCap() != null && rule.getDailyCap().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBillingException("单日封顶金额不能为负数。");
        }
        if (rule.getDiscountRate() != null && (rule.getDiscountRate().compareTo(BigDecimal.ZERO) <= 0
                || rule.getDiscountRate().compareTo(new BigDecimal("5.0")) > 0)) {
            throw new InvalidBillingException("折扣/倍率系数必须在 (0, 5] 范围内。");
        }
    }

    protected static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    protected static String buildExplanation(long minutes, long hours, BillingRule rule,
                                             BigDecimal baseFee, BigDecimal discount, BigDecimal finalFee) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("共停放 %d 分钟（按 %d 小时计费，免费 %d 分钟）",
                minutes, hours, rule.getFreeMinutes()));
        sb.append(String.format("：首小时 ¥%s，续停 ¥%s/时",
                rule.getFirstHourFee().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                rule.getExtraHourFee().setScale(2, RoundingMode.HALF_UP).toPlainString()));
        if (rule.getDailyCap() != null && rule.getDailyCap().compareTo(BigDecimal.ZERO) > 0) {
            sb.append(String.format("，单日封顶 ¥%s", rule.getDailyCap().setScale(2, RoundingMode.HALF_UP).toPlainString()));
        }
        sb.append(String.format(" → 原价 ¥%s", baseFee.toPlainString()));
        if (discount.compareTo(BigDecimal.ZERO) > 0) {
            sb.append(String.format("，优惠 ¥%s", discount.toPlainString()));
        }
        sb.append(String.format("，实付 ¥%s。", finalFee.toPlainString()));
        return sb.toString();
    }
}
