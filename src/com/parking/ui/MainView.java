package com.parking.ui;

import com.parking.app.AppContext;
import com.parking.model.DashboardStats;
import com.parking.ui.views.*;
import javafx.animation.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.Duration;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 主窗口框架：石墨导航轨 + 状态顶栏 + 多视图切换。 */
public class MainView extends StackPane {

    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String[][] NAV = {
            {"gate", "道闸值守", Icons.CAMERA}, {"dashboard", "运营总览", Icons.DASHBOARD},
            {"spaces", "车位管理", Icons.GRID}, {"cards", "月卡管理", Icons.CARD},
            {"records", "通行台账", Icons.LIST}, {"stats", "营收统计", Icons.CHART},
            {"settings", "系统设置", Icons.SETTINGS}
    };

    private final AppContext ctx;
    private final Map<String, Button> navBtns = new LinkedHashMap<>();
    private final StackPane contentArea = new StackPane(), toastHost = new StackPane();
    private final Label headerTitle = new Label(), clockLabel = new Label(), lotPill = new Label();
    private final Label brandTitle = new Label(), engineLabel = new Label(), occLabel = new Label();

    private DashboardView dashboardView;
    private GateControlView gateView;
    private SpacesView spacesView;
    private MonthlyCardsView cardsView;
    private RecordsView recordsView;
    private StatisticsView statsView;
    private SettingsView settingsView;
    private String currentKey = "gate";
    private Timeline clockTimeline;

    public MainView(AppContext ctx) {
        this.ctx = ctx;
        BorderPane shell = new BorderPane(buildMainColumn());
        shell.setLeft(buildSidebar());
        toastHost.setPickOnBounds(false);
        toastHost.setAlignment(Pos.TOP_CENTER);
        toastHost.setPadding(new Insets(10, 0, 0, 0));
        getChildren().addAll(shell, toastHost);

        dashboardView = new DashboardView(ctx, () -> switchView("gate"), () -> switchView("cards"));
        gateView = new GateControlView(ctx, this::showToast);
        spacesView = new SpacesView(ctx, this::showToast);
        cardsView = new MonthlyCardsView(ctx, this::showToast);
        recordsView = new RecordsView(ctx, this::showToast);
        statsView = new StatisticsView(ctx);
        settingsView = new SettingsView(ctx, this::showToast);

        switchView("gate");
        ctx.onDataChanged(this::refreshAll);
        refreshHeader();
        clockLabel.setText(LocalDateTime.now().format(CLOCK_FMT));
        clockTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> clockLabel.setText(LocalDateTime.now().format(CLOCK_FMT))));
        clockTimeline.setCycleCount(Timeline.INDEFINITE);
        clockTimeline.play();
    }

    private Node buildSidebar() {
        Label pMark = new Label("P");
        pMark.setMinSize(28, 28); pMark.setPrefSize(28, 28); pMark.setAlignment(Pos.CENTER);
        pMark.setStyle("-fx-background-color:#1F538D;-fx-text-fill:#FFFFFF;-fx-font-weight:bold;-fx-font-size:14px;-fx-background-radius:2;");
        brandTitle.setText(ctx.getSettingsService().get("lot_name", "停车场系统"));
        brandTitle.getStyleClass().add("brand-title"); brandTitle.setWrapText(true);
        HBox brand = new HBox(8, pMark, brandTitle);
        brand.setAlignment(Pos.CENTER_LEFT);
        brand.setPadding(new Insets(2, 10, 12, 12));
        brand.setStyle("-fx-border-color:transparent transparent #2D353F transparent;-fx-border-width:0 0 1 0;");

        VBox nav = new VBox(1, brand);
        for (int i = 0; i < NAV.length; i++) {
            if (i == 0) nav.getChildren().add(secLabel("业务"));
            if (i == 5) nav.getChildren().add(secLabel("配置"));
            String key = NAV[i][0], text = NAV[i][1], icon = NAV[i][2];
            Button b = new Button(text);
            b.setMaxWidth(Double.MAX_VALUE); b.getStyleClass().add("nav-btn");
            b.setGraphic(Icons.create(icon, 15, "#8B95A1"));
            b.setOnAction(e -> switchView(key));
            navBtns.put(key, b);
            nav.getChildren().add(b);
        }

        Label dbTag = new Label("SQLite WAL");
        dbTag.setStyle("-fx-text-fill:#7C98B6;-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:10.5px;");
        engineLabel.setStyle("-fx-text-fill:#4ADE80;-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:10.5px;");
        occLabel.setStyle("-fx-text-fill:#9AA5B4;-fx-font-size:11px;");
        VBox status = new VBox(2, dbTag, engineLabel, occLabel); status.getStyleClass().add("sidebar-status-box");

        Region sp = new Region(); VBox.setVgrow(sp, Priority.ALWAYS);
        VBox sidebar = new VBox(nav, sp, status);
        sidebar.getStyleClass().add("sidebar"); sidebar.setPrefWidth(196); sidebar.setMinWidth(188);
        return sidebar;
    }

    private Label secLabel(String t) { Label l = new Label(t); l.getStyleClass().add("nav-section-label"); return l; }

    private Node buildMainColumn() {
        headerTitle.getStyleClass().add("page-title");
        lotPill.setStyle("-fx-background-color:#F3F5F7;-fx-border-color:#CFD5DC;-fx-border-width:1;-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:11.5px;-fx-font-weight:bold;-fx-padding:3 9;");
        clockLabel.setStyle("-fx-text-fill:#374151;-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:11.5px;");
        Button refreshBtn = new Button("刷新"); refreshBtn.getStyleClass().addAll("btn-ghost", "btn-sm");
        refreshBtn.setOnAction(e -> { ctx.notifyDataChanged(); showToast("已刷新", false); });
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox topbar = new HBox(12, headerTitle, sp, lotPill, clockLabel, refreshBtn);
        topbar.getStyleClass().add("topbar"); topbar.setAlignment(Pos.CENTER_LEFT);
        VBox col = new VBox(topbar, contentArea); VBox.setVgrow(contentArea, Priority.ALWAYS);
        return col;
    }

    public void switchView(String key) {
        currentKey = key;
        for (String[] item : NAV) {
            boolean active = item[0].equals(key);
            Button b = navBtns.get(item[0]);
            b.getStyleClass().remove("nav-btn-active");
            if (active) { b.getStyleClass().add("nav-btn-active"); headerTitle.setText(item[1]); }
            b.setGraphic(Icons.create(item[2], 15, active ? "#FFFFFF" : "#8B95A1"));
        }
        Node view = switch (key) {
            case "dashboard" -> { dashboardView.refresh(); yield dashboardView; }
            case "spaces" -> { spacesView.refresh(); yield spacesView; }
            case "cards" -> { cardsView.refresh(); yield cardsView; }
            case "records" -> { recordsView.refresh(); yield recordsView; }
            case "stats" -> { statsView.refresh(); yield statsView; }
            case "settings" -> { settingsView.refresh(); yield settingsView; }
            default -> { gateView.refresh(); yield gateView; }
        };
        contentArea.getChildren().setAll(view);
    }

    private void refreshAll() {
        brandTitle.setText(ctx.getSettingsService().get("lot_name", "停车场系统"));
        refreshHeader();
        switch (currentKey) {
            case "dashboard" -> dashboardView.refresh();
            case "spaces" -> spacesView.refresh();
            case "cards" -> cardsView.refresh();
            case "records" -> recordsView.refresh();
            case "stats" -> statsView.refresh();
            case "settings" -> settingsView.refresh();
            default -> gateView.refresh();
        }
    }

    private void refreshHeader() {
        DashboardStats st = ctx.getStatisticsService().computeStats(7);
        lotPill.setText(String.format("余位 %d/%d  %.0f%%", st.freeSpaces, st.totalSpaces, st.getOccupancyRate()));
        engineLabel.setText(ctx.getRecognizer().getEngineName());
        occLabel.setText(String.format("在场 %d | 今日 ¥%s", st.inParkVehicles, st.todayRevenue.toPlainString()));
    }

    private void showToast(String msg, boolean err) {
        Label l = new Label(msg); l.getStyleClass().add("toast-label");
        StackPane box = new StackPane(l); box.getStyleClass().add("toast");
        box.setStyle("-fx-background-color:" + (err ? "#991B1B" : "#1E242B") + ";");
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        toastHost.getChildren().setAll(box);
        PauseTransition hold = new PauseTransition(Duration.seconds(err ? 3.2 : 2.0));
        hold.setOnFinished(e -> toastHost.getChildren().remove(box));
        hold.play();
    }

    public void shutdown() {
        if (clockTimeline != null) clockTimeline.stop();
        if (gateView != null) gateView.stopAutoCapture();
        ctx.shutdown();
    }
}
