package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.exception.SpaceOperationException;
import com.parking.model.*;
import com.parking.ui.UiComponents;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.List;
import java.util.function.BiConsumer;

/** 车位平面管理视图。 */
public class SpacesView extends ScrollPane {

    private final AppContext ctx;
    private final BiConsumer<String, Boolean> toast;
    private final FlowPane grid = new FlowPane(10, 10);
    private final Label summary = new Label();
    private String zone = "全部";
    private SpaceStatus status;

    public SpacesView(AppContext ctx, BiConsumer<String, Boolean> toast) {
        this.ctx = ctx; this.toast = toast;
        ToggleGroup tg = new ToggleGroup();
        HBox zones = new HBox(4);
        for (String z : new String[]{"全部", "A区", "B区", "C区", "D区"}) {
            ToggleButton tb = new ToggleButton(z); tb.setToggleGroup(tg); tb.getStyleClass().add("pill-toggle");
            if ("全部".equals(z)) { tb.setSelected(true); tb.getStyleClass().add("pill-toggle-active"); }
            tb.selectedProperty().addListener((o, a, b) -> {
                if (b) { tb.getStyleClass().add("pill-toggle-active"); zone = z; refresh(); }
                else tb.getStyleClass().remove("pill-toggle-active");
            });
            zones.getChildren().add(tb);
        }
        ComboBox<String> sf = new ComboBox<>(FXCollections.observableArrayList("全部", "空闲", "占用中", "已预留", "维护中"));
        sf.setValue("全部");
        sf.setOnAction(e -> {
            status = switch (sf.getValue()) {
                case "空闲" -> SpaceStatus.FREE; case "占用中" -> SpaceStatus.OCCUPIED;
                case "已预留" -> SpaceStatus.RESERVED; case "维护中" -> SpaceStatus.MAINTENANCE; default -> null;
            };
            refresh();
        });
        Button add = new Button("+ 新增"); add.getStyleClass().add("btn-primary"); add.setOnAction(e -> addDialog());
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox bar = new HBox(10, zones, sf, sp, summary, add); bar.setAlignment(Pos.CENTER_LEFT); bar.getStyleClass().add("card-tight");

        VBox root = new VBox(10, bar, grid); root.setPadding(new Insets(14, 18, 18, 18));
        setContent(root); setFitToWidth(true); setHbarPolicy(ScrollBarPolicy.NEVER);
        refresh();
    }

    public void refresh() {
        List<ParkingSpace> all = ctx.getParkingService().getAllSpaces();
        long free = all.stream().filter(s -> s.getStatus() == SpaceStatus.FREE).count();
        long occ = all.stream().filter(s -> s.getStatus() == SpaceStatus.OCCUPIED).count();
        summary.setText(String.format("共%d  空闲%d  占用%d", all.size(), free, occ));
        grid.getChildren().clear();
        for (ParkingSpace s : all) {
            if (!"全部".equals(zone) && !s.getZone().equals(zone)) continue;
            if (status != null && s.getStatus() != status) continue;
            grid.getChildren().add(tile(s));
        }
    }

    private Node tile(ParkingSpace s) {
        VBox t = new VBox(5); t.setPrefSize(152, 88); t.getStyleClass().addAll("space-tile",
                "space-tile-" + s.getStatus().name().toLowerCase());
        Label code = new Label(s.getCode()); code.setStyle("-fx-font-size:15px;-fx-font-weight:bold;");
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        Label badge = UiComponents.createBadge(s.getStatus().getLabel(), s.getStatus().getColorHex(), "#FFFFFF");
        Label sub = new Label(s.getFloor() + " · " + s.getType().getLabel()); sub.setStyle("-fx-font-size:11px;-fx-text-fill:#6B7280;");
        Node body = (s.getStatus() == SpaceStatus.OCCUPIED && s.getCurrentPlate() != null)
                ? UiComponents.createPlateChip(s.getCurrentPlate(), PlateType.inferFromPlate(s.getCurrentPlate()), false)
                : new Label(s.getBoundCardPlate() != null && !s.getBoundCardPlate().isBlank() ? "专:" + s.getBoundCardPlate() : "");
        t.getChildren().addAll(new HBox(code, sp, badge), sub, body);
        t.setOnMouseClicked(e -> detailDialog(s));
        return t;
    }

    private void addDialog() {
        Dialog<Boolean> d = new Dialog<>(); d.initOwner(stage()); d.setTitle("新增车位");
        ButtonType ok = new ButtonType("新增", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        TextField code = new TextField(); code.setPromptText("A-17");
        ComboBox<String> z = new ComboBox<>(FXCollections.observableArrayList("A区", "B区", "C区", "D区")); z.setValue("A区"); z.setEditable(true);
        ComboBox<String> fl = new ComboBox<>(FXCollections.observableArrayList("B1", "B2", "F1", "F2")); fl.setValue("B1"); fl.setEditable(true);
        ComboBox<SpaceType> tp = new ComboBox<>(FXCollections.observableArrayList(SpaceType.values())); tp.setValue(SpaceType.STANDARD);
        TextField rm = new TextField();
        d.getDialogPane().setContent(new VBox(6, new Label("编码"), code, new Label("区域"), z, new Label("楼层"), fl, new Label("类型"), tp, new Label("备注"), rm));
        d.setResultConverter(b -> b == ok);
        if (d.showAndWait().orElse(false)) {
            try { ctx.getParkingService().addSpace(code.getText(), z.getValue(), fl.getValue(), tp.getValue(), rm.getText()); ctx.notifyDataChanged(); }
            catch (SpaceOperationException ex) { UiComponents.showError(stage(), "失败", ex.getMessage()); }
        }
    }

    private void detailDialog(ParkingSpace s) {
        Dialog<String> d = new Dialog<>(); d.initOwner(stage()); d.setTitle(s.getCode());
        ButtonType tg = new ButtonType(s.getStatus() == SpaceStatus.MAINTENANCE ? "恢复" : "维护", ButtonBar.ButtonData.LEFT);
        ButtonType del = new ButtonType("删除", ButtonBar.ButtonData.OTHER);
        d.getDialogPane().getButtonTypes().addAll(tg, del, ButtonType.CLOSE);
        d.getDialogPane().setContent(new VBox(5,
                new Label("区域：" + s.getZone() + " · " + s.getFloor() + " · " + s.getType().getLabel()),
                new Label("状态：" + s.getStatus().getLabel()),
                new Label("车辆：" + (s.getCurrentPlate() == null ? "—" : s.getCurrentPlate())),
                new Label("绑定：" + (s.getBoundCardPlate() == null || s.getBoundCardPlate().isBlank() ? "—" : s.getBoundCardPlate()))));
        d.setResultConverter(b -> b == tg ? "TG" : (b == del ? "DEL" : null));
        String act = d.showAndWait().orElse(null);
        if (act == null) return;
        try {
            if ("TG".equals(act)) {
                SpaceStatus target = s.getStatus() == SpaceStatus.MAINTENANCE
                        ? (s.getBoundCardPlate() != null && !s.getBoundCardPlate().isBlank() ? SpaceStatus.RESERVED : SpaceStatus.FREE)
                        : SpaceStatus.MAINTENANCE;
                ctx.getParkingService().updateSpaceStatus(s, target, s.getRemark());
                ctx.notifyDataChanged();
            } else if (UiComponents.confirm(stage(), "删除车位", "删除 " + s.getCode() + " ?")) {
                ctx.getParkingService().deleteSpace(s); ctx.notifyDataChanged(); toast.accept("已删除 " + s.getCode(), false);
            }
        } catch (SpaceOperationException ex) { UiComponents.showError(stage(), "失败", ex.getMessage()); }
    }

    private Stage stage() { return getScene() != null && getScene().getWindow() instanceof Stage st ? st : null; }
}
