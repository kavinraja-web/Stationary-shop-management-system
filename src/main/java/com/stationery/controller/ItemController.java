package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.model.Product;
import com.stationery.rfid.RfidScanListener;
import com.stationery.rfid.RfidScanResult;
import com.stationery.util.AsyncTaskUtil;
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
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * Screen 3: Item Management (Add, Edit, Delete, Search products with Brand, Description & RFID registration).
 */
public class ItemController extends BaseViewController {

    private final VBox root = new VBox(14);
    private final TextField searchField = new TextField();
    private final TableView<Product> table = new TableView<>();

    public ItemController() {
        buildUi();
    }

    @Override
    public Parent getView() {
        return root;
    }

    private void buildUi() {
        HBox toolbar = new HBox(10);
        toolbar.getStyleClass().add("card");
        toolbar.setAlignment(Pos.CENTER_LEFT);

        searchField.setPromptText("Search by Product ID, Name, Category, Brand, Description, or RFID UID...");
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchField.setOnAction(e -> performSearch());

        Button searchBtn = new Button("Search");
        searchBtn.getStyleClass().add("btn-navy");
        searchBtn.setOnAction(e -> performSearch());

        Button addBtn = new Button("+ Add Product");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setOnAction(e -> openProductDialog(null, null));

        Button editBtn = new Button("Edit / Assign RFID");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.setOnAction(e -> {
            Product sel = table.getSelectionModel().getSelectedItem();
            if (sel == null) {
                UiHelper.showError("No Selection", "Select a product row to edit.");
                return;
            }
            openProductDialog(sel, null);
        });

        Button deleteBtn = new Button("Delete Selected");
        deleteBtn.getStyleClass().add("btn-danger");
        deleteBtn.setOnAction(e -> handleDelete());

        toolbar.getChildren().addAll(searchField, searchBtn, addBtn, editBtn, deleteBtn);

        TableColumn<Product, String> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getProductId())));
        idCol.setMaxWidth(60);

        TableColumn<Product, String> nameCol = new TableColumn<>("Product Name");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<Product, String> catCol = new TableColumn<>("Category");
        catCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCategory()));

        TableColumn<Product, String> brandCol = new TableColumn<>("Brand");
        brandCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getBrand() == null || c.getValue().getBrand().isBlank() ? "-" : c.getValue().getBrand()));

        TableColumn<Product, String> buyCol = new TableColumn<>("Purchase");
        buyCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getPurchasePrice())));

        TableColumn<Product, String> sellCol = new TableColumn<>("Selling");
        sellCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.money(c.getValue().getSellingPrice())));

        TableColumn<Product, String> qtyCol = new TableColumn<>("Stock");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getAvailableQuantity())));
        qtyCol.setMaxWidth(75);

        TableColumn<Product, String> minCol = new TableColumn<>("Min");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getMinimumStock())));
        minCol.setMaxWidth(65);

        TableColumn<Product, String> rfidCol = new TableColumn<>("RFID UID");
        rfidCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRfidUid() == null ? "-" : c.getValue().getRfidUid()));

        TableColumn<Product, String> descCol = new TableColumn<>("Description");
        descCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getDescription() == null || c.getValue().getDescription().isBlank()
                        ? "-" : c.getValue().getDescription()));

        table.getColumns().setAll(List.of(idCol, nameCol, catCol, brandCol, buyCol, sellCol, qtyCol, minCol, rfidCol, descCol));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label("No products found in MySQL."));
        VBox.setVgrow(table, Priority.ALWAYS);

        root.getChildren().addAll(toolbar, table);
    }

    @Override
    public void refreshData() {
        performSearch();
    }

    private void performSearch() {
        String kw = searchField.getText();
        AsyncTaskUtil.runAsync(
                () -> AppContext.getInstance().getProductService().searchProducts(kw),
                list -> table.setItems(FXCollections.observableArrayList(list)),
                err -> UiHelper.showError("Load Products Failed", err)
        );
    }

    /**
     * Opens the Add Product dialog pre-filled with a scanned unregistered RFID UID.
     */
    public void openRegisterWithRfidUid(String prefilledUid, Runnable onSaved) {
        openProductDialog(null, prefilledUid, onSaved);
    }

    private void openProductDialog(Product existing, String prefilledUid) {
        openProductDialog(existing, prefilledUid, null);
    }

    private void openProductDialog(Product existing, String prefilledUid, Runnable onSaved) {
        boolean isEdit = existing != null;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(isEdit ? "Edit Product #" + existing.getProductId() : "Register New Product");

        ButtonType saveType = new ButtonType(isEdit ? "Update Product" : "Save Product", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));
        grid.setPrefWidth(540);

        TextField nameF = new TextField(isEdit ? existing.getProductName() : "");
        TextField catF = new TextField(isEdit ? existing.getCategory() : "");
        TextField brandF = new TextField(isEdit && existing.getBrand() != null ? existing.getBrand() : "");
        brandF.setPromptText("e.g. Classmate, Reynolds, Faber-Castell");
        TextField buyF = new TextField(isEdit ? existing.getPurchasePrice().toPlainString() : "");
        TextField sellF = new TextField(isEdit ? existing.getSellingPrice().toPlainString() : "");
        TextField qtyF = new TextField(isEdit ? String.valueOf(existing.getAvailableQuantity()) : "0");
        TextField minF = new TextField(isEdit ? String.valueOf(existing.getMinimumStock()) : "10");

        String initialUid = isEdit && existing.getRfidUid() != null
                ? existing.getRfidUid()
                : (prefilledUid != null ? prefilledUid : "");
        TextField rfidF = new TextField(initialUid);
        rfidF.setPromptText("Tap RFID card on reader or enter UID (e.g. C169EE66)");
        HBox.setHgrow(rfidF, Priority.ALWAYS);

        Button scanCaptureBtn = new Button("Capture Tap");
        scanCaptureBtn.getStyleClass().add("btn-navy");

        Label rfidCaptureHint = new Label(
                AppContext.getInstance().getRfidSerialReceiver().isConnected()
                        ? "ESP32 connected: tap an RFID card anytime while this window is open to fill UID."
                        : "Connect ESP32 in Settings/POS to capture tags automatically, or type the UID."
        );
        rfidCaptureHint.getStyleClass().add("banner-info");
        rfidCaptureHint.setWrapText(true);
        rfidCaptureHint.setMaxWidth(Double.MAX_VALUE);

        HBox rfidRow = new HBox(8, rfidF, scanCaptureBtn);
        rfidRow.setAlignment(Pos.CENTER_LEFT);

        TextArea descF = new TextArea(isEdit && existing.getDescription() != null ? existing.getDescription() : "");
        descF.setPromptText("Optional product description, pack size, color, or notes");
        descF.setPrefRowCount(2);
        descF.setWrapText(true);

        GridPane.setHgrow(nameF, Priority.ALWAYS);
        grid.addRow(0, new Label("Product Name *:"), nameF);
        grid.addRow(1, new Label("Category *:"), catF);
        grid.addRow(2, new Label("Brand:"), brandF);
        grid.addRow(3, new Label("Purchase Price *:"), buyF);
        grid.addRow(4, new Label("Selling Price *:"), sellF);
        grid.addRow(5, new Label("Available Stock *:"), qtyF);
        grid.addRow(6, new Label("Minimum Stock *:"), minF);
        grid.addRow(7, new Label("RFID UID:"), rfidRow);
        grid.add(rfidCaptureHint, 1, 8);
        grid.addRow(9, new Label("Description:"), descF);

        dialog.getDialogPane().setContent(grid);

        var scanService = AppContext.getInstance().getRfidScanService();
        RfidScanListener captureListener = result -> Platform.runLater(() -> {
            if (result.status() == RfidScanResult.Status.INVALID_UID
                    || result.status() == RfidScanResult.Status.DUPLICATE_IGNORED) {
                return;
            }
            String scannedUid = result.uid();
            rfidF.setText(scannedUid);
            if (result.product() != null && (!isEdit || result.product().getProductId() != existing.getProductId())) {
                rfidCaptureHint.getStyleClass().setAll("banner-danger");
                rfidCaptureHint.setText("Duplicate UID warning: '" + scannedUid + "' is already registered to '"
                        + result.product().getProductName() + "' (ID #" + result.product().getProductId() + ").");
            } else {
                rfidCaptureHint.getStyleClass().setAll("banner-success");
                rfidCaptureHint.setText("Captured RFID UID: " + scannedUid + " (ready to save).");
            }
        });

        scanCaptureBtn.setOnAction(e -> {
            scanService.clearDebounce(rfidF.getText());
            rfidCaptureHint.getStyleClass().setAll("banner-info");
            rfidCaptureHint.setText("Waiting for next RFID card tap on ESP32...");
        });

        scanService.setCaptureMode(true);
        scanService.addListener(captureListener);
        dialog.setOnHidden(e -> {
            scanService.removeListener(captureListener);
            scanService.setCaptureMode(false);
        });

        dialog.showAndWait().ifPresent(res -> {
            if (res == saveType) {
                try {
                    Product p = isEdit ? existing : new Product();
                    p.setProductName(ValidationUtil.requireNonBlank(nameF.getText(), "Product name"));
                    p.setCategory(ValidationUtil.requireNonBlank(catF.getText(), "Category"));
                    p.setBrand(brandF.getText().trim());
                    p.setPurchasePrice(ValidationUtil.parseNonNegativeDecimal(buyF.getText(), "Purchase price"));
                    p.setSellingPrice(ValidationUtil.parseNonNegativeDecimal(sellF.getText(), "Selling price"));
                    p.setAvailableQuantity(ValidationUtil.parseNonNegativeInt(qtyF.getText(), "Available quantity"));
                    p.setMinimumStock(ValidationUtil.parseNonNegativeInt(minF.getText(), "Minimum stock"));
                    p.setDescription(descF.getText().trim());
                    p.setRfidUid(ValidationUtil.normalizeOptionalRfid(rfidF.getText()));

                    var service = AppContext.getInstance().getProductService();
                    if (isEdit) {
                        service.updateProduct(p);
                    } else {
                        service.addProduct(p);
                    }
                    if (p.getRfidUid() != null) {
                        scanService.clearDebounce(p.getRfidUid());
                    }
                    refreshData();
                    if (onSaved != null) {
                        onSaved.run();
                    }
                } catch (Exception ex) {
                    UiHelper.showError("Save Product Failed", ex);
                }
            }
        });
    }

    private void handleDelete() {
        Product sel = table.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiHelper.showError("No Selection", "Select a product row to delete.");
            return;
        }
        if (!UiHelper.confirm("Delete Product",
                "Delete '" + sel.getProductName() + "' (ID #" + sel.getProductId() + ")?")) {
            return;
        }
        try {
            AppContext.getInstance().getProductService().deleteProduct(sel.getProductId());
            refreshData();
        } catch (Exception ex) {
            UiHelper.showError("Cannot Delete Product",
                    "Product may be referenced in existing sales records.\nDetails: " + UiHelper.rootMessage(ex));
        }
    }
}
