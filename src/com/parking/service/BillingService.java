package com.parking.service;

import com.parking.exception.InvalidBillingException;
import com.parking.model.AuditLog;
import com.parking.model.BillingResult;
import com.parking.model.BillingRule;
import com.parking.model.MonthlyCard;
import com.parking.model.Vehicle;
import com.parking.repository.AuditLogRepository;
import com.parking.repository.BillingRuleRepository;
import com.parking.service.billable.BillingStrategy;
import com.parking.service.billable.MonthlyCardBillingStrategy;
import com.parking.service.billable.NewEnergyBillingStrategy;
import com.parking.service.billable.StandardTempBillingStrategy;
import com.parking.service.billable.TruckBillingStrategy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 计费服务：维护可插拔计费策略列表与计费规则缓存（策略模式调度中心）。
 */
public class BillingService {

    private final BillingRuleRepository ruleRepo;
    private final AuditLogRepository logRepo;
    private final List<BillingStrategy> strategies = new ArrayList<>();
    private final Map<String, BillingRule> ruleCache = new ConcurrentHashMap<>();

    public BillingService(BillingRuleRepository ruleRepo, AuditLogRepository logRepo) {
        this.ruleRepo = ruleRepo;
        this.logRepo = logRepo;

        // 策略优先级：月卡抵扣 > 新能源优惠 > 大型货车专项 > 标准临停
        strategies.add(new MonthlyCardBillingStrategy());
        strategies.add(new NewEnergyBillingStrategy());
        strategies.add(new TruckBillingStrategy());
        strategies.add(new StandardTempBillingStrategy());

        reloadRules();
    }

    public void reloadRules() {
        ruleCache.clear();
        for (BillingRule rule : ruleRepo.findAll()) {
            ruleCache.put(rule.getVehicleType().toUpperCase(), rule);
        }
    }

    public List<BillingRule> getAllRules() {
        return ruleRepo.findAll();
    }

    public BillingRule getRule(String vehicleType) {
        String key = vehicleType == null ? "CAR" : vehicleType.toUpperCase();
        BillingRule rule = ruleCache.get(key);
        if (rule != null) return rule;
        return ruleRepo.findByVehicleType(key)
                .orElseGet(() -> ruleCache.getOrDefault("CAR",
                        new BillingRule("CAR", "默认标准", 30,
                                new BigDecimal("5.00"), new BigDecimal("3.00"),
                                new BigDecimal("40.00"), BigDecimal.ONE, "默认规则")));
    }

    public void saveRule(BillingRule rule) throws InvalidBillingException {
        if (rule.getFreeMinutes() < 0 || rule.getFreeMinutes() > 1440) {
            throw new InvalidBillingException("免费时长必须在 0 ~ 1440 分钟之间。");
        }
        if (rule.getFirstHourFee() == null || rule.getFirstHourFee().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBillingException("首小时单价不能为负数。");
        }
        if (rule.getExtraHourFee() == null || rule.getExtraHourFee().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBillingException("续停每小时单价不能为负数。");
        }
        if (rule.getDailyCap() == null || rule.getDailyCap().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidBillingException("单日封顶金额不能为负数。");
        }
        if (rule.getDiscountRate() == null || rule.getDiscountRate().compareTo(BigDecimal.ZERO) <= 0
                || rule.getDiscountRate().compareTo(new BigDecimal("5.0")) > 0) {
            throw new InvalidBillingException("折扣/倍率系数必须在 (0, 5] 范围内。");
        }
        ruleRepo.save(rule);
        ruleCache.put(rule.getVehicleType().toUpperCase(), rule);
        logRepo.insert(new AuditLog("RULE", "更新计费规则", rule.getRuleName(),
                String.format("免费%d分钟，首小时¥%s，续时¥%s/h，封顶¥%s，系数%s",
                        rule.getFreeMinutes(), rule.getFirstHourFee(),
                        rule.getExtraHourFee(), rule.getDailyCap(), rule.getDiscountRate())));
    }

    /**
     * 核心计费计算入口：根据车型与月卡有效性自动分派对应 BillingStrategy。
     */
    public BillingResult calculateFee(Vehicle vehicle, LocalDateTime entryTime,
                                      LocalDateTime exitTime, MonthlyCard validCard)
            throws InvalidBillingException {
        if (entryTime == null || exitTime == null) {
            throw new InvalidBillingException("入场时间与出场时间不能为空。");
        }
        if (exitTime.isBefore(entryTime)) {
            throw new InvalidBillingException("出场时间不能早于入场时间。");
        }
        Duration duration = Duration.between(entryTime, exitTime);
        BillingRule rule = getRule(vehicle != null ? vehicle.getVehicleTypeCode() : "CAR");
        BillingStrategy strategy = selectStrategy(vehicle, validCard);
        return strategy.calculate(vehicle, duration, rule, validCard);
    }

    /**
     * 费用试算（用于设置页的实时计费模拟器）。
     */
    public BillingResult simulateFee(Vehicle vehicle, long minutes, boolean hasValidCard)
            throws InvalidBillingException {
        if (minutes < 0) {
            throw new InvalidBillingException("停放时长不能为负数。");
        }
        LocalDateTime entry = LocalDateTime.now();
        MonthlyCard mockCard = null;
        if (hasValidCard) {
            mockCard = new MonthlyCard();
            mockCard.setCardNo("SIM-CARD");
            mockCard.setPlateNumber(vehicle.getPlateNumber());
        }
        return calculateFee(vehicle, entry, entry.plusMinutes(minutes), mockCard);
    }

    private BillingStrategy selectStrategy(Vehicle vehicle, MonthlyCard validCard) {
        for (BillingStrategy s : strategies) {
            if (s.supports(vehicle, validCard)) {
                return s;
            }
        }
        return strategies.get(strategies.size() - 1);
    }
}
