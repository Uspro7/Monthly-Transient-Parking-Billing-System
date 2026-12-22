package com.parking.ui;

import com.parking.app.AppContext;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.nio.file.Path;

/**
 * JavaFX 桌面应用主入口类。
 */
public class Main extends Application {

    private MainView mainView;

    @Override
    public void start(Stage primaryStage) {
        Path baseDir = resolveBaseDir();
        AppContext ctx = new AppContext(baseDir);
        mainView = new MainView(ctx);

        Scene scene = new Scene(mainView, 1360, 840);
        Path cssFile = baseDir.resolve("resources").resolve("styles").resolve("app.css");
        if (cssFile.toFile().exists()) {
            scene.getStylesheets().add(cssFile.toUri().toString());
        }

        primaryStage.setTitle("智慧星城停车场 · 月卡与临停计费系统");
        primaryStage.setMinWidth(1120);
        primaryStage.setMinHeight(720);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> mainView.shutdown());
        primaryStage.show();
    }

    private Path resolveBaseDir() {
        String override = System.getProperty("parking.home");
        if (override != null && !override.isBlank()) {
            return Path.of(override).toAbsolutePath();
        }
        return Path.of("").toAbsolutePath();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
