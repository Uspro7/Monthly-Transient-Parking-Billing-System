package com.parking.ui;

import com.parking.model.PlateType;
import com.parking.recognition.PlateValidator;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.awt.image.BufferedImage;
import java.util.function.Function;

/**
 * 工业级 UI 组件工厂与表格列构建助手。
 */
public final class UiComponents {

    private UiComponents() {}

    public static Node createPlateChip(String rawPlate, PlateType type, boolean large) {
        String text = PlateValidator.formatForDisplay(rawPlate);
        PlateType resolved = PlateValidator.resolvePlateType(rawPlate, type);
        Label lbl = new Label(text.isBlank() ? "—" : text);
        String style = switch (resolved) {
            case GREEN -> "-fx-background-color:linear-gradient(to bottom,#E4F5E9,#54B878);-fx-border-color:#1F6E3D;-fx-text-fill:#111827;";
            case YELLOW -> "-fx-background-color:#EFC629;-fx-border-color:#805F0D;-fx-text-fill:#111827;";
            case BLUE -> "-fx-background-color:#1A4B8C;-fx-border-color:#0F2F5B;-fx-text-fill:#FFFFFF;";
            default -> "-fx-background-color:#E5E7EB;-fx-border-color:#9CA3AF;-fx-text-fill:#1F2937;";
        };
        lbl.setStyle(style + String.format(
                "-fx-border-width:1;-fx-border-radius:2;-fx-background-radius:2;"
                        + "-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-weight:bold;-fx-font-size:%.1fpx;-fx-padding:%s;",
                large ? 16.0 : 11.5, large ? "4 10" : "1.5 6"));
        return lbl;
    }

    public static Label createBadge(String text, String fgHex, String bgHex) {
        Label l = new Label(text);
        l.setStyle(String.format(
                "-fx-text-fill:%s;-fx-background-color:%s;-fx-border-color:%s;-fx-border-width:0.8;"
                        + "-fx-border-radius:2;-fx-background-radius:2;-fx-padding:1.5 6;-fx-font-size:11px;-fx-font-weight:bold;",
                fgHex, bgHex, fgHex));
        return l;
    }

    public static VBox createKpiCard(String title, String value, String foot, String accentColor) {
        Label t = new Label(title); t.getStyleClass().add("kpi-label");
        Label v = new Label(value); v.getStyleClass().add("kpi-value");
        VBox card = new VBox(4, t, v);
        if (foot != null && !foot.isBlank()) {
            Label f = new Label(foot); f.getStyleClass().add("kpi-foot");
            card.getChildren().add(f);
        }
        card.getStyleClass().add("card");
        card.setStyle("-fx-border-color:" + accentColor + " #CFD5DC #CFD5DC #CFD5DC;-fx-border-width:2 1 1 1;");
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    public static HBox createCardHeader(String title, Node... rightNodes) {
        Label t = new Label(title); t.getStyleClass().add("card-title");
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        HBox row = new HBox(8, t, sp);
        row.setAlignment(Pos.CENTER_LEFT);
        if (rightNodes != null && rightNodes.length > 0) {
            HBox right = new HBox(6, rightNodes);
            right.setAlignment(Pos.CENTER_RIGHT);
            row.getChildren().add(right);
        }
        return row;
    }

    public static <T> TableColumn<T, String> textCol(String title, double width, Function<T, String> fn) {
        TableColumn<T, String> col = new TableColumn<>(title);
        col.setPrefWidth(width);
        col.setCellValueFactory(c -> new SimpleStringProperty(fn.apply(c.getValue())));
        return col;
    }

    public static <T> TableColumn<T, String> plateCol(String title, double width,
                                                      Function<T, String> plateFn,
                                                      Function<T, PlateType> typeFn) {
        TableColumn<T, String> col = textCol(title, width, plateFn);
        col.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) setGraphic(null);
                else setGraphic(createPlateChip(item, typeFn.apply(getTableView().getItems().get(getIndex())), false));
            }
        });
        return col;
    }

    /** 像素数组直拷，约 1-2ms（替代慢速 PNG 编解码）。 */
    public static Image toFxImage(BufferedImage img) {
        if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) return null;
        int w = img.getWidth(), h = img.getHeight();
        WritableImage wi = new WritableImage(w, h);
        wi.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(),
                img.getRGB(0, 0, w, h, null, 0, w), 0, w);
        return wi;
    }

    public static void showError(Stage owner, String title, String message) {
        Alert a = new Alert(Alert.AlertType.ERROR, message);
        if (owner != null) a.initOwner(owner);
        a.setTitle(title); a.setHeaderText(null); a.showAndWait();
    }

    public static boolean confirm(Stage owner, String title, String content) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, content, ButtonType.OK, ButtonType.CANCEL);
        if (owner != null) a.initOwner(owner);
        a.setTitle(title); a.setHeaderText(null);
        return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    public static void showReceiptDialog(Stage owner, String title, String text) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        if (owner != null) a.initOwner(owner);
        a.setTitle(title); a.setHeaderText(null);
        TextArea area = new TextArea(text);
        area.setEditable(false); area.setPrefSize(390, 270);
        area.setStyle("-fx-font-family:'WenQuanYi Micro Hei Mono',monospace;-fx-font-size:12px;");
        a.getDialogPane().setContent(new VBox(area));
        a.showAndWait();
    }
}
