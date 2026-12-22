package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.model.*;
import com.parking.ui.UiComponents;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** 运营总览仪表盘。 */
public class DashboardView extends ScrollPane {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final AppContext ctx;
    private final Runnable jumpGate, jumpCards;
    private final VBox container = new VBox(12);

    public DashboardView(AppContext ctx, Runnable jumpGate, Runnable jumpCards) {
        this.ctx = ctx; this.jumpGate = jumpGate; this.jumpCards = jumpCards;
        container.setPadding(new Insets(14, 18, 18, 18));
        setContent(container); setFitToWidth(true); setHbarPolicy(ScrollBarPolicy.NEVER);
        refresh();
    }

    public void refresh() {
        DashboardStats st = ctx.getStatisticsService().computeStats(14);
        container.getChildren().clear();

        HBox kpis = new HBox(12,
                UiComponents.createKpiCard("在场", st.inParkVehicles + " 辆",
                        String.format("%.1f%% · %d入/%d出", st.getOccupancyRate(), st.todayEntries, st.todayExits), "#1F538D"),
                UiComponents.createKpiCard("空闲", st.freeSpaces + " 个",
                        String.format("总%d 预留%d 维护%d", st.totalSpaces, st.reservedSpaces, st.maintenanceSpaces), "#1B7F4E"),
                UiComponents.createKpiCard("今日实收", "¥" + st.todayRevenue.toPlainString(),
                        String.format("本月 ¥%s · 月卡%d次", st.monthRevenue.toPlainString(), st.todayCardExits), "#B45309"),
                UiComponents.createKpiCard("有效月卡", st.activeCards + " 张",
                        String.format("临期%d 过期%d", st.expiringCards, st.expiredCards), "#5B438A"));

        VBox trend = buildTrend(st); HBox.setHgrow(trend, Priority.ALWAYS);
        VBox zones = buildZones(st); zones.setPrefWidth(320);
        VBox mix = buildMix(st); mix.setPrefWidth(340);
        VBox recent = buildRecent(); HBox.setHgrow(recent, Priority.ALWAYS);
        container.getChildren().addAll(kpis, new HBox(12, trend, zones), new HBox(12, mix, recent));
    }

    private VBox buildTrend(DashboardStats st) {
        NumberAxis y = new NumberAxis(); y.setForceZeroInRange(true);
        AreaChart<String, Number> chart = new AreaChart<>(new CategoryAxis(), y);
        chart.setLegendVisible(false); chart.setAnimated(false); chart.setPrefHeight(235);
        XYChart.Series<String, Number> s = new XYChart.Series<>();
        st.dailyRevenue.forEach((d, v) -> s.getData().add(new XYChart.Data<>(d.format(MD), v)));
        chart.getData().add(s);
        Button btn = new Button("道闸"); btn.getStyleClass().addAll("btn-primary", "btn-sm");
        btn.setOnAction(e -> jumpGate.run());
        VBox c = new VBox(8, UiComponents.createCardHeader("14日营收（元）", btn), chart);
        c.getStyleClass().add("card"); return c;
    }

    private VBox buildZones(DashboardStats st) {
        VBox box = new VBox(11);
        String[] zs = {"A区", "B区", "C区", "D区"}, cs = {"#1F538D", "#1B7F4E", "#5B438A", "#B45309"};
        for (int i = 0; i < zs.length; i++) {
            int tot = st.spaceCountByZone.getOrDefault(zs[i], 0), occ = st.occupiedCountByZone.getOrDefault(zs[i], 0);
            if (tot == 0) continue;
            ProgressBar pb = new ProgressBar((double) occ / tot); pb.setMaxWidth(Double.MAX_VALUE); pb.setStyle("-fx-accent:" + cs[i] + ";");
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            box.getChildren().add(new VBox(4, new HBox(new Label(zs[i]), sp, new Label(occ + "/" + tot)), pb));
        }
        if (st.expiringCards > 0 || st.expiredCards > 0) {
            Button go = new Button("处理"); go.getStyleClass().addAll("btn-ghost", "btn-sm"); go.setOnAction(e -> jumpCards.run());
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            HBox warn = new HBox(8, new Label("临期" + st.expiringCards + " / 过期" + st.expiredCards), sp, go);
            warn.setAlignment(Pos.CENTER_LEFT); warn.setPadding(new Insets(6, 8, 6, 8));
            warn.setStyle("-fx-background-color:#FFFBEB;-fx-border-color:#FDE68A;-fx-border-width:1;");
            box.getChildren().add(warn);
        }
        VBox c = new VBox(10, UiComponents.createCardHeader("区域占用"), box);
        c.getStyleClass().add("card"); return c;
    }

    private VBox buildMix(DashboardStats st) {
        VBox body = new VBox(9);
        addShareSection(body, st.revenueByVehicleType, new String[]{"#1F538D", "#1B7F4E", "#B45309"});
        addShareSection(body, st.revenueByPaymentMethod, new String[]{"#1B7F4E", "#1F538D", "#B45309", "#5B438A"});
        VBox c = new VBox(8, UiComponents.createCardHeader(String.format("营收构成（均停 %.0f分）", st.avgDurationMinutes)), body);
        c.getStyleClass().add("card"); return c;
    }

    private void addShareSection(VBox body, Map<String, BigDecimal> map, String[] colors) {
        BigDecimal sum = map.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        int i = 0;
        for (var e : map.entrySet()) {
            double pct = sum.signum() > 0 ? e.getValue().doubleValue() / sum.doubleValue() : 0;
            ProgressBar pb = new ProgressBar(pct); pb.setMaxWidth(Double.MAX_VALUE); pb.setStyle("-fx-accent:" + colors[i++ % colors.length] + ";");
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            body.getChildren().add(new VBox(3, new HBox(new Label(e.getKey()), sp, new Label(String.format("¥%s (%.0f%%)", e.getValue().toPlainString(), pct * 100))), pb));
        }
    }

    private VBox buildRecent() {
        List<ParkingRecord> all = ctx.getParkingService().getAllRecords();
        VBox list = new VBox(6);
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < Math.min(7, all.size()); i++) {
            ParkingRecord r = all.get(i);
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            Label meta = new Label(r.getSpaceCode() + " · " + r.getFormattedDuration(now) + " · " + r.getEntryTime().format(HM));
            meta.setStyle("-fx-font-size:11.5px;-fx-text-fill:#4B5563;");
            Node right = r.getStatus() == RecordStatus.COMPLETED
                    ? new Label(r.isMonthlyCardUsed() ? "月卡" : "¥" + r.getFinalFee().toPlainString())
                    : UiComponents.createBadge(r.getStatus().getLabel(), r.getStatus().getColorHex(), r.getStatus().getSoftBgHex());
            HBox row = new HBox(10, UiComponents.createPlateChip(r.getPlateNumber(), r.getPlateType(), false), meta, sp, right);
            row.setAlignment(Pos.CENTER_LEFT); row.setPadding(new Insets(6, 8, 6, 8));
            row.setStyle("-fx-background-color:#FAFBFC;-fx-border-color:#E5E7EB;-fx-border-width:1;");
            list.getChildren().add(row);
        }
        if (list.getChildren().isEmpty()) list.getChildren().add(new Label("暂无记录"));
        VBox c = new VBox(8, UiComponents.createCardHeader("最近通行"), list);
        c.getStyleClass().add("card"); return c;
    }
}
