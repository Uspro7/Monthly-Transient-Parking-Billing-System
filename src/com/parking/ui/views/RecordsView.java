package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.model.*;
import com.parking.recognition.PlateValidator;
import com.parking.repository.DatabaseManager;
import com.parking.ui.UiComponents;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.BiConsumer;

/** 通行与收费台账视图。 */
public class RecordsView extends VBox {

    private final AppContext ctx;
    private final BiConsumer<String, Boolean> toast;
    private String tab = "ALL";
    private final TextField search = new TextField();
    private final ComboBox<String> vtFilter = new ComboBox<>(FXCollections.observableArrayList("全部", "小型汽车", "新能源车", "大型货车"));
    private final TableView<ParkingRecord> table = new TableView<>();
    private final Label count = new Label();
    private List<ParkingRecord> shown = List.of();

    public RecordsView(AppContext ctx, BiConsumer<String, Boolean> toast) {
        this.ctx = ctx; this.toast = toast;
        setSpacing(10); setPadding(new Insets(14, 18, 18, 18));

        ToggleGroup tg = new ToggleGroup(); HBox tabs = new HBox(4);
        for (String[] it : new String[][]{{"全部", "ALL"}, {"在场", "IN_PARK"}, {"已完成", "COMPLETED"}, {"作废", "CANCELLED"}}) {
            ToggleButton tb = new ToggleButton(it[0]); tb.setToggleGroup(tg); tb.getStyleClass().add("pill-toggle");
            if ("ALL".equals(it[1])) { tb.setSelected(true); tb.getStyleClass().add("pill-toggle-active"); }
            tb.selectedProperty().addListener((o, a, b) -> {
                if (b) { tb.getStyleClass().add("pill-toggle-active"); tab = it[1]; refresh(); }
                else tb.getStyleClass().remove("pill-toggle-active");
            });
            tabs.getChildren().add(tb);
        }
        search.setPromptText("车牌 / 单号 / 车位"); search.setPrefWidth(180); search.textProperty().addListener((o, a, b) -> refresh());
        vtFilter.setValue("全部"); vtFilter.setOnAction(e -> refresh());
        Button exp = new Button("导出CSV"); exp.getStyleClass().add("btn-ghost"); exp.setOnAction(e -> exportCsv());
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox bar = new HBox(8, tabs, search, vtFilter, sp, count, exp); bar.setAlignment(Pos.CENTER_LEFT); bar.getStyleClass().add("card-tight");

        TableColumn<ParkingRecord, RecordStatus> colSt = new TableColumn<>("状态"); colSt.setPrefWidth(76);
        colSt.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().getStatus()));
        colSt.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(RecordStatus s, boolean e) {
                super.updateItem(s, e);
                setGraphic(e || s == null ? null : UiComponents.createBadge(s.getLabel(), s.getColorHex(), s.getSoftBgHex()));
            }
        });
        TableColumn<ParkingRecord, Void> colAct = new TableColumn<>("操作"); colAct.setPrefWidth(105);
        colAct.setCellFactory(c -> new TableCell<>() {
            final Button view = new Button("凭条"), cancel = new Button("作废");
            final HBox box = new HBox(5, view, cancel);
            {
                view.getStyleClass().addAll("btn-ghost", "btn-sm");
                cancel.getStyleClass().addAll("btn-ghost", "btn-sm"); cancel.setStyle("-fx-text-fill:#B91C1C;");
                view.setOnAction(e -> detail(getTableView().getItems().get(getIndex())));
                cancel.setOnAction(e -> {
                    ParkingRecord r = getTableView().getItems().get(getIndex());
                    if (UiComponents.confirm(stage(), "作废", "作废 " + r.getPlateNumber() + " 并释放 " + r.getSpaceCode() + " ?")) {
                        ctx.getParkingService().cancelActiveRecord(r, "手动撤销"); ctx.notifyDataChanged();
                    }
                });
            }
            @Override protected void updateItem(Void v, boolean e) {
                super.updateItem(v, e);
                if (e) setGraphic(null);
                else {
                    boolean inPark = getTableView().getItems().get(getIndex()).getStatus() == RecordStatus.IN_PARK;
                    cancel.setVisible(inPark); cancel.setManaged(inPark); setGraphic(box);
                }
            }
        });

        table.getColumns().setAll(
                UiComponents.plateCol("车牌", 122, ParkingRecord::getPlateNumber, ParkingRecord::getPlateType),
                UiComponents.textCol("车位", 64, ParkingRecord::getSpaceCode),
                UiComponents.textCol("车型", 78, ParkingRecord::getVehicleTypeLabel),
                UiComponents.textCol("入场", 145, r -> r.getEntryTime().format(DatabaseManager.DT_FMT)),
                UiComponents.textCol("出场", 145, r -> r.getExitTime() == null ? "—" : r.getExitTime().format(DatabaseManager.DT_FMT)),
                UiComponents.textCol("时长", 90, r -> r.getFormattedDuration(LocalDateTime.now())),
                UiComponents.textCol("实收", 80, r -> r.getStatus() == RecordStatus.COMPLETED ? "¥" + r.getFinalFee().toPlainString() : "—"),
                UiComponents.textCol("方式", 78, r -> r.getStatus() == RecordStatus.COMPLETED ? r.getPaymentMethod().getLabel() : "—"),
                colSt, colAct);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("暂无记录"));
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(bar, table);
        refresh();
    }

    public void refresh() {
        String kw = search.getText() == null ? "" : search.getText().trim().toUpperCase(), vt = vtFilter.getValue();
        shown = ctx.getParkingService().getAllRecords().stream().filter(r -> {
            if (!"ALL".equals(tab) && !r.getStatus().name().equals(tab)) return false;
            if (!"全部".equals(vt) && !r.getVehicleTypeLabel().equals(vt)) return false;
            return kw.isBlank() || r.getPlateNumber().contains(kw) || r.getRecordNo().toUpperCase().contains(kw) || r.getSpaceCode().contains(kw);
        }).toList();
        count.setText(shown.size() + " 条");
        table.setItems(FXCollections.observableArrayList(shown));
    }

    private void detail(ParkingRecord r) {
        UiComponents.showReceiptDialog(stage(), r.getRecordNo(), String.format(
                "单号：%s\n车牌：%s (%s)\n车型：%s | 车位：%s\n入场：%s\n出场：%s\n时长：%s\n来源：%s (%.1f%%)\n月卡：%s %s\n原价：¥%s  抵扣：¥%s\n实收：¥%s (%s)",
                r.getRecordNo(), PlateValidator.formatForDisplay(r.getPlateNumber()), r.getPlateType().getLabel(),
                r.getVehicleTypeLabel(), r.getSpaceCode(), r.getEntryTime().format(DatabaseManager.DT_FMT),
                r.getExitTime() == null ? "—" : r.getExitTime().format(DatabaseManager.DT_FMT),
                r.getFormattedDuration(LocalDateTime.now()), r.getRecognitionSource(), r.getConfidence() * 100.0,
                r.isMonthlyCardUsed() ? "是" : "否", r.getCardNo(),
                r.getBaseFee().toPlainString(), r.getDiscountFee().toPlainString(),
                r.getFinalFee().toPlainString(), r.getPaymentMethod().getLabel()));
    }

    private void exportCsv() {
        FileChooser fc = new FileChooser(); fc.setInitialFileName("parking_records.csv");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File f = fc.showSaveDialog(stage()); if (f == null) return;
        try { ctx.getParkingService().exportRecordsCsv(shown, f.toPath()); toast.accept("已导出 " + shown.size() + " 条", false); }
        catch (IOException ex) { UiComponents.showError(stage(), "导出失败", ex.getMessage()); }
    }

    private Stage stage() { return getScene() != null && getScene().getWindow() instanceof Stage st ? st : null; }
}
