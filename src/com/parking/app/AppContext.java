package com.parking.app;

import com.parking.recognition.CameraService;
import com.parking.recognition.HyperLprPlateRecognizer;
import com.parking.recognition.LicensePlateRecognizer;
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

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 应用程序上下文（轻量级依赖注入容器）：统一初始化数据库、仓库、业务服务、摄像头与车牌识别引擎。
 */
public class AppContext {

    private final Path baseDir;
    private final DatabaseManager dbManager;
    private final SpaceRepository spaceRepo;
    private final MonthlyCardRepository cardRepo;
    private final ParkingRecordRepository recordRepo;
    private final BillingRuleRepository ruleRepo;
    private final SettingsRepository settingsRepo;
    private final AuditLogRepository logRepo;

    private final SettingsService settingsService;
    private final BillingService billingService;
    private final MonthlyCardService cardService;
    private final ParkingService parkingService;
    private final StatisticsService statisticsService;
    private final CameraService cameraService;
    private final LicensePlateRecognizer recognizer;

    private final List<Runnable> dataChangeListeners = new ArrayList<>();

    public AppContext(Path baseDir) {
        this.baseDir = baseDir;
        Path dbPath = baseDir.resolve("data").resolve("parking.db");

        this.dbManager = new DatabaseManager(dbPath);
        this.dbManager.initialize();

        this.spaceRepo = new SpaceRepository(dbManager);
        this.cardRepo = new MonthlyCardRepository(dbManager);
        this.recordRepo = new ParkingRecordRepository(dbManager);
        this.ruleRepo = new BillingRuleRepository(dbManager);
        this.settingsRepo = new SettingsRepository(dbManager);
        this.logRepo = new AuditLogRepository(dbManager);

        this.settingsService = new SettingsService(settingsRepo, logRepo, dbManager);
        this.billingService = new BillingService(ruleRepo, logRepo);
        this.cardService = new MonthlyCardService(cardRepo, spaceRepo, logRepo);
        this.parkingService = new ParkingService(spaceRepo, recordRepo, logRepo, cardService, billingService, settingsService);
        this.statisticsService = new StatisticsService(parkingService, cardService);
        this.cameraService = new CameraService();
        this.recognizer = new HyperLprPlateRecognizer(baseDir);
    }

    public void shutdown() {
        cameraService.closeAllStreams();
        recognizer.shutdown();
    }

    public void onDataChanged(Runnable listener) {
        dataChangeListeners.add(listener);
    }

    public void notifyDataChanged() {
        parkingService.refreshCaches();
        billingService.reloadRules();
        for (Runnable r : dataChangeListeners) {
            r.run();
        }
    }

    public Path getBaseDir() { return baseDir; }
    public SettingsService getSettingsService() { return settingsService; }
    public BillingService getBillingService() { return billingService; }
    public MonthlyCardService getCardService() { return cardService; }
    public ParkingService getParkingService() { return parkingService; }
    public StatisticsService getStatisticsService() { return statisticsService; }
    public CameraService getCameraService() { return cameraService; }
    public LicensePlateRecognizer getRecognizer() { return recognizer; }
}
