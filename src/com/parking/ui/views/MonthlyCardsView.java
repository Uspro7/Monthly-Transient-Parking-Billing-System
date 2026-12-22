package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.exception.ParkingException;
import com.parking.model.*;
import com.parking.ui.UiComponents;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.BiConsumer;

/** 月卡管理视图。 */
public class MonthlyCardsView extends VBox {

    private final AppContext ctx;
    private final BiConsumer<String, Boolean> toast;
    private final TextField search = new TextField();
    private final ComboBox<String> filter = new ComboBox<>(FXCollections.observableArrayList("全部", "正常生效", "即将到期", "已过期", "已停用"));
    private final TableView<MonthlyCard> table = new TableView<>();
    private final Label summary = new Label();

    public MonthlyCardsView(AppContext ctx, BiConsumer<String, Boolean> toast) {
        this.ctx = ctx; this.toast = toast;
        setSpacing(10); setPadding(new Insets(14, 18, 18, 18));
        search.setPromptText("车牌 / 姓名 / 卡号"); search.setPrefWidth(220); search.textProperty().addListener((o, a, b) -> refresh());
        filter.setValue("全部"); filter.setOnAction(e -> refresh());
        Button add = new Button("+ 办卡"); add.getStyleClass().add("btn-primary"); add.setOnAction(e -> issueDialog());
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox bar = new HBox(10, search, filter, sp, summary, add); bar.setAlignment(Pos.CENTER_LEFT); bar.getStyleClass().add("card-tight");

        TableColumn<MonthlyCard, CardStatus> colSt = new TableColumn<>("状态");
        colSt.setPrefWidth(88);
        colSt.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().computeEffectiveStatus(LocalDate.now())));
        colSt.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(CardStatus s, boolean e) {
                super.updateItem(s, e);
                setGraphic(e || s == null ? null : UiComponents.createBadge(s.getLabel(), s.getColorHex(), s.getSoftBgHex()));
            }
        });
        TableColumn<MonthlyCard, Void> colAct = new TableColumn<>("操作"); colAct.setPrefWidth(165);
        colAct.setCellFactory(c -> new TableCell<>() {
            final Button renew = new Button("续费"), tog = new Button("停用"), del = new Button("删");
            final HBox box = new HBox(5, renew, tog, del);
            {
                renew.getStyleClass().addAll("btn-primary", "btn-sm");
                tog.getStyleClass().addAll("btn-ghost", "btn-sm");
                del.getStyleClass().addAll("btn-ghost", "btn-sm"); del.setStyle("-fx-text-fill:#B91C1C;");
                renew.setOnAction(e -> renewDialog(getTableView().getItems().get(getIndex())));
                tog.setOnAction(e -> { ctx.getCardService().toggleSuspend(getTableView().getItems().get(getIndex())); ctx.notifyDataChanged(); });
                del.setOnAction(e -> {
                    MonthlyCard mc = getTableView().getItems().get(getIndex());
                    if (UiComponents.confirm(stage(), "删除月卡", "注销 " + mc.getPlateNumber() + " ?")) { ctx.getCardService().deleteCard(mc); ctx.notifyDataChanged(); }
                });
            }
            @Override protected void updateItem(Void v, boolean e) {
                super.updateItem(v, e);
                if (e) setGraphic(null);
                else { tog.setText(getTableView().getItems().get(getIndex()).getStatus() == CardStatus.SUSPENDED ? "恢复" : "停用"); setGraphic(box); }
            }
        });

        table.getColumns().setAll(
                UiComponents.textCol("卡号", 105, MonthlyCard::getCardNo),
                UiComponents.plateCol("车牌", 125, MonthlyCard::getPlateNumber, MonthlyCard::getPlateType),
                UiComponents.textCol("车主", 90, MonthlyCard::getOwnerName),
                UiComponents.textCol("电话", 115, MonthlyCard::getPhone),
                UiComponents.textCol("类型", 65, mc -> mc.getCardType().getLabel()),
                UiComponents.textCol("车位", 65, mc -> mc.getBoundSpaceCode() == null || mc.getBoundSpaceCode().isBlank() ? "—" : mc.getBoundSpaceCode()),
                UiComponents.textCol("有效期", 175, mc -> mc.getStartDate() + " ~ " + mc.getEndDate()),
                UiComponents.textCol("实付", 80, mc -> "¥" + mc.getTotalPaid().toPlainString()),
                colSt, colAct);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("暂无月卡"));
        VBox.setVgrow(table, Priority.ALWAYS);
        getChildren().addAll(bar, table);
        refresh();
    }

    public void refresh() {
        List<MonthlyCard> all = ctx.getCardService().getAllCards();
        LocalDate today = LocalDate.now();
        String kw = search.getText() == null ? "" : search.getText().trim().toUpperCase(), sf = filter.getValue();
        long ok = all.stream().filter(c -> c.computeEffectiveStatus(today) == CardStatus.ACTIVE || c.computeEffectiveStatus(today) == CardStatus.EXPIRING_SOON).count();
        summary.setText(String.format("共%d  生效%d", all.size(), ok));
        table.setItems(FXCollections.observableArrayList(all.stream().filter(c -> {
            if (!kw.isBlank() && !(c.getPlateNumber().contains(kw) || c.getOwnerName().toUpperCase().contains(kw) || c.getCardNo().toUpperCase().contains(kw))) return false;
            return "全部".equals(sf) || c.computeEffectiveStatus(today).getLabel().equals(sf);
        }).toList()));
    }

    private void issueDialog() {
        Dialog<Boolean> d = new Dialog<>(); d.initOwner(stage()); d.setTitle("办理月卡");
        ButtonType ok = new ButtonType("办理", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        TextField plate = new TextField(), owner = new TextField(), phone = new TextField();
        ComboBox<String> vt = new ComboBox<>(FXCollections.observableArrayList("小型汽车", "新能源车", "大型货车")); vt.setValue("小型汽车");
        ComboBox<String> sp = new ComboBox<>(); sp.getItems().add("不绑定");
        ctx.getParkingService().getAllSpaces().stream().filter(s -> s.getBoundCardPlate() == null || s.getBoundCardPlate().isBlank()).forEach(s -> sp.getItems().add(s.getCode()));
        sp.setValue("不绑定");
        ComboBox<CardType> plan = new ComboBox<>(FXCollections.observableArrayList(CardType.values())); plan.setValue(CardType.MONTHLY);
        DatePicker start = new DatePicker(LocalDate.now());
        TextField fee = new TextField(CardType.MONTHLY.getSuggestedFee().toPlainString());
        plan.setOnAction(e -> fee.setText(plan.getValue().getSuggestedFee().toPlainString()));
        d.getDialogPane().setContent(new VBox(6, new Label("车牌"), plate, new Label("车型"), vt, new Label("车主"), owner,
                new Label("电话"), phone, new Label("车位"), sp, new Label("套餐"), plan, new Label("起始日"), start, new Label("金额"), fee));
        d.setResultConverter(b -> b == ok);
        if (d.showAndWait().orElse(false)) {
            try {
                String vc = vt.getValue().contains("新能源") ? "NEV" : (vt.getValue().contains("大型") ? "TRUCK" : "CAR");
                PlateType pt = "NEV".equals(vc) ? PlateType.GREEN : ("TRUCK".equals(vc) ? PlateType.YELLOW : PlateType.BLUE);
                ctx.getCardService().issueCard(plate.getText(), pt, vc, owner.getText(), phone.getText(),
                        "不绑定".equals(sp.getValue()) ? "" : sp.getValue(), plan.getValue(), start.getValue(), new BigDecimal(fee.getText().trim()), "");
                ctx.notifyDataChanged(); toast.accept("已办理 " + plate.getText(), false);
            } catch (NumberFormatException nfe) { UiComponents.showError(stage(), "金额错误", "请输入合法数字"); }
            catch (ParkingException ex) { UiComponents.showError(stage(), "失败", ex.getMessage()); }
        }
    }

    private void renewDialog(MonthlyCard mc) {
        Dialog<Boolean> d = new Dialog<>(); d.initOwner(stage()); d.setTitle("续费 " + mc.getPlateNumber());
        ButtonType ok = new ButtonType("确认", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        ComboBox<CardType> plan = new ComboBox<>(FXCollections.observableArrayList(CardType.values())); plan.setValue(mc.getCardType());
        TextField fee = new TextField(mc.getCardType().getSuggestedFee().toPlainString());
        plan.setOnAction(e -> fee.setText(plan.getValue().getSuggestedFee().toPlainString()));
        d.getDialogPane().setContent(new VBox(6, new Label("当前到期：" + mc.getEndDate()), new Label("套餐"), plan, new Label("金额"), fee));
        d.setResultConverter(b -> b == ok);
        if (d.showAndWait().orElse(false)) {
            try { ctx.getCardService().renewCard(mc.getId(), plan.getValue(), new BigDecimal(fee.getText().trim())); ctx.notifyDataChanged(); }
            catch (NumberFormatException nfe) { UiComponents.showError(stage(), "金额错误", "请输入合法数字"); }
            catch (ParkingException ex) { UiComponents.showError(stage(), "失败", ex.getMessage()); }
        }
    }

    private Stage stage() { return getScene() != null && getScene().getWindow() instanceof Stage st ? st : null; }
}
