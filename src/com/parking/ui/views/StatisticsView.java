package com.parking.ui.views;

import com.parking.app.AppContext;
import com.parking.model.DashboardStats;
import com.parking.ui.UiComponents;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 营收统计视图。 */
public class StatisticsView extends ScrollPane {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM-dd");
    private final AppContext ctx;
    private final VBox container = new VBox(12);

    public StatisticsView(AppContext ctx) {
        this.ctx = ctx;
        container.setPadding(new Insets(14, 18, 18, 18));
        setContent(container); setFitToWidth(true); setHbarPolicy(ScrollBarPolicy.NEVER);
        refresh();
    }

    public void refresh() {
        DashboardStats st = ctx.getStatisticsService().computeStats(14);
        container.getChildren().clear();
        HBox kpis = new HBox(12,
                UiComponents.createKpiCard("本月实收", "¥" + st.monthRevenue.toPlainString(), "", "#1F538D"),
                UiComponents.createKpiCard("月卡收入", "¥" + st.totalCardRevenue.toPlainString(), "", "#5B438A"),
                UiComponents.createKpiCard("平均时长", String.format("%.0f 分钟", st.avgDurationMinutes), "", "#1B7F4E"),
                UiComponents.createKpiCard("今日通行", st.todayEntries + " 入 / " + st.todayExits + " 出", "月卡 " + st.todayCardExits, "#B45309"));

        XYChart.Series<String, Number> daily = new XYChart.Series<>();
        st.dailyRevenue.forEach((d, v) -> daily.getData().add(new XYChart.Data<>(d.format(MD), v)));
        XYChart.Series<String, Number> peak = new XYChart.Series<>();
        st.entryCountByHour.forEach((h, v) -> peak.getData().add(new XYChart.Data<>(String.format("%02d", h), v)));

        VBox c1 = barCard("14日营收（元）", daily); HBox.setHgrow(c1, Priority.ALWAYS);
        VBox p1 = pieCard("支付方式", st.revenueByPaymentMethod); p1.setPrefWidth(340);
        VBox c2 = barCard("高峰时段（车次）", peak); HBox.setHgrow(c2, Priority.ALWAYS);
        VBox p2 = pieCard("车型构成", st.revenueByVehicleType); p2.setPrefWidth(340);
        container.getChildren().addAll(kpis, new HBox(12, c1, p1), new HBox(12, c2, p2));
    }

    private VBox barCard(String title, XYChart.Series<String, Number> series) {
        NumberAxis y = new NumberAxis(); y.setForceZeroInRange(true);
        BarChart<String, Number> chart = new BarChart<>(new CategoryAxis(), y);
        chart.setLegendVisible(false); chart.setAnimated(false); chart.setPrefHeight(250);
        chart.getData().add(series);
        VBox card = new VBox(8, UiComponents.createCardHeader(title), chart);
        card.getStyleClass().add("card"); return card;
    }

    private VBox pieCard(String title, Map<String, BigDecimal> data) {
        var list = FXCollections.<PieChart.Data>observableArrayList();
        data.forEach((k, v) -> { if (v.signum() > 0) list.add(new PieChart.Data(k + " ¥" + v.toPlainString(), v.doubleValue())); });
        VBox card = new VBox(8, UiComponents.createCardHeader(title));
        if (list.isEmpty()) card.getChildren().add(new Label("暂无数据"));
        else { PieChart pie = new PieChart(list); pie.setLabelsVisible(false); pie.setAnimated(false); pie.setPrefHeight(250); card.getChildren().add(pie); }
        card.getStyleClass().add("card"); return card;
    }
}
