package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.rfid.RfidScanResult;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.Database;
import com.stationery.util.FormatUtil;
import com.stationery.util.UiHelper;
import com.stationery.util.ValidationUtil;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Screen 8: Settings (MySQL Config, Shop Profile, RFID Serial & HTTP Receiver Controls).
 */
public class SettingsController extends BaseViewController {

    private final Runnable onRfidStateChanged;
    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox root = new VBox(16);

    // DB Fields
    private final TextField dbHostF = new TextField();
    private final TextField dbPortF = new TextField();
    private final TextField dbNameF = new TextField();
    private final TextField dbUserF = new TextField();
    private final PasswordField dbPassF = new PasswordField();

    // Shop Profile
    private final TextField shopNameF = new TextField();
    private final TextField shopAddrF = new TextField();
    private final TextField shopPhoneF = new TextField();
    private final TextField shopCurrencyF = new TextField();

    // RFID USB Serial (ESP32 + RC522)
    private final ComboBox<String> serialPortBox = new ComboBox<>();
    private final ComboBox<String> serialBaudBox = new ComboBox<>(
            FXCollections.observableArrayList("9600", "19200", "38400", "57600", "115200"));
    private final Button serialRefreshBtn = new Button("Refresh Ports");
    private final Button serialToggleBtn = new Button("Connect ESP32");
    private final Label serialStatusLabel = new Label("ESP32 USB Serial: Disconnected");

    // Web UI, REST API & RFID HTTP Server
    private final TextField rfidPortF = new TextField("8085");
    private final TextField rfidDebounceF = new TextField("2000");
    private final Label rfidListenerStatus = new Label("Server: Stopped");
    private final Button rfidToggleBtn = new Button("Start Web & RFID Server");
    private final TableView<RfidScanResult> rfidLogTable = new TableView<>();

    public SettingsController(Runnable onRfidStateChanged) {
        this.onRfidStateChanged = onRfidStateChanged;
        buildUi();
        registerRfidListeners();
    }

    @Override
    public Parent getView() {
        return scrollPane;
    }

    private void buildUi() {
        root.setPadding(new Insets(2));

        // 1. Database Card
        VBox dbCard = new VBox(10);
        dbCard.getStyleClass().add("card");
        Label dbHead = new Label("MySQL Database Connectivity (config/db.properties or Environment Variables)");
        dbHead.getStyleClass().add("section-heading");

        GridPane dbGrid = new GridPane();
        dbGrid.setHgap(10);
        dbGrid.setVgap(10);
        dbGrid.addRow(0, new Label("Host:"), dbHostF, new Label("Port:"), dbPortF);
        dbGrid.addRow(1, new Label("Database:"), dbNameF, new Label("Username:"), dbUserF);
        dbGrid.addRow(2, new Label("Password:"), dbPassF);
        GridPane.setHgrow(dbHostF, Priority.ALWAYS);
        GridPane.setHgrow(dbNameF, Priority.ALWAYS);

        Button testDbBtn = new Button("Test & Save Local DB Config");
        testDbBtn.getStyleClass().add("btn-navy");
        testDbBtn.setOnAction(e -> saveDbSettings());
        dbCard.getChildren().addAll(dbHead, dbGrid, testDbBtn);

        // 2. Shop Profile Card
        VBox shopCard = new VBox(10);
        shopCard.getStyleClass().add("card");
        Label shopHead = new Label("Shop Profile (Stored in MySQL shop_settings)");
        shopHead.getStyleClass().add("section-heading");

        GridPane shopGrid = new GridPane();
        shopGrid.setHgap(10);
        shopGrid.setVgap(10);
        shopGrid.addRow(0, new Label("Shop Name:"), shopNameF, new Label("Phone:"), shopPhoneF);
        shopGrid.addRow(1, new Label("Address:"), shopAddrF, new Label("Currency Code:"), shopCurrencyF);
        GridPane.setHgrow(shopNameF, Priority.ALWAYS);
        GridPane.setHgrow(shopAddrF, Priority.ALWAYS);

        Button saveShopBtn = new Button("Save Shop Profile");
        saveShopBtn.getStyleClass().add("btn-primary");
        saveShopBtn.setOnAction(e -> saveShopSettings());
        shopCard.getChildren().addAll(shopHead, shopGrid, saveShopBtn);

        // 3. RFID USB Serial + HTTP Integration Card
        VBox rfidCard = new VBox(12);
        rfidCard.getStyleClass().add("card");
        Label serialHead = new Label("ESP32 + RC522 USB Serial Reader (Default 9600 Baud)");
        serialHead.getStyleClass().add("section-heading");

        Label serialNote = new Label(
                "Connect ESP32 DevKit V1 over USB. Firmware format: 'RFID: C169EE66'. "
              + "Select the detected COM port and click Connect ESP32.");
        serialNote.getStyleClass().add("banner-info");
        serialNote.setWrapText(true);
        serialNote.setMaxWidth(Double.MAX_VALUE);

        serialPortBox.setEditable(true);
        serialPortBox.setPrefWidth(260);
        serialPortBox.setPromptText("Select COM Port (e.g. COM3)");

        serialBaudBox.setEditable(true);
        serialBaudBox.setValue("9600");
        serialBaudBox.setPrefWidth(110);

        serialRefreshBtn.getStyleClass().add("btn-secondary");
        serialRefreshBtn.setOnAction(e -> refreshSerialPorts(null));

        serialToggleBtn.getStyleClass().add("btn-success");
        serialToggleBtn.setOnAction(e -> toggleSerialConnection());

        HBox serialControls = new HBox(10,
                new Label("COM Port:"), serialPortBox,
                serialRefreshBtn,
                new Label("Baud Rate:"), serialBaudBox,
                serialToggleBtn);
        serialControls.setAlignment(Pos.CENTER_LEFT);

        serialStatusLabel.setWrapText(true);
        serialStatusLabel.setMaxWidth(Double.MAX_VALUE);
        serialStatusLabel.getStyleClass().add("banner-info");

        Label rfidHead = new Label("Web POS, REST API & RFID HTTP Server");
        rfidHead.getStyleClass().add("section-heading");

        Label rfidNote = new Label(
                "Web UI: http://localhost:<port>/   |   RFID POST endpoint: http://<this-pc-ip>:<port>/api/rfid/scan "
              + "with JSON {\"uid\":\"C169EE66\"}. Runs automatically alongside the JavaFX app.");
        rfidNote.getStyleClass().add("banner-info");
        rfidNote.setWrapText(true);
        rfidNote.setMaxWidth(Double.MAX_VALUE);

        HBox rfidControls = new HBox(10);
        rfidControls.setAlignment(Pos.CENTER_LEFT);
        rfidToggleBtn.getStyleClass().add("btn-success");
        rfidToggleBtn.setOnAction(e -> toggleRfidServer());
        rfidControls.getChildren().addAll(
                new Label("HTTP Port:"), rfidPortF,
                new Label("Debounce (ms):"), rfidDebounceF,
                rfidToggleBtn, rfidListenerStatus
        );

        TableColumn<RfidScanResult, String> tCol = new TableColumn<>("Time");
        tCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.dateTime(c.getValue().timestamp())));
        TableColumn<RfidScanResult, String> uCol = new TableColumn<>("RFID UID");
        uCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().uid()));
        TableColumn<RfidScanResult, String> sCol = new TableColumn<>("Status");
        sCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().status().name()));
        TableColumn<RfidScanResult, String> mCol = new TableColumn<>("Message");
        mCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().message()));
        rfidLogTable.getColumns().setAll(List.of(tCol, uCol, sCol, mCol));
        rfidLogTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        rfidLogTable.setPrefHeight(170);
        rfidLogTable.setPlaceholder(new Label("No RFID scans received yet."));

        rfidCard.getChildren().addAll(
                serialHead, serialNote, serialControls, serialStatusLabel,
                rfidHead, rfidNote, rfidControls, rfidLogTable
        );

        root.getChildren().addAll(dbCard, shopCard, rfidCard);
        scrollPane.setContent(root);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
    }

    @Override
    public void refreshData() {
        Database.DbConfig cfg = Database.loadConfig();
        dbHostF.setText(cfg.host());
        dbPortF.setText(cfg.port());
        dbNameF.setText(cfg.database());
        dbUserF.setText(cfg.username());
        dbPassF.setText(cfg.password());

        rfidLogTable.setItems(FXCollections.observableArrayList(
                AppContext.getInstance().getRfidScanService().getRecentLog()));
        updateRfidUiState();
        updateSerialUiState(AppContext.getInstance().getRfidSerialReceiver().getStatus());

        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getSettingsService().loadSettings(),
                map -> {
                    shopNameF.setText(map.getOrDefault("shop.name", ""));
                    shopAddrF.setText(map.getOrDefault("shop.address", ""));
                    shopPhoneF.setText(map.getOrDefault("shop.phone", ""));
                    shopCurrencyF.setText(map.getOrDefault("shop.currency", "INR"));
                    rfidPortF.setText(map.getOrDefault("rfid.http.port", "8085"));
                    rfidDebounceF.setText(map.getOrDefault("rfid.debounce.ms", "2000"));
                    serialBaudBox.setValue(map.getOrDefault("rfid.serial.baud", "9600"));
                    refreshSerialPorts(map.getOrDefault("rfid.serial.port", ""));
                },
                err -> UiHelper.showError("Load Settings Failed", err)
        );
    }

    private void saveDbSettings() {
        try {
            Database.testConnection(dbHostF.getText(), dbPortF.getText(), dbNameF.getText(),
                    dbUserF.getText(), dbPassF.getText());
            Database.saveProperties(dbHostF.getText(), dbPortF.getText(), dbNameF.getText(),
                    dbUserF.getText(), dbPassF.getText());
            UiHelper.showInfo("Database Connected", "Tested and saved config/db.properties.");
        } catch (Exception ex) {
            UiHelper.showError("Database Connection Failed", ex);
        }
    }

    private void saveShopSettings() {
        try {
            Map<String, String> updates = new LinkedHashMap<>();
            updates.put("shop.name", ValidationUtil.requireNonBlank(shopNameF.getText(), "Shop Name"));
            updates.put("shop.address", shopAddrF.getText());
            updates.put("shop.phone", shopPhoneF.getText());
            String cur = ValidationUtil.requireNonBlank(shopCurrencyF.getText(), "Currency");
            updates.put("shop.currency", cur);

            int port = ValidationUtil.parsePositiveInt(rfidPortF.getText(), "RFID Port");
            int debounce = ValidationUtil.parseNonNegativeInt(rfidDebounceF.getText(), "RFID Debounce");
            String rawBaud = serialBaudBox.getEditor().getText();
            if (rawBaud == null || rawBaud.isBlank()) {
                rawBaud = serialBaudBox.getValue();
            }
            int serialBaud = ValidationUtil.parsePositiveInt(rawBaud, "Serial Baud Rate");
            String rawPort = serialPortBox.getEditor().getText();
            if (rawPort == null || rawPort.isBlank()) {
                rawPort = serialPortBox.getValue();
            }
            String serialPort = RfidSerialReceiver.extractSystemPortName(rawPort);

            updates.put("rfid.http.port", String.valueOf(port));
            updates.put("rfid.debounce.ms", String.valueOf(debounce));
            updates.put("rfid.serial.port", serialPort);
            updates.put("rfid.serial.baud", String.valueOf(serialBaud));

            AppContext.getInstance().getSettingsService().saveSettings(updates);
            AppContext.getInstance().setCurrencySymbol(cur);
            AppContext.getInstance().getRfidScanService().setDebounceMillis(debounce);
            UiHelper.showInfo("Settings Saved", "Shop and RFID settings persisted in MySQL.");
        } catch (Exception ex) {
            UiHelper.showError("Save Settings Failed", ex);
        }
    }

    private void registerRfidListeners() {
        var ctx = AppContext.getInstance();
        ctx.getRfidScanService().addListener(result -> Platform.runLater(() ->
                rfidLogTable.setItems(FXCollections.observableArrayList(ctx.getRfidScanService().getRecentLog()))));
        ctx.getRfidSerialReceiver().addStatusListener(status -> Platform.runLater(() -> {
            updateSerialUiState(status);
            if (onRfidStateChanged != null) {
                onRfidStateChanged.run();
            }
        }));
    }

    private void refreshSerialPorts(String preferredPort) {
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getRfidSerialReceiver().listAvailablePorts(),
                ports -> {
                    List<String> labels = ports.stream()
                            .map(RfidSerialReceiver.SerialPortInfo::displayLabel)
                            .toList();
                    String currentSelection = serialPortBox.getEditor().getText().isBlank()
                            ? serialPortBox.getValue()
                            : serialPortBox.getEditor().getText();
                    String target = (preferredPort != null && !preferredPort.isBlank()) ? preferredPort : currentSelection;

                    serialPortBox.setItems(FXCollections.observableArrayList(labels));
                    if (target != null && !target.isBlank()) {
                        String sysTarget = RfidSerialReceiver.extractSystemPortName(target);
                        String matched = labels.stream()
                                .filter(l -> RfidSerialReceiver.extractSystemPortName(l).equalsIgnoreCase(sysTarget))
                                .findFirst()
                                .orElse(target);
                        serialPortBox.setValue(matched);
                    } else if (!labels.isEmpty()) {
                        serialPortBox.getSelectionModel().selectFirst();
                    }
                    if (labels.isEmpty() && !AppContext.getInstance().getRfidSerialReceiver().isRunning()) {
                        serialStatusLabel.setText("No COM ports detected. Connect ESP32 via USB and click Refresh Ports.");
                    }
                },
                err -> UiHelper.showError("Port Scan Failed", err)
        );
    }

    private void toggleSerialConnection() {
        var receiver = AppContext.getInstance().getRfidSerialReceiver();
        if (receiver.isRunning()) {
            serialToggleBtn.setDisable(true);
            AsyncTaskUtil.runAsync(
                    () -> {
                        receiver.disconnect();
                        return null;
                    },
                    ignored -> {
                        serialToggleBtn.setDisable(false);
                        updateSerialUiState(receiver.getStatus());
                        if (onRfidStateChanged != null) {
                            onRfidStateChanged.run();
                        }
                    },
                    err -> {
                        serialToggleBtn.setDisable(false);
                        UiHelper.showError("Serial Disconnect Error", err);
                    }
            );
            return;
        }

        try {
            String rawPort = serialPortBox.getEditor().getText().isBlank()
                    ? serialPortBox.getValue()
                    : serialPortBox.getEditor().getText();
            String portName = ValidationUtil.requireNonBlank(
                    RfidSerialReceiver.extractSystemPortName(rawPort), "COM Port");
            String rawBaud = serialBaudBox.getEditor().getText().isBlank()
                    ? serialBaudBox.getValue()
                    : serialBaudBox.getEditor().getText();
            int baudRate = ValidationUtil.parsePositiveInt(rawBaud, "Baud Rate");
            int debounce = ValidationUtil.parseNonNegativeInt(rfidDebounceF.getText(), "RFID Debounce (ms)");

            AppContext.getInstance().getRfidScanService().setDebounceMillis(debounce);
            serialToggleBtn.setDisable(true);
            serialStatusLabel.setText("Connecting to ESP32 on " + portName + " (" + baudRate + " baud)...");

            AsyncTaskUtil.runAsync(
                    () -> {
                        receiver.connect(portName, baudRate);
                        return receiver.getStatus();
                    },
                    status -> {
                        serialToggleBtn.setDisable(false);
                        updateSerialUiState(status);
                        if (onRfidStateChanged != null) {
                            onRfidStateChanged.run();
                        }
                    },
                    err -> {
                        serialToggleBtn.setDisable(false);
                        updateSerialUiState(receiver.getStatus());
                        UiHelper.showError("ESP32 Connection Failed", err);
                    }
            );
        } catch (Exception ex) {
            UiHelper.showError("Invalid Serial Configuration", ex);
        }
    }

    private void updateSerialUiState(RfidSerialReceiver.ConnectionStatus status) {
        boolean running = AppContext.getInstance().getRfidSerialReceiver().isRunning();
        if (running) {
            serialToggleBtn.setText("Disconnect ESP32");
            serialToggleBtn.getStyleClass().setAll("btn-danger");
        } else {
            serialToggleBtn.setText("Connect ESP32");
            serialToggleBtn.getStyleClass().setAll("btn-success");
        }
        serialStatusLabel.setText("[" + status.state().name() + "] " + status.message());
        serialStatusLabel.getStyleClass().removeAll("banner-info", "banner-warning");
        if (status.state() == RfidSerialReceiver.ConnectionState.ERROR
                || status.state() == RfidSerialReceiver.ConnectionState.RECONNECTING) {
            serialStatusLabel.getStyleClass().add("banner-warning");
        } else {
            serialStatusLabel.getStyleClass().add("banner-info");
        }
    }

    private void toggleRfidServer() {
        var webServer = AppContext.getInstance().getWebApiServer();
        try {
            if (webServer.isRunning()) {
                webServer.stop();
            } else {
                int port = ValidationUtil.parsePositiveInt(rfidPortF.getText(), "Web / HTTP Port");
                int debounce = ValidationUtil.parseNonNegativeInt(rfidDebounceF.getText(), "RFID Debounce (ms)");
                AppContext.getInstance().getRfidScanService().setDebounceMillis(debounce);
                webServer.start(port);
            }
            updateRfidUiState();
            if (onRfidStateChanged != null) {
                onRfidStateChanged.run();
            }
        } catch (Exception ex) {
            UiHelper.showError("Web / RFID HTTP Server Error", ex);
        }
    }

    private void updateRfidUiState() {
        var webServer = AppContext.getInstance().getWebApiServer();
        if (webServer.isRunning()) {
            rfidToggleBtn.setText("Stop Web & RFID Server");
            rfidToggleBtn.getStyleClass().setAll("btn-danger");
            rfidListenerStatus.setText("Running at http://localhost:" + webServer.getPort() + " (/ & /api/rfid/scan)");
        } else {
            rfidToggleBtn.setText("Start Web & RFID Server");
            rfidToggleBtn.getStyleClass().setAll("btn-success");
            rfidListenerStatus.setText("Server: Stopped");
        }
    }
}
