package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.exception.InvalidBillingException;
import com.parking.model.*;
import com.parking.recognition.CameraDevice;
import com.parking.repository.DatabaseManager;
import com.parking.ui.UiComponents;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.BiConsumer;

/** 系统设置视图：计费规则、试算、基础配置、数据维护与审计日志。 */
public class SettingsView extends ScrollPane {

    private final AppContext ctx;
    private final BiConsumer<String, Boolean> toast;
    private final VBox container = new VBox(12);
    private final TableView<AuditLog> logTable = new TableView<>();

    public SettingsView(AppContext ctx, BiConsumer<String, Boolean> toast) {
        this.ctx = ctx; this.toast = toast;
        container.setPadding(new Insets(14, 18, 18, 18));
        setContent(container); setFitToWidth(true); setHbarPolicy(ScrollBarPolicy.NEVER);
        refresh();
    }

    public void refresh() {
        container.getChildren().setAll(buildRules(), buildSimulator(), buildConfig(), buildDbAndLogs());
    }

    private Node buildRules() {
        HBox row = new HBox(12);
        for (BillingRule rule : ctx.getBillingService().getAllRules()) {
            TextField[] fs = {
                    new TextField(String.valueOf(rule.getFreeMinutes())),
                    new TextField(rule.getFirstHourFee().toPlainString()),
                    new TextField(rule.getExtraHourFee().toPlainString()),
                    new TextField(rule.getDailyCap().toPlainString()),
                    new TextField(rule.getDiscountRate().toPlainString())
            };
            String[] ls = {"免费(分)", "首小时(元)", "续停/h(元)", "封顶(元)", "折扣系数"};
            GridPane gp = new GridPane(); gp.setHgap(8); gp.setVgap(6);
            for (int i = 0; i < ls.length; i++) {
                Label l = new Label(ls[i]); l.setMinWidth(74);
                gp.add(l, 0, i); gp.add(fs[i], 1, i); GridPane.setHgrow(fs[i], Priority.ALWAYS);
            }
            Button save = new Button("保存"); save.getStyleClass().addAll("btn-primary", "btn-sm"); save.setMaxWidth(Double.MAX_VALUE);
            save.setOnAction(e -> {
                try {
                    rule.setFreeMinutes(Integer.parseInt(fs[0].getText().trim()));
                    rule.setFirstHourFee(new BigDecimal(fs[1].getText().trim()));
                    rule.setExtraHourFee(new BigDecimal(fs[2].getText().trim()));
                    rule.setDailyCap(new BigDecimal(fs[3].getText().trim()));
                    rule.setDiscountRate(new BigDecimal(fs[4].getText().trim()));
                    ctx.getBillingService().saveRule(rule); ctx.notifyDataChanged(); toast.accept("已保存", false);
                } catch (NumberFormatException nfe) { UiComponents.showError(stage(), "格式错误", "请输入合法数字"); }
                catch (InvalidBillingException ex) { UiComponents.showError(stage(), "校验失败", ex.getMessage()); }
            });
            VBox card = new VBox(8, UiComponents.createCardHeader(rule.getRuleName(),
                    UiComponents.createBadge(rule.getVehicleType(), "#1F538D", "#EBF2FA")), gp, save);
            card.getStyleClass().add("card"); HBox.setHgrow(card, Priority.ALWAYS);
            row.getChildren().add(card);
        }
        return row;
    }

    private VBox buildSimulator() {
        ComboBox<String> vt = new ComboBox<>(FXCollections.observableArrayList("CAR", "NEV", "TRUCK")); vt.setValue("CAR");
        TextField minF = new TextField("145"); minF.setPrefWidth(80);
        CheckBox card = new CheckBox("月卡");
        Button calc = new Button("试算"); calc.getStyleClass().addAll("btn-success", "btn-sm");
        Label out = new Label("—"); out.setStyle("-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:12px;");
        calc.setOnAction(e -> {
            try {
                String code = vt.getValue();
                PlateType pt = "NEV".equals(code) ? PlateType.GREEN : ("TRUCK".equals(code) ? PlateType.YELLOW : PlateType.BLUE);
                BillingResult r = ctx.getBillingService().simulateFee(Vehicle.create(code, "粤T036XC", pt, "", "", ""),
                        Long.parseLong(minF.getText().trim()), card.isSelected());
                out.setText(String.format("¥%s  [%s]  %s", r.getFinalFee().toPlainString(), r.getStrategyName(), r.getExplanation()));
            } catch (Exception ex) { out.setText("错误：" + ex.getMessage()); }
        });
        HBox bar = new HBox(10, new Label("车型"), vt, new Label("分钟"), minF, card, calc, out);
        bar.setAlignment(Pos.CENTER_LEFT);
        VBox c = new VBox(8, UiComponents.createCardHeader("计费试算"), bar);
        c.getStyleClass().add("card"); return c;
    }

    private VBox buildConfig() {
        Map<String, String> all = ctx.getSettingsService().getAll();
        TextField lot = new TextField(all.getOrDefault("lot_name", "智慧星城地下停车场"));
        TextField dev = new TextField(all.getOrDefault("camera_device", "/dev/video0"));
        List<CameraDevice> devs = ctx.getCameraService().listDevices();
        Button save = new Button("保存"); save.getStyleClass().addAll("btn-primary", "btn-sm");
        save.setOnAction(e -> {
            ctx.getSettingsService().saveBatch(Map.of(
                    "lot_name", lot.getText().trim(),
                    "camera_device", dev.getText().trim()));
            ctx.notifyDataChanged(); toast.accept("已保存", false);
        });
        HBox row = new HBox(10, new Label("车场"), lot, new Label("设备"), dev, save);
        row.setAlignment(Pos.CENTER_LEFT); HBox.setHgrow(lot, Priority.ALWAYS);
        Label meta = new Label(String.format("%s | 本地设备:%d | ffmpeg:%s",
                ctx.getRecognizer().getEngineName(), devs.size(),
                ctx.getCameraService().isFfmpegAvailable() ? "OK" : "缺失"));
        meta.setStyle("-fx-font-size:11px;-fx-text-fill:#6B7280;");
        VBox c = new VBox(8, UiComponents.createCardHeader("基础与摄像头", meta), row);
        c.getStyleClass().add("card"); return c;
    }

    private VBox buildDbAndLogs() {
        Button bak = new Button("备份库"); bak.getStyleClass().addAll("btn-ghost", "btn-sm");
        bak.setOnAction(e -> {
            FileChooser fc = new FileChooser(); fc.setInitialFileName("parking_backup.db");
            File f = fc.showSaveDialog(stage()); if (f == null) return;
            try { ctx.getSettingsService().backupDatabase(f.toPath()); toast.accept("已备份", false); refreshLogs(); }
            catch (IOException ex) { UiComponents.showError(stage(), "备份失败", ex.getMessage()); }
        });
        Button clr = new Button("清空数据"); clr.getStyleClass().addAll("btn-danger", "btn-sm");
        clr.setOnAction(e -> {
            if (UiComponents.confirm(stage(), "清空数据", "清空记录、月卡、日志并复位车位 ?")) {
                ctx.getSettingsService().clearAllBusinessData(); ctx.notifyDataChanged(); toast.accept("已清空", false);
            }
        });
        Label path = new Label(ctx.getSettingsService().getDatabasePath().getFileName().toString());
        path.setStyle("-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:11px;-fx-text-fill:#6B7280;");
        logTable.getColumns().setAll(
                UiComponents.textCol("时间", 145, l -> l.getCreatedAt().format(DatabaseManager.DT_FMT)),
                UiComponents.textCol("模块", 72, AuditLog::getCategory),
                UiComponents.textCol("动作", 95, AuditLog::getAction),
                UiComponents.textCol("对象", 105, AuditLog::getTarget),
                UiComponents.textCol("详情", 380, AuditLog::getDetail));
        logTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        logTable.setPrefHeight(200);
        refreshLogs();
        VBox c = new VBox(8, UiComponents.createCardHeader("审计日志", path, bak, clr), logTable);
        c.getStyleClass().add("card"); return c;
    }

    private void refreshLogs() { logTable.setItems(FXCollections.observableArrayList(ctx.getSettingsService().getRecentLogs(60))); }
    private Stage stage() { return getScene() != null && getScene().getWindow() instanceof Stage st ? st : null; }
}
