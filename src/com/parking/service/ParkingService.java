package com.parking.service;

import com.parking.exception.DuplicateEntryException;
import com.parking.exception.InvalidBillingException;
import com.parking.exception.InvalidPlateException;
import com.parking.exception.ParkingFullException;
import com.parking.exception.SpaceOperationException;
import com.parking.exception.VehicleNotFoundException;
import com.parking.model.AuditLog;
import com.parking.model.BillingResult;
import com.parking.model.MonthlyCard;
import com.parking.model.ParkingRecord;
import com.parking.model.ParkingSpace;
import com.parking.model.PaymentMethod;
import com.parking.model.PlateType;
import com.parking.model.RecordStatus;
import com.parking.model.SpaceStatus;
import com.parking.model.SpaceType;
import com.parking.model.Vehicle;
import com.parking.recognition.PlateValidator;
import com.parking.repository.AuditLogRepository;
import com.parking.repository.DatabaseManager;
import com.parking.repository.ParkingRecordRepository;
import com.parking.repository.SpaceRepository;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 停车场核心业务门面服务。
 * 内部使用 Map 管理车位（spaceMap）与当前在场车辆（activeRecordMap），实现 O(1) 检索并保持与 SQLite 同步；
 * 使用 List 存储与返回历史记录。
 */
public class ParkingService {

    private final SpaceRepository spaceRepo;
    private final ParkingRecordRepository recordRepo;
    private final AuditLogRepository logRepo;
    private final MonthlyCardService cardService;
    private final BillingService billingService;
    private final SettingsService settingsService;

    /** 核心内存索引：车位编码 -> 车位对象 */
    private final Map<String, ParkingSpace> spaceMap = new ConcurrentHashMap<>();
    /** 核心内存索引：车牌号 -> 当前在场记录 */
    private final Map<String, ParkingRecord> activeRecordMap = new ConcurrentHashMap<>();

    private final AtomicInteger seq = new AtomicInteger(1);

    public ParkingService(SpaceRepository spaceRepo,
                          ParkingRecordRepository recordRepo,
                          AuditLogRepository logRepo,
                          MonthlyCardService cardService,
                          BillingService billingService,
                          SettingsService settingsService) {
        this.spaceRepo = spaceRepo;
        this.recordRepo = recordRepo;
        this.logRepo = logRepo;
        this.cardService = cardService;
        this.billingService = billingService;
        this.settingsService = settingsService;
        refreshCaches();
    }

    public void refreshCaches() {
        spaceMap.clear();
        for (ParkingSpace s : spaceRepo.findAll()) {
            spaceMap.put(s.getCode(), s);
        }
        activeRecordMap.clear();
        for (ParkingRecord r : recordRepo.findActive()) {
            activeRecordMap.put(r.getPlateNumber().toUpperCase(), r);
        }
    }

    public List<ParkingSpace> getAllSpaces() {
        List<ParkingSpace> list = new ArrayList<>(spaceMap.values());
        list.sort(Comparator.comparing(ParkingSpace::getZone).thenComparing(ParkingSpace::getCode));
        return list;
    }

    public List<ParkingRecord> getActiveRecords() {
        List<ParkingRecord> list = new ArrayList<>(activeRecordMap.values());
        list.sort(Comparator.comparing(ParkingRecord::getEntryTime).reversed());
        return list;
    }

    public List<ParkingRecord> getAllRecords() {
        return recordRepo.findAll();
    }

    public Optional<ParkingRecord> findActiveRecord(String rawPlate) {
        String plate = PlateValidator.normalize(rawPlate);
        return Optional.ofNullable(activeRecordMap.get(plate));
    }

    public Optional<ParkingSpace> findSpaceByCode(String code) {
        return Optional.ofNullable(spaceMap.get(code == null ? "" : code.trim().toUpperCase()));
    }

    /**
     * 智能推荐最优可用车位（供入场前预览与自动分配复用）。
     */
    public Optional<ParkingSpace> suggestSpace(Vehicle vehicle) {
        String plate = vehicle.getPlateNumber();
        Optional<MonthlyCard> cardOpt = cardService.findValidCardForDate(plate, LocalDate.now());

        // 1. 若有效月卡绑定了固定车位且空闲/预留，优先分配
        if (cardOpt.isPresent()) {
            String bound = cardOpt.get().getBoundSpaceCode();
            if (bound != null && !bound.isBlank()) {
                ParkingSpace boundSpace = spaceMap.get(bound);
                if (boundSpace != null && boundSpace.isAvailableForReservedCard(plate)) {
                    return Optional.of(boundSpace);
                }
            }
        }

        List<ParkingSpace> sorted = getAllSpaces();

        // 2. 按车型优先车位类型匹配（如新能源优先充电桩，大型车仅限大型车位）
        SpaceType preferred = vehicle.getPreferredSpaceType();
        for (ParkingSpace s : sorted) {
            if (s.getStatus() == SpaceStatus.FREE && s.getType() == preferred) {
                return Optional.of(s);
            }
        }

        // 3. 兼容降级匹配（仅允许 FREE 且车型兼容的车位）
        for (ParkingSpace s : sorted) {
            if (s.isAvailableFor(vehicle) && s.getType() != SpaceType.MONTHLY_RESERVED) {
                return Optional.of(s);
            }
        }

        // 4. 月卡车辆可兜底分配未绑定的月卡专区空位
        if (cardOpt.isPresent()) {
            for (ParkingSpace s : sorted) {
                if (s.getStatus() == SpaceStatus.FREE && s.getType() == SpaceType.MONTHLY_RESERVED) {
                    return Optional.of(s);
                }
            }
        }

        return Optional.empty();
    }

    /**
     * 车辆入场核心业务。
     */
    public ParkingRecord vehicleEntry(String rawPlate, PlateType plateType, String vehicleType,
                                      String preferredSpaceCode, LocalDateTime entryTime,
                                      String recognitionSource, double confidence, String remark)
            throws InvalidPlateException, DuplicateEntryException, ParkingFullException, SpaceOperationException {
        String plate = PlateValidator.normalize(rawPlate);
        if (!PlateValidator.isValid(plate)) {
            throw new InvalidPlateException("车牌号格式不合法：" + rawPlate + "。请核对后重试（如 粤B12345 或 沪AD12345）。");
        }
        ParkingRecord existing = activeRecordMap.get(plate);
        if (existing != null) {
            throw new DuplicateEntryException(plate, existing.getSpaceCode());
        }

        PlateType resolvedPlate = PlateValidator.resolvePlateType(plate, plateType);
        String resolvedVehicleType = (vehicleType == null || vehicleType.isBlank())
                ? (resolvedPlate == PlateType.GREEN ? "NEV" : (resolvedPlate == PlateType.YELLOW ? "TRUCK" : "CAR"))
                : vehicleType.toUpperCase();
        Vehicle vehicle = Vehicle.create(resolvedVehicleType, plate, resolvedPlate, "", "", "");

        ParkingSpace assigned;
        if (preferredSpaceCode != null && !preferredSpaceCode.isBlank()) {
            assigned = spaceMap.get(preferredSpaceCode.trim().toUpperCase());
            if (assigned == null) {
                throw new SpaceOperationException("指定车位不存在：" + preferredSpaceCode);
            }
            if (assigned.getStatus() == SpaceStatus.OCCUPIED) {
                throw new SpaceOperationException("车位 " + assigned.getCode() + " 当前已被车辆 " + assigned.getCurrentPlate() + " 占用。");
            }
            if (assigned.getStatus() == SpaceStatus.MAINTENANCE) {
                throw new SpaceOperationException("车位 " + assigned.getCode() + " 处于维护状态，暂不可停放。");
            }
            if (assigned.getStatus() == SpaceStatus.RESERVED
                    && !plate.equalsIgnoreCase(assigned.getBoundCardPlate())) {
                throw new SpaceOperationException("车位 " + assigned.getCode() + " 为月卡固定专位，已绑定给 " + assigned.getBoundCardPlate() + "。");
            }
        } else {
            assigned = suggestSpace(vehicle)
                    .orElseThrow(() -> new ParkingFullException(
                            "暂无适配 " + vehicle.getVehicleTypeName() + " 的空闲车位，请稍候或调度其他区域。"));
        }

        LocalDateTime ts = entryTime == null ? LocalDateTime.now() : entryTime;
        Optional<MonthlyCard> validCard = cardService.findValidCardForDate(plate, ts.toLocalDate());

        assigned.setStatus(SpaceStatus.OCCUPIED);
        assigned.setCurrentPlate(plate);
        spaceRepo.update(assigned);
        spaceMap.put(assigned.getCode(), assigned);

        ParkingRecord rec = new ParkingRecord();
        rec.setRecordNo(generateRecordNo(ts));
        rec.setPlateNumber(plate);
        rec.setPlateType(resolvedPlate);
        rec.setVehicleType(vehicle.getVehicleTypeCode());
        rec.setSpaceCode(assigned.getCode());
        rec.setEntryTime(ts);
        rec.setMonthlyCardUsed(validCard.isPresent());
        rec.setCardNo(validCard.map(MonthlyCard::getCardNo).orElse(""));
        rec.setStatus(RecordStatus.IN_PARK);
        rec.setEntryGate(settingsService.get("entry_gate_name", "东门一号入口"));
        rec.setRecognitionSource(recognitionSource == null || recognitionSource.isBlank() ? "手动录入" : recognitionSource);
        rec.setConfidence(confidence);
        rec.setRemark(remark != null && !remark.isBlank()
                ? remark
                : (validCard.isPresent() ? "月卡车辆入场放行" : "临停车辆正常入场"));

        recordRepo.insert(rec);
        activeRecordMap.put(plate, rec);

        logRepo.insert(new AuditLog("ENTRY", "车辆入场", plate,
                String.format("分配车位 %s（%s），识别方式：%s，月卡：%s",
                        assigned.getCode(), vehicle.getVehicleTypeName(),
                        rec.getRecognitionSource(),
                        validCard.isPresent() ? validCard.get().getCardNo() : "无")));
        return rec;
    }

    /**
     * 预计算车辆出场费用（不改变数据库状态，供收银确认框预览）。
     */
    public BillingResult previewExitFee(String rawPlate, LocalDateTime exitTime)
            throws VehicleNotFoundException, InvalidBillingException {
        String plate = PlateValidator.normalize(rawPlate);
        ParkingRecord rec = activeRecordMap.get(plate);
        if (rec == null) {
            throw new VehicleNotFoundException("未找到车牌 " + plate + " 的在场记录，无法计费出场。");
        }
        LocalDateTime outTime = exitTime == null ? LocalDateTime.now() : exitTime;
        Vehicle vehicle = Vehicle.create(rec.getVehicleType(), plate, rec.getPlateType(), "", "", "");
        Optional<MonthlyCard> validCard = cardService.findValidCardForDate(plate, outTime.toLocalDate());
        return billingService.calculateFee(vehicle, rec.getEntryTime(), outTime, validCard.orElse(null));
    }

    /**
     * 确认车辆出场并完成扣费/放行与车位释放。
     */
    public ParkingRecord vehicleExit(String rawPlate, LocalDateTime exitTime,
                                     PaymentMethod paymentMethod, String remark)
            throws VehicleNotFoundException, InvalidBillingException {
        String plate = PlateValidator.normalize(rawPlate);
        ParkingRecord rec = activeRecordMap.get(plate);
        if (rec == null) {
            throw new VehicleNotFoundException("车辆 " + plate + " 不在场内，无法办理出场。");
        }
        LocalDateTime outTime = exitTime == null ? LocalDateTime.now() : exitTime;
        Vehicle vehicle = Vehicle.create(rec.getVehicleType(), plate, rec.getPlateType(), "", "", "");
        Optional<MonthlyCard> validCard = cardService.findValidCardForDate(plate, outTime.toLocalDate());
        BillingResult billing = billingService.calculateFee(vehicle, rec.getEntryTime(), outTime, validCard.orElse(null));

        PaymentMethod finalPay;
        if (billing.isMonthlyCardApplied()) {
            finalPay = PaymentMethod.MONTHLY_CARD;
        } else if (billing.getFinalFee().signum() == 0) {
            finalPay = PaymentMethod.FREE;
        } else {
            finalPay = (paymentMethod == null || paymentMethod == PaymentMethod.MONTHLY_CARD)
                    ? PaymentMethod.WECHAT : paymentMethod;
        }

        rec.setExitTime(outTime);
        rec.setDurationMinutes(billing.getDurationMinutes());
        rec.setMonthlyCardUsed(billing.isMonthlyCardApplied());
        if (billing.isMonthlyCardApplied()) {
            rec.setCardNo(billing.getCardNo());
        }
        rec.setBaseFee(billing.getBaseFee());
        rec.setDiscountFee(billing.getDiscountFee());
        rec.setFinalFee(billing.getFinalFee());
        rec.setPaymentMethod(finalPay);
        rec.setStatus(RecordStatus.COMPLETED);
        rec.setExitGate(settingsService.get("exit_gate_name", "西门一号出口"));
        if (remark != null && !remark.isBlank()) {
            rec.setRemark(remark);
        }
        recordRepo.update(rec);
        activeRecordMap.remove(plate);

        // 释放车位（若绑定月卡专位则恢复为 RESERVED）
        ParkingSpace space = spaceMap.get(rec.getSpaceCode());
        if (space != null) {
            space.setCurrentPlate(null);
            if (space.getBoundCardPlate() != null && !space.getBoundCardPlate().isBlank()) {
                space.setStatus(SpaceStatus.RESERVED);
            } else {
                space.setStatus(SpaceStatus.FREE);
            }
            spaceRepo.update(space);
        }

        logRepo.insert(new AuditLog("EXIT", "车辆出场", plate,
                String.format("释放车位 %s，停放 %s，实收 ¥%s（%s）",
                        rec.getSpaceCode(),
                        ParkingRecord.formatMinutes(billing.getDurationMinutes()),
                        billing.getFinalFee().toPlainString(),
                        finalPay.getLabel())));
        return rec;
    }

    /**
     * 作废错误入场记录并释放车位。
     */
    public void cancelActiveRecord(ParkingRecord rec, String reason) {
        rec.setStatus(RecordStatus.CANCELLED);
        rec.setExitTime(LocalDateTime.now());
        rec.setRemark(reason == null || reason.isBlank() ? "管理员手动撤销入场" : reason);
        recordRepo.update(rec);
        activeRecordMap.remove(rec.getPlateNumber().toUpperCase());

        ParkingSpace space = spaceMap.get(rec.getSpaceCode());
        if (space != null) {
            space.setCurrentPlate(null);
            space.setStatus(space.getBoundCardPlate() != null && !space.getBoundCardPlate().isBlank()
                    ? SpaceStatus.RESERVED : SpaceStatus.FREE);
            spaceRepo.update(space);
        }
        logRepo.insert(new AuditLog("EXIT", "撤销记录", rec.getPlateNumber(),
                "撤销记录 " + rec.getRecordNo() + "，原因：" + rec.getRemark()));
    }

    // ==================== 车位管理 ====================

    public ParkingSpace addSpace(String code, String zone, String floor, SpaceType type, String remark)
            throws SpaceOperationException {
        String cleanCode = code == null ? "" : code.trim().toUpperCase();
        if (cleanCode.isBlank()) {
            throw new SpaceOperationException("车位编码不能为空。");
        }
        if (spaceMap.containsKey(cleanCode)) {
            throw new SpaceOperationException("车位编码 " + cleanCode + " 已存在。");
        }
        ParkingSpace s = new ParkingSpace(cleanCode, zone.trim(), floor.trim(), type, SpaceStatus.FREE);
        s.setRemark(remark == null ? "" : remark.trim());
        spaceRepo.insert(s);
        spaceMap.put(s.getCode(), s);
        logRepo.insert(new AuditLog("SPACE", "新增车位", s.getCode(), zone + " · " + floor + " · " + type.getLabel()));
        return s;
    }

    public void updateSpaceStatus(ParkingSpace space, SpaceStatus newStatus, String remark)
            throws SpaceOperationException {
        if (space.getStatus() == SpaceStatus.OCCUPIED && newStatus != SpaceStatus.OCCUPIED) {
            throw new SpaceOperationException("车位 " + space.getCode() + " 当前停有车辆 " + space.getCurrentPlate() + "，请先办理车辆出场。");
        }
        space.setStatus(newStatus);
        if (remark != null) space.setRemark(remark);
        spaceRepo.update(space);
        spaceMap.put(space.getCode(), space);
        logRepo.insert(new AuditLog("SPACE", "变更状态", space.getCode(), "状态调整为：" + newStatus.getLabel()));
    }

    public void deleteSpace(ParkingSpace space) throws SpaceOperationException {
        if (space.getStatus() == SpaceStatus.OCCUPIED) {
            throw new SpaceOperationException("车位 " + space.getCode() + " 占用中，不可删除。");
        }
        if (space.getBoundCardPlate() != null && !space.getBoundCardPlate().isBlank()) {
            throw new SpaceOperationException("车位 " + space.getCode() + " 已绑定月卡 " + space.getBoundCardPlate() + "，请先解除绑定。");
        }
        spaceRepo.deleteByCode(space.getCode());
        spaceMap.remove(space.getCode());
        logRepo.insert(new AuditLog("SPACE", "删除车位", space.getCode(), "已从停车场配置中移除"));
    }

    /**
     * 导出停车记录为 UTF-8 BOM CSV 文件（Excel 打开中文不乱码）。
     */
    public void exportRecordsCsv(List<ParkingRecord> records, Path targetFile) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(targetFile, StandardCharsets.UTF_8)) {
            w.write('\uFEFF'); // UTF-8 BOM
            w.write("单号,车牌号,车牌颜色,车型,车位,入场时间,出场时间,停放时长(分),是否月卡,月卡号,原价(元),优惠(元),实付(元),支付方式,状态,识别方式,置信度,备注\n");
            for (ParkingRecord r : records) {
                w.write(String.join(",",
                        csv(r.getRecordNo()),
                        csv(r.getPlateNumber()),
                        csv(r.getPlateType().getLabel()),
                        csv(r.getVehicleTypeLabel()),
                        csv(r.getSpaceCode()),
                        csv(r.getEntryTime().format(DatabaseManager.DT_FMT)),
                        csv(r.getExitTime() == null ? "" : r.getExitTime().format(DatabaseManager.DT_FMT)),
                        String.valueOf(r.getDurationMinutes()),
                        r.isMonthlyCardUsed() ? "是" : "否",
                        csv(r.getCardNo()),
                        r.getBaseFee().toPlainString(),
                        r.getDiscountFee().toPlainString(),
                        r.getFinalFee().toPlainString(),
                        csv(r.getPaymentMethod().getLabel()),
                        csv(r.getStatus().getLabel()),
                        csv(r.getRecognitionSource()),
                        String.format("%.1f%%", r.getConfidence() * 100.0),
                        csv(r.getRemark())
                ));
                w.write("\n");
            }
        }
    }

    private String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private String generateRecordNo(LocalDateTime ts) {
        String date = ts.format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"));
        return "PR" + date + String.format("%03d", (seq.incrementAndGet()) % 1000);
    }
}
