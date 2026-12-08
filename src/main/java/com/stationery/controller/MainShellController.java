package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.SvgIcons;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Main application shell with persistent dark-navy sidebar navigation and top header bar.
 */
public class MainShellController {

    private final BorderPane root = new BorderPane();
    private final StackPane contentArea = new StackPane();

    private final Label pageTitleLabel = new Label("Dashboard");
    private final Label pageSubtitleLabel = new Label("Live overview from MySQL database");
    private final Label rfidBadgeLabel = new Label("RFID: Disconnected");
    private final Label shopChipLabel = new Label("Stationery POS");

    private final Map<String, Button> navButtons = new LinkedHashMap<>();
    private final Map<String, Parent> views = new LinkedHashMap<>();
    private final Map<String, RefreshableView> controllers = new LinkedHashMap<>();
    private final RfidSerialReceiver.SerialStatusListener serialStatusListener =
            status -> Platform.runLater(this::updateRfidBadge);

    public MainShellController() {
        initScreens();
        buildUi();
        AppContext.getInstance().getRfidSerialReceiver().addStatusListener(serialStatusListener);
        loadInitialPreferences();
        switchTo("dashboard", "Dashboard", "Real-time inventory, sales, and profit metrics from MySQL");
    }

    public Parent getView() {
        return root;
    }

    private void initScreens() {
        ItemController itemController = new ItemController();
        SalesController salesController = new SalesController(uid ->
                itemController.openRegisterWithRfidUid(uid, () -> {
                    RefreshableView currentSales = controllers.get("sales");
                    if (currentSales != null) {
                        currentSales.refreshData();
                    }
                }));

        registerScreen("dashboard", new DashboardController());
        registerScreen("items", itemController);
        registerScreen("stock", new StockController());
        registerScreen("sales", salesController);
        registerScreen("reports", new ReportsController());
        registerScreen("settings", new SettingsController(this::updateRfidBadge));
    }

    private void registerScreen(String key, RefreshableView controller) {
        controllers.put(key, controller);
        if (controller instanceof BaseViewController base) {
            views.put(key, base.getView());
        }
    }

    private void buildUi() {
        VBox sidebar = new VBox(6);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPadding(new Insets(0, 12, 16, 12));

        VBox brand = new VBox(3);
        brand.getStyleClass().add("sidebar-brand");
        Label title = new Label("StationeryPro");
        title.getStyleClass().add("sidebar-title");
        Label sub = new Label("Shop Management POS");
        sub.getStyleClass().add("sidebar-subtitle");
        brand.getChildren().addAll(title, sub);

        VBox navList = new VBox(5);
        navList.setPadding(new Insets(14, 0, 10, 0));

        addNavButton(navList, "dashboard", "Dashboard", SvgIcons.DASHBOARD,
                "Real-time inventory, sales, and profit metrics from MySQL");
        addNavButton(navList, "items", "Item Management", SvgIcons.ITEMS,
                "Manage stationery catalog, pricing, minimum stock, and RFID UIDs");
        addNavButton(navList, "stock", "Stock Management", SvgIcons.STOCK,
                "Monitor stock levels, restock items, and inspect audit history");
        addNavButton(navList, "sales", "Sales & Billing", SvgIcons.SALES,
                "Transactional POS billing, invoices, and RFID cart integration");
        addNavButton(navList, "reports", "Reports", SvgIcons.REPORTS,
                "Daily/monthly sales, net profit, best sellers & low-stock reports");
        addNavButton(navList, "settings", "Settings", SvgIcons.SETTINGS,
                "Database connection, shop profile & RFID reader settings");

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        sidebar.getChildren().addAll(brand, navList, spacer);

        // Top Bar
        HBox topbar = new HBox(16);
        topbar.getStyleClass().add("topbar");
        topbar.setAlignment(Pos.CENTER_LEFT);

        pageTitleLabel.getStyleClass().add("page-title");
        pageSubtitleLabel.getStyleClass().add("page-subtitle");
        VBox titleBox = new VBox(2, pageTitleLabel, pageSubtitleLabel);

        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);

        rfidBadgeLabel.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #475569; "
                              + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 600;");
        updateRfidBadge();

        shopChipLabel.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1E3A8A; -fx-font-weight: 700; "
                             + "-fx-padding: 6 12 6 12; -fx-background-radius: 14px;");

        topbar.getChildren().addAll(titleBox, topSpacer, rfidBadgeLabel, shopChipLabel);

        contentArea.setPadding(new Insets(20));
        BorderPane mainPane = new BorderPane();
        mainPane.setTop(topbar);
        mainPane.setCenter(contentArea);

        root.setLeft(sidebar);
        root.setCenter(mainPane);
    }

    private void addNavButton(VBox container, String key, String label, String iconSvg, String subtitle) {
        Button btn = new Button(label);
        btn.getStyleClass().add("nav-button");
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setGraphic(SvgIcons.icon(iconSvg, 0.78, "#CBD5E1"));
        btn.setOnAction(e -> switchTo(key, label, subtitle));
        navButtons.put(key, btn);
        container.getChildren().add(btn);
    }

    private void switchTo(String key, String title, String subtitle) {
        pageTitleLabel.setText(title);
        pageSubtitleLabel.setText(subtitle);

        navButtons.forEach((k, btn) -> {
            btn.getStyleClass().removeAll("nav-button", "nav-button-active");
            boolean active = k.equals(key);
            btn.getStyleClass().add(active ? "nav-button-active" : "nav-button");
            if (btn.getGraphic() instanceof javafx.scene.shape.SVGPath svg) {
                svg.setFill(javafx.scene.paint.Color.web(active ? "#FFFFFF" : "#CBD5E1"));
            }
        });

        Parent view = views.get(key);
        if (view != null) {
            contentArea.getChildren().setAll(view);
        }
        RefreshableView ctrl = controllers.get(key);
        if (ctrl != null) {
            ctrl.refreshData();
        }
        updateRfidBadge();
    }

    private void loadInitialPreferences() {
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getSettingsService().loadSettings(),
                map -> {
                    String cur = map.getOrDefault("shop.currency", "INR");
                    AppContext.getInstance().setCurrencySymbol(cur);
                    String shopName = map.getOrDefault("shop.name", "");
                    if (!shopName.isBlank()) {
                        shopChipLabel.setText(shopName);
                    }
                    try {
                        long debounce = Long.parseLong(map.getOrDefault("rfid.debounce.ms", "2000"));
                        AppContext.getInstance().getRfidScanService().setDebounceMillis(debounce);
                    } catch (NumberFormatException ignored) {
                    }
                    String savedPort = map.getOrDefault("rfid.serial.port", "");
                    int savedBaud = 9600;
                    try {
                        savedBaud = Integer.parseInt(map.getOrDefault("rfid.serial.baud", "9600"));
                    } catch (NumberFormatException ignored) {
                    }
                    if (!savedPort.isBlank() && !AppContext.getInstance().getRfidSerialReceiver().isRunning()) {
                        final int baudToUse = savedBaud;
                        AsyncTaskUtil.runAsync(
                                () -> {
                                    AppContext.getInstance().getRfidSerialReceiver().connect(savedPort, baudToUse);
                                    return null;
                                },
                                ignored -> {},
                                ignored -> {}
                        );
                    }
                },
                ignored -> {}
        );
    }

    private void updateRfidBadge() {
        var serial = AppContext.getInstance().getRfidSerialReceiver();
        var serialStatus = serial.getStatus();
        var web = AppContext.getInstance().getWebApiServer();
        String webSuffix = web.isRunning() ? " | Web :" + web.getPort() : "";

        if (serialStatus.state() == RfidSerialReceiver.ConnectionState.CONNECTED) {
            rfidBadgeLabel.setText("ESP32 USB: " + serialStatus.portName() + " @ " + serialStatus.baudRate() + webSuffix);
            rfidBadgeLabel.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; "
                                  + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 700;");
        } else if (serialStatus.state() == RfidSerialReceiver.ConnectionState.RECONNECTING) {
            rfidBadgeLabel.setText("ESP32 USB: Reconnecting (" + serialStatus.portName() + ")" + webSuffix);
            rfidBadgeLabel.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; "
                                  + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 700;");
        } else if (serialStatus.state() == RfidSerialReceiver.ConnectionState.ERROR) {
            rfidBadgeLabel.setText("ESP32 USB: Unavailable" + webSuffix);
            rfidBadgeLabel.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; "
                                  + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 700;");
        } else if (web.isRunning()) {
            rfidBadgeLabel.setText("Web & RFID API: :" + web.getPort() + " (Running)");
            rfidBadgeLabel.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; "
                                  + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 700;");
        } else {
            rfidBadgeLabel.setText("RFID: Disconnected");
            rfidBadgeLabel.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #475569; "
                                  + "-fx-padding: 5 10 5 10; -fx-background-radius: 12px; -fx-font-size: 11.5px; -fx-font-weight: 600;");
        }
    }
}
