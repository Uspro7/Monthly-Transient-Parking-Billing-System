package com.parking;

import com.parking.exception.CardOperationException;
import com.parking.exception.DuplicateEntryException;
import com.parking.exception.InvalidBillingException;
import com.parking.exception.InvalidPlateException;
import com.parking.exception.ParkingFullException;
import com.parking.model.BillingResult;
import com.parking.model.CardType;
import com.parking.model.Car;
import com.parking.model.DashboardStats;
import com.parking.model.MonthlyCard;
import com.parking.model.NewEnergyVehicle;
import com.parking.model.ParkingRecord;
import com.parking.model.ParkingSpace;
import com.parking.model.PaymentMethod;
import com.parking.model.PlateType;
import com.parking.model.SpaceStatus;
import com.parking.model.SpaceType;
import com.parking.model.Truck;
import com.parking.model.Vehicle;
import com.parking.recognition.CameraService;
import com.parking.recognition.PlateValidator;
import com.parking.recognition.RecognitionResult;
import com.parking.repository.AuditLogRepository;
import com.parking.repository.BillingRuleRepository;
import com.parking.repository.DatabaseManager;
import com.parking.repository.MonthlyCardRepository;
import com.parking.repository.ParkingRecordRepository;
import com.parking.repository.SettingsRepository;
import com.parking.repository.SpaceRepository;
import com.parking.service.BillingService;
import com.parking.service.MonthlyCardService;
import com.parking.service.ParkingService;
import com.parking.service.SettingsService;
import com.parking.service.StatisticsService;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 综合自动化自测套件（无需 JUnit 依赖）：
 * 覆盖 OOP 继承多态、计费策略与边界、异常校验、SQLite 持久化、月卡抵扣、CSV 导出、车牌识别准确率。
 */
public class SelfTestRunner {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        System.out.println("=== 停车场月卡与临停计费系统 自动化测试 ===");

        Path tmpDir = Files.createTempDirectory("parking_test_");
        Path dbPath = tmpDir.resolve("test.db");
        Path sampleDir = Path.of("resources/sample_plates");

        DatabaseManager db = new DatabaseManager(dbPath);
        db.initialize();

        SpaceRepository spaceRepo = new SpaceRepository(db);
        MonthlyCardRepository cardRepo = new MonthlyCardRepository(db);
        ParkingRecordRepository recRepo = new ParkingRecordRepository(db);
        BillingRuleRepository ruleRepo = new BillingRuleRepository(db);
        SettingsRepository settingsRepo = new SettingsRepository(db);
        AuditLogRepository logRepo = new AuditLogRepository(db);

        SettingsService settings = new SettingsService(settingsRepo, logRepo, db);
        BillingService billing = new BillingService(ruleRepo, logRepo);
        MonthlyCardService cards = new MonthlyCardService(cardRepo, spaceRepo, logRepo);
        ParkingService parking = new ParkingService(spaceRepo, recRepo, logRepo, cards, billing, settings);
        StatisticsService stats = new StatisticsService(parking, cards);

        // 1. OOP 多态与车型约束
        Vehicle car = new Car("粤B12345");
        Vehicle nev = new NewEnergyVehicle("沪AD12345");
        Vehicle truck = new Truck("苏A78912");
        assertTrue("Car prefers STANDARD", car.getPreferredSpaceType() == SpaceType.STANDARD);
        assertTrue("NEV prefers EV_CHARGING", nev.getPreferredSpaceType() == SpaceType.EV_CHARGING);
        assertTrue("Truck only LARGE", truck.canParkIn(SpaceType.LARGE) && !truck.canParkIn(SpaceType.STANDARD));

        // 2. 车牌校验器
        assertTrue("Valid blue plate", PlateValidator.isValid("粤B·A8821"));
        assertTrue("Valid green NEV plate", PlateValidator.isValid("沪AD12345"));
        assertTrue("Valid yellow plate", PlateValidator.isValid("苏A78912"));
        assertTrue("Invalid plate rejected", !PlateValidator.isValid("ABC123"));

        // 3. 临停计费策略测试（含免费时长、首小时、续时、单日封顶、新能源折扣、大型车）
        LocalDateTime t0 = LocalDate.now().atTime(9, 0);
        BillingResult bFree = billing.calculateFee(car, t0, t0.plusMinutes(25), null);
        assertEquals("Car 25min free", new BigDecimal("0.00"), bFree.getFinalFee());

        BillingResult bCar = billing.calculateFee(car, t0, t0.plusMinutes(145), null); // 3小时: 5 + 3*2 = 11
        assertEquals("Car 145min = 11.00", new BigDecimal("11.00"), bCar.getFinalFee());

        BillingResult bCap = billing.calculateFee(car, t0, t0.plusHours(20), null); // 封顶 40
        assertEquals("Car 20h cap = 40.00", new BigDecimal("40.00"), bCap.getFinalFee());

        BillingResult bNevFree = billing.calculateFee(nev, t0, t0.plusMinutes(55), null);
        assertEquals("NEV 55min free", new BigDecimal("0.00"), bNevFree.getFinalFee());

        BillingResult bNev = billing.calculateFee(nev, t0, t0.plusMinutes(180), null); // 3h -> 11 * 0.8 = 8.80
        assertEquals("NEV 180min = 8.80", new BigDecimal("8.80"), bNev.getFinalFee());

        BillingResult bTruck = billing.calculateFee(truck, t0, t0.plusMinutes(130), null); // 3h -> 10 + 6*2 = 22.00
        assertEquals("Truck 130min = 22.00", new BigDecimal("22.00"), bTruck.getFinalFee());

        // 4. 异常时间校验
        boolean caughtBadTime = false;
        try {
            billing.calculateFee(car, t0, t0.minusMinutes(10), null);
        } catch (InvalidBillingException e) {
            caughtBadTime = true;
        }
        assertTrue("Reject exit before entry", caughtBadTime);

        // 5. 月卡办理、入场、月卡抵扣出场
        MonthlyCard newCard = cards.issueCard("粤B99881", PlateType.BLUE, "CAR",
                "测试车主", "13800001111", "", CardType.MONTHLY, LocalDate.now(), new BigDecimal("300.00"), "单元测试");
        assertTrue("Card issued", newCard.getId() > 0);
        boolean dupCard = false;
        try {
            cards.issueCard("粤B99881", PlateType.BLUE, "CAR", "重复", "", "", CardType.MONTHLY, LocalDate.now(), BigDecimal.TEN, "");
        } catch (CardOperationException e) {
            dupCard = true;
        }
        assertTrue("Reject duplicate card", dupCard);

        ParkingRecord cardEntry = parking.vehicleEntry("粤B99881", PlateType.BLUE, "CAR", "", t0, "图片识别", 0.98, "");
        assertTrue("Monthly card entry flagged", cardEntry.isMonthlyCardUsed());
        ParkingRecord cardExit = parking.vehicleExit("粤B99881", t0.plusHours(5), PaymentMethod.WECHAT, "");
        assertEquals("Monthly card exit fee = 0.00", new BigDecimal("0.00"), cardExit.getFinalFee());
        assertTrue("Monthly card payment method", cardExit.getPaymentMethod() == PaymentMethod.MONTHLY_CARD);

        // 6. 重复入场与非法车牌异常
        ParkingRecord tempEntry = parking.vehicleEntry("京C55667", PlateType.BLUE, "CAR", "", t0, "手动录入", 1.0, "");
        boolean dupEntry = false;
        try {
            parking.vehicleEntry("京C55667", PlateType.BLUE, "CAR", "", t0.plusMinutes(5), "手动录入", 1.0, "");
        } catch (DuplicateEntryException e) {
            dupEntry = true;
        }
        assertTrue("Reject duplicate entry", dupEntry);

        boolean badPlate = false;
        try {
            parking.vehicleEntry("INVALID", PlateType.BLUE, "CAR", "", t0, "手动录入", 1.0, "");
        } catch (InvalidPlateException e) {
            badPlate = true;
        }
        assertTrue("Reject invalid plate", badPlate);

        ParkingRecord tempExit = parking.vehicleExit("京C55667", t0.plusMinutes(125), PaymentMethod.ALIPAY, "");
        assertEquals("Temp exit 125min = 11.00", new BigDecimal("11.00"), tempExit.getFinalFee());

        // 7. 车位释放确认 & 统计与 CSV 导出
        ParkingSpace released = parking.findSpaceByCode(tempEntry.getSpaceCode()).orElseThrow();
        assertTrue("Space released to FREE", released.getStatus() == SpaceStatus.FREE);

        DashboardStats ds = stats.computeStats(14);
        assertTrue("Dashboard stats initialized cleanly", ds.totalSpaces == 48 && ds.dailyRevenue.size() == 14);
        assertTrue("Clean DB has no mock cards", cards.getAllCards().size() == 1); // 仅本测试刚办的 1 张

        Path csvFile = tmpDir.resolve("export.csv");
        parking.exportRecordsCsv(parking.getAllRecords(), csvFile);
        assertTrue("CSV exported non-empty", Files.size(csvFile) > 200);

        // 8. 摄像头设备枚举 + 真实道路/车库照片 HyperLPR3 ONNX 端到端识别测试
        Path realDir = Path.of("resources/real_plates");
        CameraService cam = new CameraService();
        System.out.println("[INFO] 检测到本地摄像头设备数: " + cam.listDevices().size()
                + ", ffmpeg=" + cam.isFfmpegAvailable());

        com.parking.recognition.HyperLprPlateRecognizer lpr =
                new com.parking.recognition.HyperLprPlateRecognizer(Path.of("").toAbsolutePath());
        System.out.println("[INFO] HyperLPR3 ONNX 可用性: " + lpr.isAvailable());
        try (var stream = Files.list(realDir)) {
            List<Path> realPhotos = stream.filter(p -> {
                String n = p.getFileName().toString().toLowerCase();
                return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png");
            }).sorted().toList();
            int detectedPhotos = 0;
            for (Path p : realPhotos) {
                BufferedImage img = ImageIO.read(p.toFile());
                RecognitionResult res = lpr.recognize(img, "实拍测试");
                if (res.isSuccess()) detectedPhotos++;
                System.out.printf("  [LPR-REAL] %-20s 检出=%d 主车牌=%-9s %-2s 置信度=%.1f%% 耗时=%3dms %s%n",
                        p.getFileName().toString(),
                        res.getAllDetections().size(),
                        res.getPlateNumber(),
                        res.getPlateType().getLabel(),
                        res.getConfidence() * 100.0,
                        res.getLatencyMs(),
                        res.isSuccess() ? "✓" : "✗");
            }
            System.out.printf("[LPR-REAL] 真实照片检出率: %d / %d (%.1f%%)%n",
                    detectedPhotos, realPhotos.size(),
                    realPhotos.isEmpty() ? 0 : detectedPhotos * 100.0 / realPhotos.size());
            assertTrue("HyperLPR3 real photo detection == 100%",
                    !realPhotos.isEmpty() && detectedPhotos == realPhotos.size());
        } finally {
            lpr.shutdown();
        }

        // 清理临时测试库
        Files.deleteIfExists(csvFile);
        Files.deleteIfExists(dbPath);
        Files.deleteIfExists(tmpDir);

        System.out.printf("%n=== 测试结束：通过 %d 项，失败 %d 项 ===%n", passed, failed);
        if (failed > 0) System.exit(1);
    }

    private static void assertTrue(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.out.println("  [FAIL] " + name);
        }
    }

    private static void assertEquals(String name, BigDecimal expected, BigDecimal actual) {
        boolean eq = expected.compareTo(actual) == 0;
        if (eq) {
            passed++;
            System.out.println("  [PASS] " + name + " (" + actual + ")");
        } else {
            failed++;
            System.out.println("  [FAIL] " + name + " expected=" + expected + " actual=" + actual);
        }
    }
}
