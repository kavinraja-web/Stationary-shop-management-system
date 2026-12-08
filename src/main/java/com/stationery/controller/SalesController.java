package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.model.CartItem;
import com.stationery.model.Product;
import com.stationery.model.Sale;
import com.stationery.model.SaleItem;
import com.stationery.rfid.RfidScanResult;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.FormatUtil;
import com.stationery.util.UiHelper;
import com.stationery.util.ValidationUtil;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Screen 5: Transactional Sales & Billing POS with live ESP32 RFID scanning,
 * scanned product details display, unregistered UID registration hook, and Invoice generation.
 */
public class SalesController extends BaseViewController {

    private final Consumer<String> onRegisterUidRequested;
    private final TabPane tabPane = new TabPane();

    // Serial quick-connect controls
    private final ComboBox<String> serialPortBox = new ComboBox<>();
    private final ComboBox<String> serialBaudBox = new ComboBox<>(
            FXCollections.observableArrayList("9600", "19200", "38400", "57600", "115200"));
    private final Button serialConnectBtn = new Button("Connect ESP32");
    private final Label serialConnBadge = new Label("ESP32: Disconnected");

    // Search & RFID controls
    private final TextField productSearchField = new TextField();
    private final TextField rfidInputField = new TextField();
    private final HBox rfidBannerBox = new HBox(10);
    private final Label rfidStatusLabel = new Label("Ready for manual search or physical RFID card scan.");
    private final Button registerUnknownBtn = new Button("Register This RFID Card");
    private String lastUnknownUid;

    // Scanned Product Details Card labels
    private final Label detailUidVal = new Label("-");
    private final Label detailIdVal = new Label("-");
    private final Label detailNameVal = new Label("No card scanned yet");
    private final Label detailCategoryVal = new Label("-");
    private final Label detailBrandVal = new Label("-");
    private final Label detailBuyPriceVal = new Label("-");
    private final Label detailSellPriceVal = new Label("-");
    private final Label detailStockVal = new Label("-");
    private final Label detailMinStockVal = new Label("-");
    private final Label detailDescVal = new Label("-");

    private final TableView<Product> catalogTable = new TableView<>();
    private final TableView<CartItem> cartTable = new TableView<>();
    private final ObservableList<CartItem> cartItems = FXCollections.observableArrayList();

    private final TextField customerField = new TextField("Walk-in Customer");
    private final ComboBox<String> paymentBox = new ComboBox<>(
            FXCollections.observableArrayList("Cash", "UPI", "Card", "Bank Transfer"));
    private final TextField discountField = new TextField("0.00");
    private final Label subtotalLabel = new Label("0.00");
    private final Label totalLabel = new Label("0.00");

    private final TableView<Sale> historyTable = new TableView<>();

    public SalesController() {
        this(null);
    }

    public SalesController(Consumer<String> onRegisterUidRequested) {
        this.onRegisterUidRequested = onRegisterUidRequested;
        buildUi();
        registerRfidListener();
    }

    @Override
    public Parent getView() {
        return tabPane;
    }

    private void buildUi() {
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Tab posTab = new Tab("POS Billing Counter", buildPosPane());
        Tab historyTab = new Tab("Sales History & Invoices", buildHistoryPane());
        tabPane.getTabs().addAll(posTab, historyTab);
    }

    private Parent buildPosPane() {
        // Left: ESP32 Serial Bar + Scanned Product Details + Catalog Search
        VBox leftPane = new VBox(10);
        leftPane.getStyleClass().add("card");
        HBox.setHgrow(leftPane, Priority.ALWAYS);

        // Quick ESP32 USB Serial Connection Row
        serialPortBox.setEditable(true);
        serialPortBox.setPrefWidth(190);
        serialPortBox.setPromptText("COM Port (e.g. COM3)");

        serialBaudBox.setEditable(true);
        serialBaudBox.setValue("9600");
        serialBaudBox.setPrefWidth(90);

        Button refreshPortsBtn = new Button("Ports");
        refreshPortsBtn.getStyleClass().add("btn-secondary");
        refreshPortsBtn.setOnAction(e -> refreshSerialPorts());

        serialConnectBtn.getStyleClass().add("btn-success");
        serialConnectBtn.setOnAction(e -> toggleSerialFromPos());

        Region serialSpacer = new Region();
        HBox.setHgrow(serialSpacer, Priority.ALWAYS);

        serialConnBadge.getStyleClass().add("badge-low");
        HBox serialRow = new HBox(8, new Label("ESP32:"), serialPortBox, serialBaudBox, refreshPortsBtn, serialConnectBtn, serialSpacer, serialConnBadge);
        serialRow.setAlignment(Pos.CENTER_LEFT);

        // RFID Scan / Test Input Bar
        HBox rfidBar = new HBox(8);
        rfidBar.setAlignment(Pos.CENTER_LEFT);
        rfidInputField.setPromptText("Scan RFID card or enter UID (e.g. 94 72 29 F4)");
        HBox.setHgrow(rfidInputField, Priority.ALWAYS);
        rfidInputField.setOnAction(e -> triggerManualRfid());
        Button rfidBtn = new Button("Lookup / Add UID");
        rfidBtn.getStyleClass().add("btn-navy");
        rfidBtn.setOnAction(e -> triggerManualRfid());
        rfidBar.getChildren().addAll(rfidInputField, rfidBtn);

        // Notification Banner with optional Quick Register button
        rfidStatusLabel.setWrapText(true);
        HBox.setHgrow(rfidStatusLabel, Priority.ALWAYS);
        registerUnknownBtn.getStyleClass().add("btn-primary");
        registerUnknownBtn.setVisible(false);
        registerUnknownBtn.setManaged(false);
        registerUnknownBtn.setOnAction(e -> {
            if (lastUnknownUid != null && onRegisterUidRequested != null) {
                onRegisterUidRequested.accept(lastUnknownUid);
            }
        });
        rfidBannerBox.setAlignment(Pos.CENTER_LEFT);
        rfidBannerBox.getStyleClass().add("banner-info");
        rfidBannerBox.getChildren().addAll(rfidStatusLabel, registerUnknownBtn);

        // Scanned Product Details Card
        VBox detailsCard = buildScannedDetailsCard();

        // Product Catalog Search
        HBox searchBar = new HBox(8);
        productSearchField.setPromptText("Search catalog by Name, ID, Category, Brand, or RFID UID...");
        HBox.setHgrow(productSearchField, Priority.ALWAYS);
        productSearchField.setOnAction(e -> searchCatalog());
        Button searchBtn = new Button("Search");
        searchBtn.getStyleClass().add("btn-secondary");
        searchBtn.setOnAction(e -> searchCatalog());
        searchBar.getChildren().addAll(productSearchField, searchBtn);

        TableColumn<Product, String> pIdCol = new TableColumn<>("ID");
        pIdCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getProductId())));
        pIdCol.setMaxWidth(50);

        TableColumn<Product, String> pNameCol = new TableColumn<>("Product");
        pNameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<Product, String> pBrandCol = new TableColumn<>("Brand");
        pBrandCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getBrand() == null || c.getValue().getBrand().isBlank() ? "-" : c.getValue().getBrand()));

        TableColumn<Product, String> pPriceCol = new TableColumn<>("Price");
        pPriceCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getSellingPrice())));

        TableColumn<Product, String> pStockCol = new TableColumn<>("Stock");
        pStockCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getAvailableQuantity())));
        pStockCol.setMaxWidth(65);

        TableColumn<Product, String> pRfidCol = new TableColumn<>("RFID UID");
        pRfidCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRfidUid() == null ? "-" : c.getValue().getRfidUid()));

        catalogTable.getColumns().setAll(List.of(pIdCol, pNameCol, pBrandCol, pPriceCol, pStockCol, pRfidCol));
        catalogTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        catalogTable.setPlaceholder(new Label("No products available."));
        VBox.setVgrow(catalogTable, Priority.ALWAYS);

        Button addToCartBtn = new Button("Add Selected Product to Cart ->");
        addToCartBtn.getStyleClass().add("btn-primary");
        addToCartBtn.setMaxWidth(Double.MAX_VALUE);
        addToCartBtn.setOnAction(e -> addSelectedToCart());

        leftPane.getChildren().addAll(serialRow, rfidBar, rfidBannerBox, detailsCard, searchBar, catalogTable, addToCartBtn);

        // Right: Billing Cart & Checkout
        VBox rightPane = new VBox(12);
        rightPane.getStyleClass().add("card");
        rightPane.setPrefWidth(465);
        rightPane.setMinWidth(420);

        Label cartTitle = new Label("Billing Cart");
        cartTitle.getStyleClass().add("section-heading");

        TableColumn<CartItem, String> cNameCol = new TableColumn<>("Item");
        cNameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<CartItem, String> cQtyCol = new TableColumn<>("Qty");
        cQtyCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getQuantity())));
        cQtyCol.setMaxWidth(55);

        TableColumn<CartItem, String> cUnitCol = new TableColumn<>("Unit");
        cUnitCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getUnitPrice())));

        TableColumn<CartItem, String> cLineCol = new TableColumn<>("Total");
        cLineCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getLineTotal())));

        cartTable.setItems(cartItems);
        cartTable.getColumns().setAll(List.of(cNameCol, cQtyCol, cUnitCol, cLineCol));
        cartTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        cartTable.setPlaceholder(new Label("Cart is empty. Scan an RFID card or select a product."));
        VBox.setVgrow(cartTable, Priority.ALWAYS);

        HBox qtyControls = new HBox(8);
        Button incBtn = new Button("+1 Qty");
        incBtn.getStyleClass().add("btn-secondary");
        incBtn.setOnAction(e -> adjustCartQty(1));

        Button decBtn = new Button("-1 Qty");
        decBtn.getStyleClass().add("btn-secondary");
        decBtn.setOnAction(e -> adjustCartQty(-1));

        Button setQtyBtn = new Button("Set Qty");
        setQtyBtn.getStyleClass().add("btn-secondary");
        setQtyBtn.setOnAction(e -> setExactCartQty());

        Button removeBtn = new Button("Remove");
        removeBtn.getStyleClass().add("btn-danger");
        removeBtn.setOnAction(e -> {
            CartItem sel = cartTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                cartItems.remove(sel);
                recalculateTotals();
            }
        });
        qtyControls.getChildren().addAll(incBtn, decBtn, setQtyBtn, removeBtn);

        paymentBox.getSelectionModel().selectFirst();
        discountField.textProperty().addListener((obs, o, n) -> recalculateTotals());

        HBox custRow = new HBox(8, new Label("Customer:"), customerField, new Label("Payment:"), paymentBox);
        custRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(customerField, Priority.ALWAYS);

        HBox discRow = new HBox(8, new Label("Discount:"), discountField);
        discRow.setAlignment(Pos.CENTER_LEFT);

        subtotalLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: 600;");
        totalLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #1E3A8A;");

        HBox totalsBox = new HBox(16,
                new VBox(2, new Label("Subtotal"), subtotalLabel),
                new Region(),
                new VBox(2, new Label("Grand Total"), totalLabel));
        HBox.setHgrow(totalsBox.getChildren().get(1), Priority.ALWAYS);
        totalsBox.setStyle("-fx-background-color: #F8FAFC; -fx-padding: 12; -fx-background-radius: 8px; "
                         + "-fx-border-color: #E2E8F0; -fx-border-radius: 8px;");

        HBox checkoutActions = new HBox(10);
        Button clearBtn = new Button("Clear Cart");
        clearBtn.getStyleClass().add("btn-secondary");
        clearBtn.setOnAction(e -> {
            cartItems.clear();
            discountField.setText("0.00");
            recalculateTotals();
        });

        Button checkoutBtn = new Button("Complete Sale & Generate Invoice");
        checkoutBtn.getStyleClass().add("btn-success");
        checkoutBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(checkoutBtn, Priority.ALWAYS);
        checkoutBtn.setOnAction(e -> completeSale());
        checkoutActions.getChildren().addAll(clearBtn, checkoutBtn);

        rightPane.getChildren().addAll(cartTitle, cartTable, qtyControls, custRow, discRow, totalsBox, checkoutActions);

        HBox layout = new HBox(16, leftPane, rightPane);
        layout.setPadding(new Insets(12, 0, 0, 0));
        return layout;
    }

    private VBox buildScannedDetailsCard() {
        VBox box = new VBox(6);
        box.setStyle("-fx-background-color: #F8FAFC; -fx-padding: 10 12 10 12; -fx-background-radius: 8px; "
                   + "-fx-border-color: #E2E8F0; -fx-border-radius: 8px;");

        Label hdr = new Label("Last Scanned RFID Product Details");
        hdr.setStyle("-fx-font-size: 12.5px; -fx-font-weight: bold; -fx-text-fill: #1E3A8A;");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(4);
        for (int i = 0; i < 6; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            if (i % 2 == 1) {
                cc.setHgrow(Priority.ALWAYS);
            }
            grid.getColumnConstraints().add(cc);
        }

        detailNameVal.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A;");
        detailSellPriceVal.setStyle("-fx-font-weight: bold; -fx-text-fill: #059669;");
        detailUidVal.setStyle("-fx-font-family: 'Consolas', 'Monospaced'; -fx-font-weight: bold;");
        detailDescVal.setWrapText(true);

        grid.addRow(0, mutedLabel("RFID UID:"), detailUidVal, mutedLabel("Product ID:"), detailIdVal, mutedLabel("Stock:"), detailStockVal);
        grid.addRow(1, mutedLabel("Name:"), detailNameVal, mutedLabel("Category:"), detailCategoryVal, mutedLabel("Min Stock:"), detailMinStockVal);
        grid.addRow(2, mutedLabel("Brand:"), detailBrandVal, mutedLabel("Selling Price:"), detailSellPriceVal, mutedLabel("Purchase:"), detailBuyPriceVal);
        grid.add(mutedLabel("Description:"), 0, 3);
        grid.add(detailDescVal, 1, 3, 5, 1);

        box.getChildren().addAll(hdr, grid);
        return box;
    }

    private Label mutedLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11.5px; -fx-font-weight: 600;");
        return l;
    }

    private Parent buildHistoryPane() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12, 0, 0, 0));

        HBox top = new HBox(10);
        top.getStyleClass().add("card");
        top.setAlignment(Pos.CENTER_LEFT);
        Label lbl = new Label("Completed Invoices (MySQL)");
        lbl.getStyleClass().add("section-heading");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Button viewInvBtn = new Button("View / Print Selected Invoice");
        viewInvBtn.getStyleClass().add("btn-primary");
        viewInvBtn.setOnAction(e -> viewSelectedInvoice());
        Button refreshBtn = new Button("Refresh");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> loadHistory());
        top.getChildren().addAll(lbl, sp, viewInvBtn, refreshBtn);

        TableColumn<Sale, String> invCol = new TableColumn<>("Invoice #");
        invCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getInvoiceNumber()));

        TableColumn<Sale, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.dateTime(c.getValue().getSaleDate())));

        TableColumn<Sale, String> custCol = new TableColumn<>("Customer");
        custCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCustomerName()));

        TableColumn<Sale, String> payCol = new TableColumn<>("Payment");
        payCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPaymentMethod()));

        TableColumn<Sale, String> subCol = new TableColumn<>("Subtotal");
        subCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getSubtotal())));

        TableColumn<Sale, String> discCol = new TableColumn<>("Discount");
        discCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getDiscountAmount())));

        TableColumn<Sale, String> totCol = new TableColumn<>("Total");
        totCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getTotalAmount())));

        historyTable.getColumns().setAll(List.of(invCol, dateCol, custCol, payCol, subCol, discCol, totCol));
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        historyTable.setPlaceholder(new Label("No sales history recorded yet."));
        VBox.setVgrow(historyTable, Priority.ALWAYS);

        box.getChildren().addAll(top, historyTable);
        return box;
    }

    @Override
    public void refreshData() {
        searchCatalog();
        loadHistory();
        refreshSerialPorts();
        updateSerialBadge(AppContext.getInstance().getRfidSerialReceiver().getStatus());
    }

    private void searchCatalog() {
        String kw = productSearchField.getText();
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getProductService().searchProducts(kw),
                list -> catalogTable.setItems(FXCollections.observableArrayList(list)),
                err -> UiHelper.showError("Product Search Failed", err)
        );
    }

    private void loadHistory() {
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getSalesService().getRecentSales(100),
                list -> historyTable.setItems(FXCollections.observableArrayList(list)),
                err -> UiHelper.showError("Load Sales History Failed", err)
        );
    }

    private void refreshSerialPorts() {
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getRfidSerialReceiver().listAvailablePorts(),
                ports -> {
                    List<String> labels = ports.stream()
                            .map(RfidSerialReceiver.SerialPortInfo::displayLabel)
                            .toList();
                    String prev = serialPortBox.getEditor().getText();
                    if (prev == null || prev.isBlank()) {
                        prev = serialPortBox.getValue();
                    }
                    serialPortBox.setItems(FXCollections.observableArrayList(labels));
                    if (prev != null && !prev.isBlank()) {
                        serialPortBox.setValue(prev);
                    } else if (!labels.isEmpty()) {
                        serialPortBox.getSelectionModel().selectFirst();
                    }
                },
                ignored -> {}
        );
    }

    private void toggleSerialFromPos() {
        var receiver = AppContext.getInstance().getRfidSerialReceiver();
        if (receiver.isRunning()) {
            serialConnectBtn.setDisable(true);
            AsyncTaskUtil.runAsync(
                    () -> {
                        receiver.disconnect();
                        return receiver.getStatus();
                    },
                    status -> {
                        serialConnectBtn.setDisable(false);
                        updateSerialBadge(status);
                    },
                    err -> {
                        serialConnectBtn.setDisable(false);
                        UiHelper.showError("Disconnect Failed", err);
                    }
            );
            return;
        }
        String rawPort = serialPortBox.getEditor().getText();
        if (rawPort == null || rawPort.isBlank()) {
            rawPort = serialPortBox.getValue();
        }
        String portName = RfidSerialReceiver.extractSystemPortName(rawPort);
        if (portName.isBlank()) {
            UiHelper.showError("No COM Port", "Connect ESP32 via USB and select a COM port first.");
            return;
        }
        String rawBaud = serialBaudBox.getEditor().getText();
        if (rawBaud == null || rawBaud.isBlank()) {
            rawBaud = serialBaudBox.getValue();
        }
        int baudRate;
        try {
            baudRate = ValidationUtil.parsePositiveInt(rawBaud, "Baud Rate");
        } catch (Exception ex) {
            UiHelper.showError("Invalid Baud Rate", ex);
            return;
        }
        serialConnectBtn.setDisable(true);
        AsyncTaskUtil.runAsync(
                () -> {
                    receiver.connect(portName, baudRate);
                    return receiver.getStatus();
                },
                status -> {
                    serialConnectBtn.setDisable(false);
                    updateSerialBadge(status);
                },
                err -> {
                    serialConnectBtn.setDisable(false);
                    updateSerialBadge(receiver.getStatus());
                    UiHelper.showError("ESP32 Connection Failed", err);
                }
        );
    }

    private void updateSerialBadge(RfidSerialReceiver.ConnectionStatus status) {
        boolean running = AppContext.getInstance().getRfidSerialReceiver().isRunning();
        if (running) {
            serialConnectBtn.setText("Disconnect");
            serialConnectBtn.getStyleClass().setAll("btn-danger");
        } else {
            serialConnectBtn.setText("Connect ESP32");
            serialConnectBtn.getStyleClass().setAll("btn-success");
        }

        serialConnBadge.getStyleClass().removeAll("badge-ok", "badge-low", "badge-out");
        switch (status.state()) {
            case CONNECTED -> {
                serialConnBadge.setText("Connected (" + status.portName() + ")");
                serialConnBadge.getStyleClass().add("badge-ok");
            }
            case RECONNECTING -> {
                serialConnBadge.setText("Reconnecting...");
                serialConnBadge.getStyleClass().add("badge-low");
            }
            case ERROR -> {
                serialConnBadge.setText("Unavailable");
                serialConnBadge.getStyleClass().add("badge-out");
            }
            default -> {
                serialConnBadge.setText("Disconnected");
                serialConnBadge.getStyleClass().add("badge-low");
            }
        }
    }

    private void registerRfidListener() {
        var ctx = AppContext.getInstance();
        ctx.getRfidScanService().addListener(result ->
                Platform.runLater(() -> handleRfidScanResult(result)));
        ctx.getRfidSerialReceiver().addStatusListener(status ->
                Platform.runLater(() -> {
                    updateSerialBadge(status);
                    if (status.state() == RfidSerialReceiver.ConnectionState.CONNECTED) {
                        setBanner("banner-success", "ESP32 Connected on " + status.portName()
                                + " (" + status.baudRate() + " baud). Tap any RFID card.", null);
                    } else if (status.state() == RfidSerialReceiver.ConnectionState.RECONNECTING
                            || status.state() == RfidSerialReceiver.ConnectionState.ERROR) {
                        setBanner("banner-warning", status.message(), null);
                    }
                }));
    }

    private void triggerManualRfid() {
        String uid = rfidInputField.getText();
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getRfidScanService().processScan(uid),
                ignored -> rfidInputField.clear(),
                err -> UiHelper.showError("RFID Scan Failed", err)
        );
    }

    private void handleRfidScanResult(RfidScanResult result) {
        if (AppContext.getInstance().getRfidScanService().isCaptureMode()) {
            return;
        }
        switch (result.status()) {
            case MATCHED -> {
                Product p = result.product();
                showScannedProductDetails(p, result.uid());
                addProductToCartFromScan(p);
            }
            case UNKNOWN_UID -> {
                showUnregisteredProductDetails(result.uid());
                setBanner("banner-danger", "Product Not Registered (UID: " + result.uid() + ")", result.uid());
            }
            case OUT_OF_STOCK -> {
                if (result.product() != null) {
                    showScannedProductDetails(result.product(), result.uid());
                }
                setBanner("banner-warning", result.message(), null);
            }
            case DUPLICATE_IGNORED -> {
                // Keep previous product details visible, just note debounce quietly
            }
            case INVALID_UID, ERROR -> setBanner("banner-danger", result.message(), null);
        }
    }

    private void showScannedProductDetails(Product p, String uid) {
        String cur = AppContext.getInstance().getCurrencySymbol();
        detailUidVal.setText(uid != null && !uid.isBlank() ? uid : (p.getRfidUid() == null ? "-" : p.getRfidUid()));
        detailIdVal.setText("#" + p.getProductId());
        detailNameVal.setText(p.getProductName());
        detailCategoryVal.setText(p.getCategory());
        detailBrandVal.setText(p.getBrand() == null || p.getBrand().isBlank() ? "-" : p.getBrand());
        detailBuyPriceVal.setText(cur + FormatUtil.money(p.getPurchasePrice()));
        detailSellPriceVal.setText(cur + FormatUtil.money(p.getSellingPrice()));
        detailStockVal.setText(p.getAvailableQuantity() + " (" + p.getStockStatus() + ")");
        detailMinStockVal.setText(String.valueOf(p.getMinimumStock()));
        detailDescVal.setText(p.getDescription() == null || p.getDescription().isBlank() ? "-" : p.getDescription());
    }

    private void showUnregisteredProductDetails(String uid) {
        detailUidVal.setText(uid);
        detailIdVal.setText("-");
        detailNameVal.setText("Product Not Registered");
        detailCategoryVal.setText("-");
        detailBrandVal.setText("-");
        detailBuyPriceVal.setText("-");
        detailSellPriceVal.setText("-");
        detailStockVal.setText("-");
        detailMinStockVal.setText("-");
        detailDescVal.setText("Click 'Register This RFID Card' above to save product details for UID " + uid + ".");
    }

    private void setBanner(String styleClass, String message, String unknownUidToRegister) {
        rfidBannerBox.getStyleClass().removeAll("banner-info", "banner-success", "banner-warning", "banner-danger");
        rfidBannerBox.getStyleClass().add(styleClass);
        rfidStatusLabel.setText(message);
        this.lastUnknownUid = unknownUidToRegister;
        boolean showReg = unknownUidToRegister != null && onRegisterUidRequested != null;
        registerUnknownBtn.setVisible(showReg);
        registerUnknownBtn.setManaged(showReg);
    }

    private void addSelectedToCart() {
        Product sel = catalogTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiHelper.showError("No Selection", "Select a product from the catalog first.");
            return;
        }
        showScannedProductDetails(sel, sel.getRfidUid());
        addProductToCart(sel, true);
    }

    private void addProductToCartFromScan(Product product) {
        addProductToCart(product, false);
    }

    private void addProductToCart(Product product, boolean showModalOnLimit) {
        if (product.getAvailableQuantity() <= 0) {
            String msg = "Out of Stock: '" + product.getProductName() + "' has 0 units available.";
            setBanner("banner-warning", msg, null);
            if (showModalOnLimit) {
                UiHelper.showError("Out of Stock", msg);
            }
            return;
        }
        for (CartItem existing : cartItems) {
            if (existing.getProductId() == product.getProductId()) {
                if (existing.getQuantity() + 1 > product.getAvailableQuantity()) {
                    String msg = "Stock Limit Reached for '" + product.getProductName()
                               + "' (Max available: " + product.getAvailableQuantity() + ").";
                    setBanner("banner-warning", msg, null);
                    if (showModalOnLimit) {
                        UiHelper.showError("Stock Limit Reached", msg);
                    }
                    return;
                }
                existing.setQuantity(existing.getQuantity() + 1);
                cartTable.refresh();
                recalculateTotals();
                setBanner("banner-success", "Added +1 '" + product.getProductName()
                        + "' (Cart Qty: " + existing.getQuantity() + " / Stock: " + product.getAvailableQuantity() + ").", null);
                return;
            }
        }
        cartItems.add(new CartItem(product, 1, product.getSellingPrice()));
        recalculateTotals();
        setBanner("banner-success", "Scanned & Added '" + product.getProductName()
                + "' (Price: " + AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(product.getSellingPrice())
                + ", Stock: " + product.getAvailableQuantity() + ").", null);
    }

    private void adjustCartQty(int delta) {
        CartItem sel = cartTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        int next = sel.getQuantity() + delta;
        if (next <= 0) {
            cartItems.remove(sel);
        } else if (next > sel.getAvailableStock()) {
            UiHelper.showError("Stock Limit", "Available stock is " + sel.getAvailableStock() + ".");
            return;
        } else {
            sel.setQuantity(next);
            cartTable.refresh();
        }
        recalculateTotals();
    }

    private void setExactCartQty() {
        CartItem sel = cartTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Update Quantity: " + sel.getProductName());
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        TextField qtyF = new TextField(String.valueOf(sel.getQuantity()));
        VBox box = new VBox(8, new Label("Quantity (Max " + sel.getAvailableStock() + "):"), qtyF);
        box.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(box);

        dialog.showAndWait().ifPresent(res -> {
            if (res == ButtonType.OK) {
                try {
                    int qty = ValidationUtil.parsePositiveInt(qtyF.getText(), "Quantity");
                    if (qty > sel.getAvailableStock()) {
                        UiHelper.showError("Stock Limit", "Cannot exceed available stock (" + sel.getAvailableStock() + ").");
                        return;
                    }
                    sel.setQuantity(qty);
                    cartTable.refresh();
                    recalculateTotals();
                } catch (Exception ex) {
                    UiHelper.showError("Invalid Quantity", ex);
                }
            }
        });
    }

    private void recalculateTotals() {
        BigDecimal sub = BigDecimal.ZERO;
        for (CartItem item : cartItems) {
            sub = sub.add(item.getLineTotal());
        }
        BigDecimal disc = BigDecimal.ZERO;
        try {
            if (!discountField.getText().isBlank()) {
                disc = new BigDecimal(discountField.getText().trim());
                if (disc.signum() < 0) disc = BigDecimal.ZERO;
            }
        } catch (NumberFormatException ignored) {
            disc = BigDecimal.ZERO;
        }
        BigDecimal total = sub.subtract(disc);
        if (total.signum() < 0) total = BigDecimal.ZERO;

        String cur = AppContext.getInstance().getCurrencySymbol();
        subtotalLabel.setText(cur + FormatUtil.money(sub));
        totalLabel.setText(cur + FormatUtil.money(total));
    }

    private void completeSale() {
        if (cartItems.isEmpty()) {
            UiHelper.showError("Empty Cart", "Add at least one item to the billing cart.");
            return;
        }
        try {
            BigDecimal discount = ValidationUtil.parseNonNegativeDecimal(
                    discountField.getText().isBlank() ? "0" : discountField.getText(), "Discount");
            var ctx = AppContext.getInstance();

            Sale completedSale = ctx.getSalesService().checkout(
                    customerField.getText(),
                    paymentBox.getValue(),
                    discount,
                    List.copyOf(cartItems),
                    null
            );
            cartItems.clear();
            discountField.setText("0.00");
            customerField.setText("Walk-in Customer");
            recalculateTotals();
            refreshData();
            setBanner("banner-success", "Payment completed! Invoice " + completedSale.getInvoiceNumber()
                    + " saved and stock updated.", null);
            showInvoiceDialog(completedSale, completedSale.getItems());
        } catch (Exception ex) {
            UiHelper.showError("Checkout Rolled Back", ex);
        }
    }

    private void viewSelectedInvoice() {
        Sale sel = historyTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiHelper.showError("No Selection", "Select a sale invoice from history.");
            return;
        }
        try {
            List<SaleItem> items = AppContext.getInstance().getSalesService().getSaleItems(sel.getSaleId());
            showInvoiceDialog(sel, items);
        } catch (Exception ex) {
            UiHelper.showError("Load Invoice Failed", ex);
        }
    }

    private void showInvoiceDialog(Sale sale, List<SaleItem> items) {
        Map<String, String> shop = Map.of();
        try {
            shop = AppContext.getInstance().getSettingsService().loadSettings();
        } catch (Exception ignored) {}

        String shopName = shop.getOrDefault("shop.name", "Stationery Shop");
        String shopAddr = shop.getOrDefault("shop.address", "");
        String shopPhone = shop.getOrDefault("shop.phone", "");
        String cur = AppContext.getInstance().getCurrencySymbol();

        StringBuilder sb = new StringBuilder();
        sb.append("====================================================\n");
        sb.append("  ").append(shopName).append("\n");
        if (!shopAddr.isBlank()) sb.append("  ").append(shopAddr).append("\n");
        if (!shopPhone.isBlank()) sb.append("  Tel: ").append(shopPhone).append("\n");
        sb.append("====================================================\n");
        sb.append("Invoice #: ").append(sale.getInvoiceNumber()).append("\n");
        sb.append("Date     : ").append(FormatUtil.dateTime(sale.getSaleDate())).append("\n");
        sb.append("Customer : ").append(sale.getCustomerName()).append("\n");
        sb.append("Payment  : ").append(sale.getPaymentMethod()).append("\n");
        sb.append("----------------------------------------------------\n");
        sb.append(String.format("%-24s %4s %9s %10s\n", "Item", "Qty", "Price", "Total"));
        sb.append("----------------------------------------------------\n");
        for (SaleItem item : items) {
            String name = item.getProductName().length() > 24
                    ? item.getProductName().substring(0, 21) + "..."
                    : item.getProductName();
            sb.append(String.format("%-24s %4d %9s %10s\n",
                    name, item.getQuantity(),
                    FormatUtil.money(item.getUnitPrice()),
                    FormatUtil.money(item.getLineTotal())));
        }
        sb.append("----------------------------------------------------\n");
        sb.append(String.format("%-38s %11s\n", "Subtotal:", cur + FormatUtil.money(sale.getSubtotal())));
        sb.append(String.format("%-38s %11s\n", "Discount:", cur + FormatUtil.money(sale.getDiscountAmount())));
        sb.append(String.format("%-38s %11s\n", "TOTAL:", cur + FormatUtil.money(sale.getTotalAmount())));
        sb.append("====================================================\n");
        sb.append("           Thank you for your business!\n");

        TextArea area = new TextArea(sb.toString());
        area.setEditable(false);
        area.setStyle("-fx-font-family: 'Consolas', 'Monospaced'; -fx-font-size: 12.5px;");
        area.setPrefSize(470, 420);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Invoice " + sale.getInvoiceNumber());
        ButtonType printType = new ButtonType("Print Invoice", ButtonBar.ButtonData.LEFT);
        ButtonType exportType = new ButtonType("Save Receipt (.txt)", ButtonBar.ButtonData.LEFT);
        dialog.getDialogPane().getButtonTypes().addAll(printType, exportType, ButtonType.CLOSE);
        dialog.getDialogPane().setContent(area);

        dialog.showAndWait().ifPresent(res -> {
            if (res == printType) {
                PrinterJob job = PrinterJob.createPrinterJob();
                if (job != null && job.showPrintDialog(dialog.getOwner())) {
                    if (job.printPage(area)) {
                        job.endJob();
                    }
                }
            } else if (res == exportType) {
                FileChooser chooser = new FileChooser();
                chooser.setTitle("Save Invoice Receipt");
                chooser.setInitialFileName(sale.getInvoiceNumber() + ".txt");
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Text Receipt", "*.txt"));
                File file = chooser.showSaveDialog(tabPane.getScene().getWindow());
                if (file != null) {
                    try (PrintWriter out = new PrintWriter(file, StandardCharsets.UTF_8)) {
                        out.print(sb.toString());
                        UiHelper.showInfo("Receipt Saved", "Saved invoice to:\n" + file.getAbsolutePath());
                    } catch (Exception ex) {
                        UiHelper.showError("Save Receipt Failed", ex);
                    }
                }
            }
        });
    }
}
