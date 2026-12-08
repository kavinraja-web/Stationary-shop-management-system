package com.stationery;

import com.stationery.controller.MainShellController;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.web.WebApiServer;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Primary JavaFX 21 Application class managing stage lifecycle, embedded Web/REST server, and cleanup.
 */
public class MainApp extends Application {

    private static final Logger LOG = Logger.getLogger(MainApp.class.getName());
    private Stage primaryStage;

    @Override
    public void start(Stage stage) {
        startWebServer();
        this.primaryStage = stage;
        this.primaryStage.setTitle("Stationery Shop Management System");
        this.primaryStage.setMinWidth(1120);
        this.primaryStage.setMinHeight(720);
        showMainShell();
        this.primaryStage.show();
    }

    private void startWebServer() {
        int port = WebApiServer.DEFAULT_PORT;
        String envPort = System.getenv("WEB_PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                port = Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        try {
            AppContext.getInstance().getWebApiServer().start(port);
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Could not auto-start WebApiServer on port " + port, ex);
        }
    }

    public void showMainShell() {
        MainShellController shell = new MainShellController();
        Scene scene = new Scene(shell.getView(), 1320, 820);
        applyStyles(scene);
        primaryStage.setScene(scene);
        primaryStage.centerOnScreen();
    }

    private void applyStyles(Scene scene) {
        var cssUrl = MainApp.class.getResource("/styles/application.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
    }

    @Override
    public void stop() {
        AppContext.getInstance().getRfidSerialReceiver().disconnect();
        AppContext.getInstance().getWebApiServer().stop();
        AppContext.getInstance().getRfidHttpReceiver().stop();
        AsyncTaskUtil.shutdown();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
