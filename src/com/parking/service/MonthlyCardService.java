package com.parking.service;

import com.parking.exception.CardOperationException;
import com.parking.exception.InvalidPlateException;
import com.parking.model.AuditLog;
import com.parking.model.CardStatus;
import com.parking.model.CardType;
import com.parking.model.MonthlyCard;
import com.parking.model.ParkingSpace;
import com.parking.model.PlateType;
import com.parking.model.SpaceStatus;
import com.parking.recognition.PlateValidator;
import com.parking.repository.AuditLogRepository;
import com.parking.repository.MonthlyCardRepository;
import com.parking.repository.SpaceRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 月卡会员服务：负责办理、续费、停用/恢复、车位绑定、有效期刷新及出场抵扣校验。
 */
public class MonthlyCardService {

    private final MonthlyCardRepository cardRepo;
    private final SpaceRepository spaceRepo;
    private final AuditLogRepository logRepo;
    private final AtomicInteger seqCounter = new AtomicInteger(100);

    public MonthlyCardService(MonthlyCardRepository cardRepo,
                              SpaceRepository spaceRepo,
                              AuditLogRepository logRepo) {
        this.cardRepo = cardRepo;
        this.spaceRepo = spaceRepo;
        this.logRepo = logRepo;
    }

    public List<MonthlyCard> getAllCards() {
        List<MonthlyCard> list = cardRepo.findAll();
        LocalDate today = LocalDate.now();
        for (MonthlyCard c : list) {
            CardStatus eff = c.computeEffectiveStatus(today);
            if (eff != c.getStatus()) {
                c.setStatus(eff);
                cardRepo.update(c);
            }
        }
        return list;
    }

    public Optional<MonthlyCard> findByPlate(String plate) {
        String normalized = PlateValidator.normalize(plate);
        Optional<MonthlyCard> opt = cardRepo.findByPlate(normalized);
        opt.ifPresent(c -> c.setStatus(c.computeEffectiveStatus(LocalDate.now())));
        return opt;
    }

    /**
     * 校验某车牌在指定日期是否拥有有效月卡（未停用且在有效期内）。
     */
    public Optional<MonthlyCard> findValidCardForDate(String plate, LocalDate date) {
        return findByPlate(plate).filter(c -> c.isValidOn(date));
    }

    public MonthlyCard issueCard(String rawPlate, PlateType plateType, String vehicleType,
                                 String ownerName, String phone, String boundSpaceCode,
                                 CardType cardType, LocalDate startDate, BigDecimal feePaid,
                                 String remark) throws InvalidPlateException, CardOperationException {
        String plate = PlateValidator.normalize(rawPlate);
        if (!PlateValidator.isValid(plate)) {
            throw new InvalidPlateException("车牌格式无效：" + rawPlate + "（请输入如 粤B88888 或 沪AD12345）。");
        }
        if (ownerName == null || ownerName.isBlank()) {
            throw new CardOperationException("车主姓名不能为空。");
        }
        if (cardRepo.findByPlate(plate).isPresent()) {
            throw new CardOperationException("车牌 " + plate + " 已存在月卡记录，请直接执行续费或修改操作。");
        }
        if (feePaid == null || feePaid.compareTo(BigDecimal.ZERO) < 0) {
            throw new CardOperationException("实收费用不能为负数。");
        }

        String bound = boundSpaceCode == null ? "" : boundSpaceCode.trim().toUpperCase();
        if (!bound.isBlank()) {
            ParkingSpace space = spaceRepo.findByCode(bound)
                    .orElseThrow(() -> new CardOperationException("绑定的车位不存在：" + bound));
            if (space.getBoundCardPlate() != null && !space.getBoundCardPlate().isBlank()
                    && !space.getBoundCardPlate().equalsIgnoreCase(plate)) {
                throw new CardOperationException("车位 " + bound + " 已绑定给车辆 " + space.getBoundCardPlate() + "。");
            }
            space.setBoundCardPlate(plate);
            if (space.getStatus() == SpaceStatus.FREE) {
                space.setStatus(SpaceStatus.RESERVED);
            }
            spaceRepo.update(space);
        }

        LocalDate start = startDate == null ? LocalDate.now() : startDate;
        LocalDate end = start.plusDays(cardType.getDurationDays());
        String cardNo = generateCardNo();

        MonthlyCard card = new MonthlyCard();
        card.setCardNo(cardNo);
        card.setPlateNumber(plate);
        card.setPlateType(PlateValidator.resolvePlateType(plate, plateType));
        card.setVehicleType(vehicleType == null || vehicleType.isBlank() ? inferVehicleType(card.getPlateType()) : vehicleType);
        card.setOwnerName(ownerName.trim());
        card.setPhone(phone == null ? "" : phone.trim());
        card.setBoundSpaceCode(bound);
        card.setCardType(cardType);
        card.setStartDate(start);
        card.setEndDate(end);
        card.setTotalPaid(feePaid);
        card.setRemark(remark == null ? "" : remark.trim());
        card.setCreatedAt(LocalDateTime.now());
        card.setStatus(card.computeEffectiveStatus(LocalDate.now()));

        cardRepo.insert(card);
        logRepo.insert(new AuditLog("CARD", "办理月卡", plate,
                String.format("%s %s，套餐：%s，有效期 %s 至 %s，实收 ¥%s",
                        cardNo, card.getOwnerName(), cardType.getLabel(), start, end, feePaid.toPlainString())));
        return card;
    }

    public MonthlyCard renewCard(int cardId, CardType plan, BigDecimal amount) throws CardOperationException {
        MonthlyCard card = cardRepo.findAll().stream()
                .filter(c -> c.getId() == cardId)
                .findFirst()
                .orElseThrow(() -> new CardOperationException("未找到对应月卡记录。"));
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new CardOperationException("续费金额不能为负数。");
        }
        LocalDate today = LocalDate.now();
        LocalDate baseDate = (card.getEndDate() != null && !card.getEndDate().isBefore(today))
                ? card.getEndDate() : today;
        LocalDate newEnd = baseDate.plusDays(plan.getDurationDays());

        card.setCardType(plan);
        card.setEndDate(newEnd);
        card.setTotalPaid(card.getTotalPaid().add(amount));
        if (card.getStatus() == CardStatus.SUSPENDED) {
            card.setStatus(CardStatus.ACTIVE);
        }
        card.setStatus(card.computeEffectiveStatus(today));
        cardRepo.update(card);

        // 若绑定有固定车位，同步保留状态
        if (card.getBoundSpaceCode() != null && !card.getBoundSpaceCode().isBlank()) {
            spaceRepo.findByCode(card.getBoundSpaceCode()).ifPresent(s -> {
                s.setBoundCardPlate(card.getPlateNumber());
                if (s.getStatus() == SpaceStatus.FREE) {
                    s.setStatus(SpaceStatus.RESERVED);
                }
                spaceRepo.update(s);
            });
        }

        logRepo.insert(new AuditLog("CARD", "月卡续费", card.getPlateNumber(),
                String.format("%s 续费%s（¥%s），新到期日：%s",
                        card.getCardNo(), plan.getLabel(), amount.toPlainString(), newEnd)));
        return card;
    }

    public void toggleSuspend(MonthlyCard card) {
        if (card.getStatus() == CardStatus.SUSPENDED) {
            card.setStatus(CardStatus.ACTIVE);
            card.setStatus(card.computeEffectiveStatus(LocalDate.now()));
            logRepo.insert(new AuditLog("CARD", "恢复月卡", card.getPlateNumber(), card.getCardNo() + " 已恢复生效"));
        } else {
            card.setStatus(CardStatus.SUSPENDED);
            logRepo.insert(new AuditLog("CARD", "停用月卡", card.getPlateNumber(), card.getCardNo() + " 已暂停使用"));
        }
        cardRepo.update(card);
    }

    public void deleteCard(MonthlyCard card) {
        if (card.getBoundSpaceCode() != null && !card.getBoundSpaceCode().isBlank()) {
            spaceRepo.findByCode(card.getBoundSpaceCode()).ifPresent(s -> {
                if (card.getPlateNumber().equalsIgnoreCase(s.getBoundCardPlate())) {
                    s.setBoundCardPlate(null);
                    if (s.getStatus() == SpaceStatus.RESERVED) {
                        s.setStatus(SpaceStatus.FREE);
                    }
                    spaceRepo.update(s);
                }
            });
        }
        cardRepo.deleteById(card.getId());
        logRepo.insert(new AuditLog("CARD", "删除月卡", card.getPlateNumber(), "注销月卡 " + card.getCardNo()));
    }

    private String generateCardNo() {
        String datePart = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        int tail = seqCounter.incrementAndGet() + (int) (System.currentTimeMillis() % 899);
        return "MC" + datePart.substring(2) + String.format("%03d", tail % 1000);
    }

    private String inferVehicleType(PlateType pt) {
        return switch (pt) {
            case GREEN -> "NEV";
            case YELLOW -> "TRUCK";
            default -> "CAR";
        };
    }
}
