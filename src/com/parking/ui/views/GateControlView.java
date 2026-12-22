package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.exception.ParkingException;
import com.parking.model.*;
import com.parking.recognition.*;
import com.parking.repository.DatabaseManager;
import com.parking.service.GateEvent;
import com.parking.ui.UiComponents;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.*;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * 双路道闸值守主页：默认启动本地摄像头常驻流，另提供答辩用演示流（实拍图库）与手动模式。
 */
public class GateControlView extends ScrollPane {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String MONO = "-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;";
    private static final String BARRIER_STRIPE = "-fx-background-color:linear-gradient(from 0px 0px to 24px 0px, repeat, #374151 0%, #374151 50%, #D97706 50%, #D97706 100%);";
    private static final double MOTION_TH = 3.2, SCENE_RESET_TH = 10.5;
    private static final long MIN_LPR_MS = 1200L, LATCH_RECHECK_MS = 12_000L, DEBOUNCE_MS = 20_000L;
    private static final Map<String, String> DEMO_PLATES = new LinkedHashMap<>();
    static {
        DEMO_PLATES.put("bj_B10515F.jpg", "京B10515F");   DEMO_PLATES.put("gd_parking_05.jpg", "粤T036XC");
        DEMO_PLATES.put("gd_parking_06.jpg", "粤CF62239"); DEMO_PLATES.put("gd_parking_08.jpg", "粤TJZ345");
        DEMO_PLATES.put("lifan_rear.jpg", "粤WM8927");     DEMO_PLATES.put("su_MF2685.jpg", "苏MF2685");
        DEMO_PLATES.put("sz_carpark_01.jpg", "粤BH92950"); DEMO_PLATES.put("truck_dongfeng.jpg", "沪DH2680");
    }

    private final AppContext ctx;
    private final BiConsumer<String, Boolean> toast;
    private final Random rnd = new Random();
    private final CheckBox autoPassCheck = new CheckBox("自动入场");
    private final Label statusSummary = new Label();
    private final Label engineBadge = UiComponents.createBadge("HyperLPR3 ONNX", "#1F538D", "#EBF2FA");
    private final LanePanel entryLane, exitLane;
    private final ListView<GateEvent> eventListView = new ListView<>();
    private final TableView<ParkingRecord> inParkTable = new TableView<>();
    private final Map<String, Long> recentHits = new ConcurrentHashMap<>();
    private final List<CameraDevice> devices;
    private Timeline clockTimeline, previewTimeline;
    private boolean shuttingDown, decisionDialogOpen;

    public GateControlView(AppContext ctx, BiConsumer<String, Boolean> toast) {
        this.ctx = ctx; this.toast = toast;
        this.devices = ctx.getCameraService().listDevices();
        this.entryLane = new LanePanel(true, "入口", !devices.isEmpty(), 0);
        this.exitLane = new LanePanel(false, "出口", devices.size() >= 2, 1);

        VBox root = new VBox(10, buildControlStrip(), buildDualLaneRow(), buildBottomConsole());
        root.setPadding(new Insets(12, 18, 18, 18));
        setContent(root); setFitToWidth(true); setHbarPolicy(ScrollBarPolicy.NEVER);
        refresh();
        appendEvent("系统", "", "已启动 · " + ctx.getRecognizer().getEngineName(), false);
        startLoops();
    }

    private Node buildControlStrip() {
        autoPassCheck.setSelected(false);
        autoPassCheck.setStyle("-fx-font-weight:bold;-fx-text-fill:#1A2028;-fx-font-size:12px;");
        statusSummary.setStyle(MONO + "-fx-font-size:11.5px;-fx-text-fill:#374151;");
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox bar = new HBox(12, autoPassCheck, sp, statusSummary, engineBadge);
        bar.setAlignment(Pos.CENTER_LEFT); bar.getStyleClass().add("card-tight");
        return bar;
    }

    private Node buildDualLaneRow() {
        HBox.setHgrow(entryLane.root, Priority.ALWAYS); HBox.setHgrow(exitLane.root, Priority.ALWAYS);
        entryLane.root.setMaxWidth(Double.MAX_VALUE); exitLane.root.setMaxWidth(Double.MAX_VALUE);
        return new HBox(12, entryLane.root, exitLane.root);
    }

    private Node buildBottomConsole() {
        eventListView.setPrefHeight(205);
        eventListView.setStyle("-fx-border-color:#CFD5DC;-fx-border-radius:2;-fx-background-color:#FAFBFC;");
        eventListView.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(GateEvent item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setStyle(""); return; }
                setText(item.formatLine());
                String c = item.warning() ? "#B45309" : "入口".equals(item.laneCode()) ? "#1F538D"
                        : "出口".equals(item.laneCode()) ? "#1B7F4E" : "#4B5563";
                setStyle(MONO + "-fx-font-size:11.5px;-fx-text-fill:" + c + ";-fx-padding:3 6;");
            }
        });
        Button clearBtn = smallGhostBtn("清空", () -> eventListView.getItems().clear());
        VBox logCard = new VBox(6, UiComponents.createCardHeader("事件流", clearBtn), eventListView);
        logCard.getStyleClass().add("card"); HBox.setHgrow(logCard, Priority.ALWAYS);

        TableColumn<ParkingRecord, Void> colAct = new TableColumn<>("出场");
        colAct.setPrefWidth(64);
        colAct.setCellFactory(c -> new TableCell<>() {
            private final Button btn = new Button("结算");
            {
                btn.getStyleClass().addAll("btn-success", "btn-sm");
                btn.setOnAction(e -> {
                    ParkingRecord r = getTableView().getItems().get(getIndex());
                    loadInParkToExit(r);
                    showAccessDecisionDialog(exitLane, r.getPlateNumber(), r.getPlateType(), 1.0, "在场记录", null);
                });
            }
            @Override protected void updateItem(Void item, boolean empty) { super.updateItem(item, empty); setGraphic(empty ? null : btn); }
        });
        inParkTable.getColumns().setAll(
                UiComponents.plateCol("车牌", 112, ParkingRecord::getPlateNumber, ParkingRecord::getPlateType),
                UiComponents.textCol("车位", 56, ParkingRecord::getSpaceCode),
                UiComponents.textCol("已停", 82, r -> r.getFormattedDuration(LocalDateTime.now())),
                UiComponents.textCol("类型", 58, r -> r.isMonthlyCardUsed() ? "月卡" : "临停"), colAct);
        inParkTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        inParkTable.setPrefHeight(205); inParkTable.setPlaceholder(new Label("无在场车辆"));
        inParkTable.getSelectionModel().selectedItemProperty().addListener((o, a, sel) -> { if (sel != null) loadInParkToExit(sel); });

        VBox parkCard = new VBox(6, UiComponents.createCardHeader("在场车辆"), inParkTable);
        parkCard.getStyleClass().add("card"); parkCard.setPrefWidth(415); parkCard.setMinWidth(385);
        return new HBox(12, logCard, parkCard);
    }

    private void startLoops() {
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            String ts = LocalDateTime.now().format(TS_FMT);
            entryLane.ovLeft.setText("入口 | " + ts); exitLane.ovLeft.setText("出口 | " + ts);
        }));
        clockTimeline.setCycleCount(Timeline.INDEFINITE); clockTimeline.play();
        previewTimeline = new Timeline(new KeyFrame(Duration.millis(100), e -> {
            if (!shuttingDown) { tickLivePreview(entryLane); tickLivePreview(exitLane); }
        }));
        previewTimeline.setCycleCount(Timeline.INDEFINITE); previewTimeline.play();
    }

    private void tickLivePreview(LanePanel lane) {
        if (!lane.running || !"本地摄".equals(lane.modeBox.getValue())) return;
        LocalCameraStream stream = lane.cameraStream;
        if (stream == null) { lane.ensureStreamAttached(); return; }
        String err = stream.getLastError();
        if (!stream.isRunning() && err != null && !err.isBlank() && !err.equals(lane.lastStreamErr)) {
            lane.lastStreamErr = err;
            String shortErr = firstLineErr(err);
            lane.setOverlayState("设备异常"); lane.statusHint.setText("中断：" + shortErr);
            appendEvent(lane.laneCode, "", "摄像头中断：" + shortErr, true);
            return;
        }
        LocalCameraStream.FramePacket pkt = stream.getLatestFrame();
        if (pkt == null || pkt.seq() == lane.lastSeq) return;
        lane.lastSeq = pkt.seq();
        BufferedImage frame = pkt.image();
        double motion = LocalCameraStream.computeMotionScore(frame, lane.lastAnalyzed);
        lane.monitorView.setImage(UiComponents.toFxImage(
                (lane.latchedPlate != null && !lane.lastDetections.isEmpty() && motion < SCENE_RESET_TH)
                        ? HyperLprPlateRecognizer.annotateAllDetections(frame, lane.lastDetections, 0) : frame));
        if (lane.latchedPlate != null && motion >= SCENE_RESET_TH) { lane.resetLatch(); lane.setOverlayState("画面变动"); }
        long now = System.currentTimeMillis();
        if (lane.busy || decisionDialogOpen || now - lane.lastLprMs < MIN_LPR_MS) return;
        if (lane.latchedPlate != null && now - lane.latchedAtMs < LATCH_RECHECK_MS) {
            lane.setOverlayState("锁定 " + PlateValidator.formatForDisplay(lane.latchedPlate)); return;
        }
        if (lane.lastAnalyzed != null && motion < MOTION_TH) {
            if (lane.latchedPlate == null) lane.setOverlayState("静止"); return;
        }
        lane.lastAnalyzed = frame; lane.lastLprMs = now;
        runRecognition(lane, frame, "本地摄像头", false);
    }

    private void runRecognition(LanePanel lane, BufferedImage frame, String source, boolean forceManual) {
        if (lane.busy) return;
        lane.busy = true; lane.setOverlayState("识别中");
        runDaemon(() -> {
            LicensePlateRecognizer rec = ctx.getRecognizer();
            RecognitionResult res = rec.isAvailable() ? rec.recognize(frame, source)
                    : RecognitionResult.failure(source, rec.getEngineName(), 0, frame, "识别环境不可用");
            Platform.runLater(() -> {
                lane.busy = false;
                if (!res.isSuccess() || res.getAllDetections().isEmpty()) {
                    if (lane.latchedPlate != null && ++lane.missCount >= 2) {
                        appendEvent(lane.laneCode, PlateValidator.formatForDisplay(lane.latchedPlate), "车辆驶离，解除锁定", false);
                        lane.resetLatch();
                    }
                    lane.setOverlayState("未检出");
                    if (forceManual) {
                        lane.monitorView.setImage(UiComponents.toFxImage(res.getAnnotatedImage()));
                        lane.statusHint.setText(res.getMessage());
                    }
                    return;
                }
                lane.missCount = 0;
                String plate = PlateValidator.normalize(res.getPlateNumber());
                lane.lastDetections = res.getAllDetections();
                lane.latchedAtMs = System.currentTimeMillis();
                if (!forceManual && plate.equals(lane.latchedPlate)) {
                    lane.setOverlayState("锁定 " + PlateValidator.formatForDisplay(plate)); return;
                }
                lane.latchedPlate = plate;
                handleResult(lane, res, forceManual);
            });
        });
    }

    private void handleResult(LanePanel lane, RecognitionResult res, boolean ignoreDebounce) {
        engineBadge.setText(res.getEngineName());
        var target = res.getAllDetections().get(0);
        lane.monitorView.setImage(UiComponents.toFxImage(res.getAnnotatedImage()));
        lane.cropView.setImage(UiComponents.toFxImage(target.croppedPlateImage()));
        lane.plateInput.setText(target.plateNumber());
        lane.lastPlateType = target.plateType();
        lane.metaLabel.setText(String.format("%s · %.1f%% · %dms", target.plateType().getLabel(), target.confidence() * 100.0, res.getLatencyMs()));
        lane.setOverlayState(PlateValidator.formatForDisplay(target.plateNumber()));

        String norm = PlateValidator.normalize(target.plateNumber());
        if (!ignoreDebounce && !lane.isEntry && ctx.getParkingService().findActiveRecord(norm).isEmpty()) {
            lane.statusHint.setText("未在场内：" + PlateValidator.formatForDisplay(norm)); return;
        }
        String key = lane.laneCode + ":" + norm;
        long now = System.currentTimeMillis();
        Long last = recentHits.get(key);
        if (!ignoreDebounce && last != null && now - last < DEBOUNCE_MS) return;
        recentHits.put(key, now);

        if (autoPassCheck.isSelected()) {
            if (lane.isEntry) executeEntry(norm, target.plateType(), res.getSourceLabel(), target.confidence());
            else executeAutoExit(norm);
        } else {
            lane.updateHint();
            appendEvent(lane.laneCode, PlateValidator.formatForDisplay(norm),
                    String.format("%s %.1f%% 待确认", target.plateType().getLabel(), target.confidence() * 100.0), false);
            showAccessDecisionDialog(lane, norm, target.plateType(), target.confidence(), res.getSourceLabel(), target.croppedPlateImage());
        }
    }

    private void showAccessDecisionDialog(LanePanel lane, String plate, PlateType pType,
                                          double conf, String source, BufferedImage cropImg) {
        if (decisionDialogOpen || shuttingDown) return;
        decisionDialogOpen = true;
        try {
            Dialog<String> dlg = new Dialog<>();
            if (getStage() != null) dlg.initOwner(getStage());
            dlg.setTitle(lane.laneCode + "确认");
            ButtonType approve = new ButtonType(lane.isEntry ? "准入" : "准出放行", ButtonBar.ButtonData.OK_DONE);
            ButtonType expel = new ButtonType("驱逐", ButtonBar.ButtonData.OTHER);
            dlg.getDialogPane().getButtonTypes().addAll(approve, expel);

            HBox head = new HBox(10); head.setAlignment(Pos.CENTER_LEFT);
            if (cropImg != null) {
                ImageView iv = new ImageView(UiComponents.toFxImage(cropImg));
                iv.setFitHeight(42); iv.setFitWidth(145); iv.setPreserveRatio(true);
                StackPane frame = new StackPane(iv);
                frame.setStyle("-fx-background-color:#111519;-fx-padding:3;-fx-border-color:#2A323B;-fx-border-width:1;");
                head.getChildren().add(frame);
            }
            head.getChildren().add(new VBox(4, UiComponents.createPlateChip(plate, pType, true),
                    new Label(String.format("%s · %s · %.1f%%", lane.laneCode, pType.getLabel(), conf * 100.0))));

            String vType = vTypeOf(pType), vLabel = "NEV".equals(vType) ? "新能源车" : ("TRUCK".equals(vType) ? "大型货车" : "小型汽车");
            Label info = new Label(); info.setWrapText(true); info.setMaxWidth(Double.MAX_VALUE);
            info.setStyle("-fx-background-color:#F3F5F7;-fx-border-color:#CFD5DC;-fx-border-width:1;-fx-padding:9;-fx-font-size:12px;");
            VBox body = new VBox(10, head, info); body.setPadding(new Insets(10)); body.setPrefWidth(400);
            ComboBox<PaymentMethod> payBox = new ComboBox<>();

            if (lane.isEntry) {
                Optional<ParkingRecord> inPark = ctx.getParkingService().findActiveRecord(plate);
                Optional<MonthlyCard> card = ctx.getCardService().findValidCardForDate(plate, LocalDate.now());
                String rec = ctx.getParkingService().suggestSpace(Vehicle.create(vType, plate, pType, "", "", ""))
                        .map(ParkingSpace::getCode).orElse("无空位");
                info.setText(inPark.isPresent() ? String.format("车型：%s | 已在场 [%s]", vLabel, inPark.get().getSpaceCode())
                        : String.format("车型：%s | 来源：%s\n身份：%s\n车位：%s", vLabel, source,
                        card.isPresent() ? ("月卡 · " + card.get().getOwnerName()) : "临停", rec));
            } else {
                Optional<ParkingRecord> opt = ctx.getParkingService().findActiveRecord(plate);
                if (opt.isEmpty()) info.setText("车型：" + vLabel + "\n无在场记录");
                else fillExitDialog(opt.get(), plate, info, payBox, body);
            }

            dlg.getDialogPane().setContent(body);
            Node okBtn = dlg.getDialogPane().lookupButton(approve), expBtn = dlg.getDialogPane().lookupButton(expel);
            if (okBtn != null) okBtn.getStyleClass().add(lane.isEntry ? "btn-primary" : "btn-success");
            if (expBtn != null) expBtn.getStyleClass().add("btn-danger");
            dlg.setResultConverter(btn -> btn == approve ? "APPROVE" : (btn == expel ? "EXPEL" : null));

            if ("APPROVE".equals(dlg.showAndWait().orElse("EXPEL"))) {
                if (lane.isEntry) executeEntry(plate, pType, source, conf);
                else completeExitWithReceipt(plate, payBox.getValue());
            } else {
                lane.setBarrier(false);
                lane.statusHint.setText("已驱逐 " + PlateValidator.formatForDisplay(plate));
                appendEvent(lane.laneCode, PlateValidator.formatForDisplay(plate), "已驱逐", true);
                toast.accept(lane.laneCode + "已驱逐", true);
            }
        } finally { decisionDialogOpen = false; }
    }

    private void fillExitDialog(ParkingRecord r, String plate, Label info, ComboBox<PaymentMethod> payBox, VBox body) {
        try {
            BillingResult b = ctx.getParkingService().previewExitFee(plate, LocalDateTime.now());
            info.setText(String.format("车位：%s | 入场：%s\n时长：%s | %s\n应收：¥%s（原价 ¥%s / 抵扣 ¥%s）",
                    r.getSpaceCode(), r.getEntryTime().format(DatabaseManager.DT_FMT),
                    ParkingRecord.formatMinutes(b.getDurationMinutes()), b.getStrategyName(),
                    b.getFinalFee().toPlainString(), b.getBaseFee().toPlainString(), b.getDiscountFee().toPlainString()));
            if (b.isMonthlyCardApplied() || b.getFinalFee().signum() == 0) {
                PaymentMethod pm = b.isMonthlyCardApplied() ? PaymentMethod.MONTHLY_CARD : PaymentMethod.FREE;
                payBox.setItems(FXCollections.observableArrayList(pm)); payBox.setValue(pm); payBox.setDisable(true);
            } else {
                payBox.setItems(FXCollections.observableArrayList(PaymentMethod.WECHAT, PaymentMethod.ALIPAY, PaymentMethod.CASH));
                payBox.setValue(PaymentMethod.WECHAT);
            }
            payBox.setMaxWidth(Double.MAX_VALUE); body.getChildren().addAll(new Label("支付"), payBox);
        } catch (ParkingException ex) { info.setText(ex.getMessage()); }
    }

    private void executeEntry(String plate, PlateType pType, String src, double conf) {
        if (ctx.getParkingService().findActiveRecord(plate).isPresent()) { entryLane.statusHint.setText("已在场内"); return; }
        try {
            ParkingRecord rec = ctx.getParkingService().vehicleEntry(plate, pType, vTypeOf(pType), "", LocalDateTime.now(), src, conf, "道闸入场");
            entryLane.statusHint.setText("已入 -> " + rec.getSpaceCode()); entryLane.liftBarrierTemporary(3200);
            appendEvent("入口", PlateValidator.formatForDisplay(rec.getPlateNumber()), "-> " + rec.getSpaceCode() + " 抬杆", false);
            ctx.notifyDataChanged();
        } catch (ParkingException ex) {
            entryLane.statusHint.setText(ex.getMessage());
            appendEvent("入口", PlateValidator.formatForDisplay(plate), ex.getMessage(), true);
        }
    }

    private void executeAutoExit(String plate) {
        if (ctx.getParkingService().findActiveRecord(plate).isEmpty()) return;
        try {
            LocalDateTime out = LocalDateTime.now();
            BillingResult b = ctx.getParkingService().previewExitFee(plate, out);
            PaymentMethod pay = b.isMonthlyCardApplied() ? PaymentMethod.MONTHLY_CARD
                    : (b.getFinalFee().signum() == 0 ? PaymentMethod.FREE : (rnd.nextBoolean() ? PaymentMethod.WECHAT : PaymentMethod.ALIPAY));
            finishExit(ctx.getParkingService().vehicleExit(plate, out, pay, "自动放行"));
        } catch (ParkingException ex) {
            exitLane.statusHint.setText(ex.getMessage());
            appendEvent("出口", PlateValidator.formatForDisplay(plate), ex.getMessage(), true);
        }
    }

    private void completeExitWithReceipt(String plate, PaymentMethod pm) {
        if (ctx.getParkingService().findActiveRecord(plate).isEmpty()) return;
        try {
            LocalDateTime out = LocalDateTime.now();
            BillingResult b = ctx.getParkingService().previewExitFee(plate, out);
            ParkingRecord done = ctx.getParkingService().vehicleExit(plate, out, pm == null ? PaymentMethod.WECHAT : pm, "确认放行");
            finishExit(done);
            UiComponents.showReceiptDialog(getStage(), "凭条", String.format(
                    "%s\n单号：%s\n车牌：%s | 车位：%s\n入场：%s\n出场：%s\n时长：%s（%d小时）\n实收：¥%s（%s）\n%s",
                    ctx.getSettingsService().get("lot_name", "停车场"), done.getRecordNo(),
                    PlateValidator.formatForDisplay(done.getPlateNumber()), done.getSpaceCode(),
                    done.getEntryTime().format(DatabaseManager.DT_FMT), done.getExitTime().format(DatabaseManager.DT_FMT),
                    ParkingRecord.formatMinutes(done.getDurationMinutes()), b.getBillableHours(),
                    done.getFinalFee().toPlainString(), done.getPaymentMethod().getLabel(), b.getExplanation()));
        } catch (ParkingException ex) { UiComponents.showError(getStage(), "放行失败", ex.getMessage()); }
    }

    private void finishExit(ParkingRecord done) {
        String fee = done.isMonthlyCardUsed() ? "月卡 ¥0" : "¥" + done.getFinalFee().toPlainString() + " " + done.getPaymentMethod().getLabel();
        exitLane.statusHint.setText("已放行 " + done.getSpaceCode() + " | " + fee); exitLane.liftBarrierTemporary(3200);
        appendEvent("出口", PlateValidator.formatForDisplay(done.getPlateNumber()), fee + " 释放 " + done.getSpaceCode(), false);
        ctx.notifyDataChanged();
    }

    private void loadInParkToExit(ParkingRecord r) {
        exitLane.plateInput.setText(r.getPlateNumber()); exitLane.lastPlateType = r.getPlateType(); exitLane.updateHint();
    }

    private void appendEvent(String lane, String plate, String msg, boolean warn) {
        Platform.runLater(() -> {
            eventListView.getItems().add(0, new GateEvent(LocalDateTime.now(), lane, plate, msg, warn));
            if (eventListView.getItems().size() > 80) eventListView.getItems().remove(80, eventListView.getItems().size());
        });
    }

    public void refresh() {
        List<ParkingRecord> active = ctx.getParkingService().getActiveRecords();
        inParkTable.setItems(FXCollections.observableArrayList(active));
        long free = ctx.getParkingService().getAllSpaces().stream().filter(s -> s.getStatus() == SpaceStatus.FREE).count();
        statusSummary.setText(String.format("在场 %d | 余位 %d/%d", active.size(), free, ctx.getParkingService().getAllSpaces().size()));
        engineBadge.setText(ctx.getRecognizer().getEngineName());
        entryLane.updateHint(); exitLane.updateHint();
    }

    public void stopAutoCapture() {
        shuttingDown = true;
        if (clockTimeline != null) clockTimeline.stop();
        if (previewTimeline != null) previewTimeline.stop();
        entryLane.stopDemoTimer(); exitLane.stopDemoTimer();
        entryLane.detachStream(); exitLane.detachStream();
    }

    private void triggerDemoShot(LanePanel lane, boolean manual) {
        if (shuttingDown || (!manual && (!lane.running || !"演示流".equals(lane.modeBox.getValue())))) return;
        if (lane.busy || (!manual && decisionDialogOpen)) { if (!manual) lane.scheduleNextDemo(false); return; }
        Path dir = ctx.getBaseDir().resolve("resources").resolve("real_plates");
        List<File> list = new ArrayList<>();
        DEMO_PLATES.forEach((name, plate) -> {
            File f = dir.resolve(name).toFile();
            boolean inPark = ctx.getParkingService().findActiveRecord(plate).isPresent();
            if (f.isFile() && (lane.isEntry ? !inPark : inPark)) list.add(f);
        });
        if (list.isEmpty() && lane.isEntry) {
            DEMO_PLATES.keySet().forEach(n -> { File f = dir.resolve(n).toFile(); if (f.isFile()) list.add(f); });
        }
        if (list.isEmpty()) {
            lane.statusHint.setText(lane.isEntry ? "缺少演示图库" : "演示流：无匹配在场车");
            if (!manual && !lane.isEntry) lane.scheduleNextDemo(false);
            return;
        }
        File chosen = list.get(rnd.nextInt(list.size()));
        lane.setOverlayState("演示抓拍");
        runDaemon(() -> {
            try {
                BufferedImage img = ImageIO.read(chosen);
                Platform.runLater(() -> {
                    if (shuttingDown) return;
                    if (img != null) runRecognition(lane, img, "演示流", manual);
                    if (!manual && lane.running && "演示流".equals(lane.modeBox.getValue())) lane.scheduleNextDemo(false);
                });
            } catch (IOException ex) { Platform.runLater(() -> lane.statusHint.setText("读图失败：" + ex.getMessage())); }
        });
    }

    private static String vTypeOf(PlateType pt) { return pt == PlateType.GREEN ? "NEV" : (pt == PlateType.YELLOW ? "TRUCK" : "CAR"); }
    private static String firstLineErr(String err) {
        if (err == null || err.isBlank()) return "未知错误";
        String s = err.strip().replaceAll("\\s+", " ");
        int idx = s.indexOf("Error opening");
        if (idx >= 0) s = s.substring(idx);
        return s.length() > 48 ? s.substring(0, 48) + "…" : s;
    }
    private static String pillCss(String fg, String bg, String border) {
        return "-fx-text-fill:" + fg + ";-fx-background-color:" + bg + (border == null ? "" : ";-fx-border-color:" + border + ";-fx-border-width:0.8")
                + ";-fx-padding:1.5 6;-fx-font-size:10.5px;-fx-font-weight:bold;";
    }
    private static Button smallGhostBtn(String text, Runnable onClick) {
        Button b = new Button(text); b.getStyleClass().addAll("btn-ghost", "btn-sm"); b.setOnAction(e -> onClick.run()); return b;
    }
    private static void runDaemon(Runnable r) { Thread t = new Thread(r); t.setDaemon(true); t.start(); }
    private Stage getStage() { return getScene() != null && getScene().getWindow() instanceof Stage s ? s : null; }

    private class LanePanel {
        final boolean isEntry;
        final String laneCode;
        boolean running = true;
        volatile boolean busy;
        PlateType lastPlateType = PlateType.BLUE;
        LocalCameraStream cameraStream;
        String attachedPath, latchedPlate, lastStreamErr = "";
        long lastSeq = -1, lastLprMs, latchedAtMs;
        BufferedImage lastAnalyzed;
        int missCount;
        List<RecognitionResult.DetectedPlate> lastDetections = List.of();
        PauseTransition barrierTimer, demoTimer;

        final VBox root = new VBox(7);
        final ComboBox<String> modeBox = new ComboBox<>(FXCollections.observableArrayList("本地摄", "演示流", "手动"));
        final ComboBox<CameraDevice> devBox = new ComboBox<>(FXCollections.observableArrayList(devices));
        final Label streamBadge = new Label(), barrierBadge = new Label(), barrierCaption = new Label();
        final Region barrierStripe = new Region();
        final ImageView monitorView = new ImageView(), cropView = new ImageView();
        final Label ovLeft = new Label(), ovRight = new Label("待机");
        final TextField plateInput = new TextField();
        final Label metaLabel = new Label("—"), statusHint = new Label("待机");
        final Button pauseBtn;

        LanePanel(boolean isEntry, String laneCode, boolean startLocal, int devIdx) {
            this.isEntry = isEntry; this.laneCode = laneCode;
            String accent = isEntry ? "#1F538D" : "#1B7F4E";
            Label title = new Label(laneCode); title.setStyle("-fx-font-size:14px;-fx-font-weight:bold;");
            modeBox.setValue(startLocal ? "本地摄" : "手动");
            modeBox.setPrefWidth(114); modeBox.setMinWidth(108);
            if (!devices.isEmpty()) devBox.setValue(devices.get(Math.min(devIdx, devices.size() - 1)));
            devBox.setPrefWidth(175); devBox.setMinWidth(130);
            devBox.setVisible(startLocal); devBox.setManaged(startLocal);
            modeBox.setOnAction(e -> onModeChanged());
            devBox.setOnAction(e -> { if ("本地摄".equals(modeBox.getValue())) { detachStream(); resetLatch(); ensureStreamAttached(); } });

            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            HBox header = new HBox(7, title, modeBox, devBox, sp, streamBadge, barrierBadge); header.setAlignment(Pos.CENTER_LEFT);

            monitorView.setPreserveRatio(true); monitorView.setFitWidth(510); monitorView.setFitHeight(270);
            String ovCss = "-fx-background-color:rgba(17,21,25,0.78);" + MONO + "-fx-font-size:10px;-fx-padding:2 7;";
            ovLeft.setStyle(ovCss + "-fx-text-fill:#E5E7EB;"); ovRight.setStyle(ovCss + "-fx-text-fill:#4ADE80;");
            StackPane.setAlignment(ovLeft, Pos.TOP_LEFT); StackPane.setMargin(ovLeft, new Insets(6, 0, 0, 6));
            StackPane.setAlignment(ovRight, Pos.TOP_RIGHT); StackPane.setMargin(ovRight, new Insets(6, 6, 0, 0));
            StackPane viewport = new StackPane(monitorView, ovLeft, ovRight);
            viewport.getStyleClass().add("cam-monitor");
            viewport.setMinHeight(248); viewport.setPrefHeight(272); viewport.setMaxWidth(Double.MAX_VALUE);

            barrierStripe.setMinHeight(5); barrierStripe.setPrefHeight(5); HBox.setHgrow(barrierStripe, Priority.ALWAYS);
            HBox barrierRow = new HBox(8, barrierCaption, barrierStripe);
            barrierRow.setAlignment(Pos.CENTER_LEFT); barrierRow.setPadding(new Insets(3, 6, 3, 6));
            barrierRow.setStyle("-fx-background-color:#F3F5F7;-fx-border-color:#DCE1E7;-fx-border-width:1;");

            cropView.setPreserveRatio(true); cropView.setFitHeight(40); cropView.setFitWidth(145);
            StackPane cropBox = new StackPane(cropView); cropBox.setMinSize(150, 46); cropBox.setPrefSize(150, 46);
            cropBox.setStyle("-fx-background-color:#111519;-fx-border-color:#2A323B;-fx-border-width:1;");

            plateInput.setPromptText("车牌号"); plateInput.setPrefWidth(138);
            plateInput.setStyle(MONO + "-fx-font-size:16px;-fx-font-weight:bold;-fx-padding:3 8;");
            plateInput.textProperty().addListener((o, a, b) -> updateHint());
            metaLabel.setStyle(MONO + "-fx-font-size:10.5px;-fx-text-fill:#4B5563;");
            statusHint.setStyle("-fx-font-size:11.5px;-fx-font-weight:bold;-fx-text-fill:" + accent + ";");
            statusHint.setTextOverrun(OverrunStyle.ELLIPSIS); statusHint.setMaxWidth(Double.MAX_VALUE);
            HBox topMeta = new HBox(8, plateInput, metaLabel); topMeta.setAlignment(Pos.CENTER_LEFT);
            VBox infoCol = new VBox(2, topMeta, statusHint); HBox.setHgrow(infoCol, Priority.ALWAYS); infoCol.setMinWidth(0);
            HBox readout = new HBox(10, cropBox, infoCol); readout.setAlignment(Pos.CENTER_LEFT);

            Button importBtn = smallGhostBtn("导入", this::importImage);
            Button snapBtn = smallGhostBtn("抓拍", this::snapNow);
            pauseBtn = smallGhostBtn("暂停", this::togglePause);

            root.getChildren().addAll(header, viewport, barrierRow, readout, new HBox(6, importBtn, snapBtn, pauseBtn));
            root.getStyleClass().add("card");
            root.setStyle("-fx-border-color:" + accent + " #CFD5DC #CFD5DC #CFD5DC;-fx-border-width:2 1 1 1;");
            setBarrier(false); updateStreamBadge();
            ovLeft.setText(laneCode + " | " + LocalDateTime.now().format(TS_FMT));
            if (startLocal) ensureStreamAttached();
        }

        private void onModeChanged() {
            String m = modeBox.getValue();
            boolean local = "本地摄".equals(m), demo = "演示流".equals(m);
            devBox.setVisible(local); devBox.setManaged(local);
            resetLatch(); stopDemoTimer();
            if (local) ensureStreamAttached();
            else {
                detachStream();
                if (demo && running) {
                    setOverlayState("演示流"); statusHint.setText("演示流运行中");
                    appendEvent(laneCode, "", "已切换演示流", false); scheduleNextDemo(true);
                } else { setOverlayState("待机"); statusHint.setText("待机"); }
            }
            updateStreamBadge();
        }

        private void importImage() {
            FileChooser fc = new FileChooser(); fc.setTitle("导入 " + laneCode + " 图片");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("图片", "*.jpg", "*.jpeg", "*.png", "*.bmp"));
            File f = fc.showOpenDialog(getStage());
            if (f == null) return;
            try { BufferedImage img = ImageIO.read(f); if (img != null) runRecognition(this, img, "本地图片", true); }
            catch (IOException ex) { toast.accept("读取失败：" + ex.getMessage(), true); }
        }

        private void snapNow() {
            String m = modeBox.getValue();
            if ("本地摄".equals(m)) {
                ensureStreamAttached();
                LocalCameraStream.FramePacket pkt = cameraStream == null ? null : cameraStream.getLatestFrame();
                if (pkt != null) { latchedPlate = null; runRecognition(this, pkt.image(), "本地摄像头", true); }
                else statusHint.setText("等待首帧");
            } else if ("演示流".equals(m)) { latchedPlate = null; triggerDemoShot(this, true); }
            else statusHint.setText("请点导入或切流");
        }

        private void togglePause() {
            running = !running; pauseBtn.setText(running ? "暂停" : "恢复");
            String m = modeBox.getValue();
            if ("本地摄".equals(m)) { if (running) ensureStreamAttached(); else detachStream(); }
            else if ("演示流".equals(m)) { if (running) scheduleNextDemo(true); else stopDemoTimer(); }
            updateStreamBadge();
        }

        void ensureStreamAttached() {
            CameraDevice dev = devBox.getValue();
            if (dev == null) { setOverlayState("无设备"); return; }
            if (dev.getPath().equals(attachedPath) && cameraStream != null && cameraStream.isRunning()) return;
            detachStream(); lastStreamErr = "";
            try {
                cameraStream = ctx.getCameraService().acquireStream(dev.getPath());
                attachedPath = dev.getPath(); lastSeq = -1;
                setOverlayState("连接中"); appendEvent(laneCode, "", "已连接 " + dev.getPath(), false);
            } catch (IOException ex) {
                cameraStream = null; attachedPath = null;
                setOverlayState("连接失败"); statusHint.setText(ex.getMessage());
                appendEvent(laneCode, "", ex.getMessage(), true);
            }
        }

        void detachStream() { if (attachedPath != null) ctx.getCameraService().releaseStream(attachedPath); attachedPath = null; cameraStream = null; lastSeq = -1; }
        void resetLatch() { lastAnalyzed = null; latchedPlate = null; latchedAtMs = 0; missCount = 0; lastDetections = List.of(); lastLprMs = 0; }
        void scheduleNextDemo(boolean immediate) {
            stopDemoTimer();
            if (shuttingDown || !running || !"演示流".equals(modeBox.getValue())) return;
            long delay = immediate ? 1200L : (isEntry ? 7500L + rnd.nextInt(5500) : 10_500L + rnd.nextInt(6500));
            demoTimer = new PauseTransition(Duration.millis(delay));
            demoTimer.setOnFinished(e -> triggerDemoShot(this, false)); demoTimer.play();
        }
        void stopDemoTimer() { if (demoTimer != null) { demoTimer.stop(); demoTimer = null; } }
        void setOverlayState(String s) { ovRight.setText(s); }

        void updateStreamBadge() {
            String m = modeBox.getValue();
            if (running && "本地摄".equals(m)) { streamBadge.setText("● 运行"); streamBadge.setStyle(pillCss("#14633C", "#EDF7F1", "#1B7F4E")); }
            else if (running && "演示流".equals(m)) { streamBadge.setText("● 演示"); streamBadge.setStyle(pillCss("#92400E", "#FEF3C7", "#D97706")); }
            else { streamBadge.setText("手动".equals(m) ? "○ 手动" : "○ 暂停"); streamBadge.setStyle(pillCss("#4B5563", "#F3F4F6", "#9CA3AF")); }
        }

        void liftBarrierTemporary(long ms) {
            setBarrier(true);
            if (barrierTimer != null) barrierTimer.stop();
            barrierTimer = new PauseTransition(Duration.millis(ms));
            barrierTimer.setOnFinished(e -> setBarrier(false)); barrierTimer.play();
        }

        void setBarrier(boolean open) {
            barrierBadge.setText(open ? "抬杆" : "落杆");
            barrierBadge.setStyle(open ? pillCss("#FFFFFF", "#1B7F4E", null) : pillCss("#374151", "#E5E7EB", "#BFC7D1"));
            barrierCaption.setText(open ? "闸机：╱ 抬杆" : "闸机：━━━ 落杆");
            barrierCaption.setStyle(MONO + "-fx-font-size:10.5px;-fx-font-weight:bold;-fx-text-fill:" + (open ? "#14633C;" : "#4B5563;"));
            barrierStripe.setStyle(open ? "-fx-background-color:#1B7F4E;" : BARRIER_STRIPE);
        }

        void updateHint() {
            String plate = PlateValidator.normalize(plateInput.getText());
            if (!PlateValidator.isValid(plate)) return;
            Optional<ParkingRecord> act = ctx.getParkingService().findActiveRecord(plate);
            if (isEntry) {
                if (act.isPresent()) { statusHint.setText("已在场 [" + act.get().getSpaceCode() + "]"); return; }
                Optional<MonthlyCard> card = ctx.getCardService().findValidCardForDate(plate, LocalDate.now());
                PlateType pt = PlateValidator.resolvePlateType(plate, lastPlateType);
                String sp = ctx.getParkingService().suggestSpace(Vehicle.create(vTypeOf(pt), plate, pt, "", "", ""))
                        .map(ParkingSpace::getCode).orElse("无空位");
                statusHint.setText((card.isPresent() ? "月卡 -> " : "临停 -> ") + sp);
            } else if (act.isEmpty()) {
                statusHint.setText("未在场");
            } else {
                try {
                    BillingResult b = ctx.getParkingService().previewExitFee(plate, LocalDateTime.now());
                    statusHint.setText((b.isMonthlyCardApplied() ? "月卡 ¥0" : "¥" + b.getFinalFee().toPlainString()) + " | " + act.get().getSpaceCode());
                } catch (ParkingException ignored) {}
            }
        }
    }
}
