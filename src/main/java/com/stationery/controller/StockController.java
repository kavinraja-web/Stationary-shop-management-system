package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.model.Product;
import com.stationery.model.StockHistoryEntry;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.FormatUtil;
import com.stationery.util.UiHelper;
import com.stationery.util.ValidationUtil;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * Screen 4: Stock Management (Current stock, Low-stock warnings, Restock, Adjust, Stock History).
 */
public class StockController extends BaseViewController {

    private final VBox root = new VBox(14);
    private final Label warningBanner = new Label();
    private final CheckBox lowStockOnlyCheck = new CheckBox("Show Low-Stock Only");
    private final CheckBox selectedHistoryOnlyCheck = new CheckBox("Selected Product History");
    private final TableView<Product> stockTable = new TableView<>();
    private final TableView<StockHistoryEntry> historyTable = new TableView<>();
    private List<Product> cachedProducts = List.of();

    public StockController() {
        buildUi();
    }

    @Override
    public Parent getView() {
        return root;
    }

    private void buildUi() {
        warningBanner.getStyleClass().add("banner-warning");
        warningBanner.setMaxWidth(Double.MAX_VALUE);
        warningBanner.setVisible(false);
        warningBanner.setManaged(false);

        HBox toolbar = new HBox(10);
        toolbar.getStyleClass().add("card");
        toolbar.setAlignment(Pos.CENTER_LEFT);

        lowStockOnlyCheck.setOnAction(e -> applyFilter());
        selectedHistoryOnlyCheck.setOnAction(e -> refreshSelectedHistory());
        stockTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (selectedHistoryOnlyCheck.isSelected()) {
                refreshSelectedHistory();
            }
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button restockBtn = new Button("+ Restock Selected");
        restockBtn.getStyleClass().add("btn-success");
        restockBtn.setOnAction(e -> openRestockDialog());

        Button adjustBtn = new Button("Adjust Stock");
        adjustBtn.getStyleClass().add("btn-navy");
        adjustBtn.setOnAction(e -> openAdjustDialog());

        Button refreshBtn = new Button("Refresh");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refreshData());

        toolbar.getChildren().addAll(lowStockOnlyCheck, selectedHistoryOnlyCheck, spacer, restockBtn, adjustBtn, refreshBtn);

        // Stock Table
        TableColumn<Product, String> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getProductId())));
        idCol.setMaxWidth(65);

        TableColumn<Product, String> nameCol = new TableColumn<>("Product");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<Product, String> catCol = new TableColumn<>("Category");
        catCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCategory()));

        TableColumn<Product, String> qtyCol = new TableColumn<>("Available Qty");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getAvailableQuantity())));

        TableColumn<Product, String> minCol = new TableColumn<>("Min Stock");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getMinimumStock())));

        TableColumn<Product, String> statusCol = new TableColumn<>("Status");
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStockStatus()));
        UiHelper.applyStockBadgeFactory(statusCol);

        stockTable.getColumns().setAll(List.of(idCol, nameCol, catCol, qtyCol, minCol, statusCol));
        stockTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        stockTable.setPlaceholder(new Label("No products found."));

        // Stock History Table
        TableColumn<StockHistoryEntry, String> hDateCol = new TableColumn<>("Timestamp");
        hDateCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.dateTime(c.getValue().getChangedAt())));

        TableColumn<StockHistoryEntry, String> hProdCol = new TableColumn<>("Product");
        hProdCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<StockHistoryEntry, String> hTypeCol = new TableColumn<>("Type");
        hTypeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getChangeType()));

        TableColumn<StockHistoryEntry, String> hDeltaCol = new TableColumn<>("Change");
        hDeltaCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().getQuantityChange() > 0 ? "+" : "") + c.getValue().getQuantityChange()));

        TableColumn<StockHistoryEntry, String> hBeforeCol = new TableColumn<>("Prev -> New");
        hBeforeCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getPreviousQuantity() + " -> " + c.getValue().getNewQuantity()));

        TableColumn<StockHistoryEntry, String> hNoteCol = new TableColumn<>("Reference / Notes");
        hNoteCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().getReferenceCode() != null ? c.getValue().getReferenceCode() + " | " : "")
                + (c.getValue().getNotes() != null ? c.getValue().getNotes() : "")));

        historyTable.getColumns().setAll(List.of(hDateCol, hProdCol, hTypeCol, hDeltaCol, hBeforeCol, hNoteCol));
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        historyTable.setPlaceholder(new Label("No stock movements logged yet."));

        VBox topBox = new VBox(8, new Label("Current Inventory Levels"), stockTable);
        ((Label) topBox.getChildren().get(0)).getStyleClass().add("section-heading");
        topBox.getStyleClass().add("card");
        VBox.setVgrow(stockTable, Priority.ALWAYS);

        VBox bottomBox = new VBox(8, new Label("Stock Movement Audit History"), historyTable);
        ((Label) bottomBox.getChildren().get(0)).getStyleClass().add("section-heading");
        bottomBox.getStyleClass().add("card");
        VBox.setVgrow(historyTable, Priority.ALWAYS);

        SplitPane split = new SplitPane(topBox, bottomBox);
        split.setOrientation(javafx.geometry.Orientation.VERTICAL);
        split.setDividerPositions(0.55);
        VBox.setVgrow(split, Priority.ALWAYS);

        root.getChildren().addAll(warningBanner, toolbar, split);
    }

    @Override
    public void refreshData() {
        var ctx = AppContext.getInstance();
        Product sel = stockTable.getSelectionModel().getSelectedItem();
        Integer filterProductId = selectedHistoryOnlyCheck.isSelected() && sel != null
                ? sel.getProductId() : null;
        record StockPayload(List<Product> products, List<StockHistoryEntry> history) {}

        AsyncTaskUtil.runAsync(
                () -> new StockPayload(
                        ctx.getProductService().getAllProducts(),
                        filterProductId == null
                                ? ctx.getStockService().getRecentHistory(100)
                                : ctx.getStockService().getProductHistory(filterProductId, 100)
                ),
                payload -> {
                    cachedProducts = payload.products();
                    long outCount = cachedProducts.stream().filter(p -> p.getAvailableQuantity() <= 0).count();
                    long lowCount = cachedProducts.stream().filter(Product::isLowStock).count();
                    if (lowCount > 0 || outCount > 0) {
                        warningBanner.setText("Inventory Alert: " + lowCount
                                + " product(s) at or below minimum stock (" + outCount + " out of stock).");
                        warningBanner.setVisible(true);
                        warningBanner.setManaged(true);
                    } else {
                        warningBanner.setVisible(false);
                        warningBanner.setManaged(false);
                    }
                    applyFilter();
                    historyTable.setItems(FXCollections.observableArrayList(payload.history()));
                },
                err -> UiHelper.showError("Stock Load Failed", err)
        );
    }

    private void refreshSelectedHistory() {
        var ctx = AppContext.getInstance();
        Product sel = stockTable.getSelectionModel().getSelectedItem();
        if (selectedHistoryOnlyCheck.isSelected() && sel == null) {
            historyTable.setItems(FXCollections.observableArrayList());
            return;
        }
        AsyncTaskUtil.runAsync(
                () -> selectedHistoryOnlyCheck.isSelected()
                        ? ctx.getStockService().getProductHistory(sel.getProductId(), 100)
                        : ctx.getStockService().getRecentHistory(100),
                list -> historyTable.setItems(FXCollections.observableArrayList(list)),
                err -> UiHelper.showError("Load Stock History Failed", err)
        );
    }

    private void applyFilter() {
        List<Product> shown = lowStockOnlyCheck.isSelected()
                ? cachedProducts.stream().filter(Product::isLowStock).toList()
                : cachedProducts;
        stockTable.setItems(FXCollections.observableArrayList(shown));
    }

    private void openRestockDialog() {
        Product sel = stockTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiHelper.showError("No Selection", "Select a product to restock.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Restock: " + sel.getProductName());
        dialog.setHeaderText("Current Available Quantity: " + sel.getAvailableQuantity());

        ButtonType confirmType = new ButtonType("Confirm Restock", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(confirmType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));

        TextField qtyField = new TextField();
        qtyField.setPromptText("Units to add (> 0)");
        TextField notesField = new TextField("Shelf replenishment");

        grid.addRow(0, new Label("Quantity to Add:"), qtyField);
        grid.addRow(1, new Label("Notes:"), notesField);
        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().ifPresent(res -> {
            if (res == confirmType) {
                try {
                    int addQty = ValidationUtil.parsePositiveInt(qtyField.getText(), "Quantity to add");
                    AppContext.getInstance().getStockService().restockProduct(
                            sel.getProductId(), addQty, null, notesField.getText());
                    refreshData();
                } catch (Exception ex) {
                    UiHelper.showError("Restock Failed", ex);
                }
            }
        });
    }

    private void openAdjustDialog() {
        Product sel = stockTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiHelper.showError("No Selection", "Select a product to adjust.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Adjust Stock: " + sel.getProductName());
        dialog.setHeaderText("Current Stock: " + sel.getAvailableQuantity() + " (Negative stock is blocked)");

        ButtonType confirmType = new ButtonType("Save Adjustment", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(confirmType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));

        TextField targetField = new TextField(String.valueOf(sel.getAvailableQuantity()));
        TextField reasonField = new TextField();
        reasonField.setPromptText("e.g. Physical stock audit correction");

        grid.addRow(0, new Label("New Quantity (>= 0):"), targetField);
        grid.addRow(1, new Label("Reason (Required):"), reasonField);
        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().ifPresent(res -> {
            if (res == confirmType) {
                try {
                    int target = ValidationUtil.parseNonNegativeInt(targetField.getText(), "New quantity");
                    AppContext.getInstance().getStockService().adjustStock(
                            sel.getProductId(), target, reasonField.getText());
                    refreshData();
                } catch (Exception ex) {
                    UiHelper.showError("Stock Adjustment Failed", ex);
                }
            }
        });
    }
}
