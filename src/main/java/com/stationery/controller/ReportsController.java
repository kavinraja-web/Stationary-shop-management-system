package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.dao.ReportDAO;
import com.stationery.model.Product;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.FormatUtil;
import com.stationery.util.UiHelper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Operational Reports (Daily Sales & Profit, Monthly Sales & Profit, Best Sellers, Low Stock).
 */
public class ReportsController extends BaseViewController {

    private final VBox root = new VBox(14);
    private final Label revenueBanner = new Label("Total Net Revenue (Profit): 0.00");
    private final TabPane tabPane = new TabPane();

    private final TableView<ReportDAO.SalesSummaryRow> dailyTable = new TableView<>();
    private final TableView<ReportDAO.SalesSummaryRow> monthlyTable = new TableView<>();
    private final TableView<ReportDAO.BestSellerRow> bestSellerTable = new TableView<>();
    private final TableView<Product> lowStockTable = new TableView<>();

    public ReportsController() {
        buildUi();
    }

    @Override
    public Parent getView() {
        return root;
    }

    private void buildUi() {
        HBox header = new HBox(12);
        header.getStyleClass().add("card");
        header.setAlignment(Pos.CENTER_LEFT);

        revenueBanner.setStyle("-fx-font-size: 15.5px; -fx-font-weight: bold; -fx-text-fill: #1E3A8A;");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button exportBtn = new Button("Export Active Tab to CSV");
        exportBtn.getStyleClass().add("btn-primary");
        exportBtn.setOnAction(e -> exportActiveTabCsv());

        Button refreshBtn = new Button("Refresh Reports");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refreshData());

        header.getChildren().addAll(revenueBanner, sp, exportBtn, refreshBtn);

        configureSummaryTable(dailyTable, "Date");
        configureSummaryTable(monthlyTable, "Month (YYYY-MM)");
        configureBestSellerTable();
        configureLowStockTable();

        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.getTabs().addAll(
                new Tab("Daily Sales & Profit", dailyTable),
                new Tab("Monthly Sales & Profit", monthlyTable),
                new Tab("Best-Selling Products", bestSellerTable),
                new Tab("Low-Stock Report", lowStockTable)
        );
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        root.getChildren().addAll(header, tabPane);
    }

    private void configureSummaryTable(TableView<ReportDAO.SalesSummaryRow> table, String periodHeader) {
        TableColumn<ReportDAO.SalesSummaryRow, String> pCol = new TableColumn<>(periodHeader);
        pCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().periodLabel()));

        TableColumn<ReportDAO.SalesSummaryRow, String> cCol = new TableColumn<>("Invoices");
        cCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().invoiceCount())));

        TableColumn<ReportDAO.SalesSummaryRow, String> sCol = new TableColumn<>("Gross Sales");
        sCol.setCellValueFactory(c -> new SimpleStringProperty(
                AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(c.getValue().grossSales())));

        TableColumn<ReportDAO.SalesSummaryRow, String> rCol = new TableColumn<>("Net Profit (Selling - Purchase)");
        rCol.setCellValueFactory(c -> new SimpleStringProperty(
                AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(c.getValue().netProfit())));

        table.getColumns().setAll(List.of(pCol, cCol, sCol, rCol));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label("No sales records available."));
    }

    private void configureBestSellerTable() {
        TableColumn<ReportDAO.BestSellerRow, String> idCol = new TableColumn<>("Product ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().productId())));

        TableColumn<ReportDAO.BestSellerRow, String> nameCol = new TableColumn<>("Product Name");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().productName()));

        TableColumn<ReportDAO.BestSellerRow, String> catCol = new TableColumn<>("Category");
        catCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));

        TableColumn<ReportDAO.BestSellerRow, String> unitCol = new TableColumn<>("Units Sold");
        unitCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().unitsSold())));

        TableColumn<ReportDAO.BestSellerRow, String> salesCol = new TableColumn<>("Gross Sales");
        salesCol.setCellValueFactory(c -> new SimpleStringProperty(
                AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(c.getValue().grossSales())));

        TableColumn<ReportDAO.BestSellerRow, String> revCol = new TableColumn<>("Net Profit");
        revCol.setCellValueFactory(c -> new SimpleStringProperty(
                AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(c.getValue().netProfit())));

        bestSellerTable.getColumns().setAll(List.of(idCol, nameCol, catCol, unitCol, salesCol, revCol));
        bestSellerTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        bestSellerTable.setPlaceholder(new Label("No product sales recorded yet."));
    }

    private void configureLowStockTable() {
        TableColumn<Product, String> idCol = new TableColumn<>("Product ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getProductId())));

        TableColumn<Product, String> nameCol = new TableColumn<>("Product Name");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<Product, String> catCol = new TableColumn<>("Category");
        catCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCategory()));

        TableColumn<Product, String> qtyCol = new TableColumn<>("Available");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getAvailableQuantity())));

        TableColumn<Product, String> minCol = new TableColumn<>("Min Stock");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getMinimumStock())));

        TableColumn<Product, String> stCol = new TableColumn<>("Status");
        stCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStockStatus()));
        UiHelper.applyStockBadgeFactory(stCol);

        lowStockTable.getColumns().setAll(List.of(idCol, nameCol, catCol, qtyCol, minCol, stCol));
        lowStockTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        lowStockTable.setPlaceholder(new Label("All products are above minimum stock."));
    }

    @Override
    public void refreshData() {
        var rs = AppContext.getInstance().getReportService();
        record ReportsBundle(
                ReportDAO.DashboardStats stats,
                List<ReportDAO.SalesSummaryRow> daily,
                List<ReportDAO.SalesSummaryRow> monthly,
                List<ReportDAO.BestSellerRow> bestSellers,
                List<Product> lowStock
        ) {}

        AsyncTaskUtil.runAsync(
                () -> new ReportsBundle(
                        rs.getDashboardStats(),
                        rs.getDailySales(30),
                        rs.getMonthlySales(),
                        rs.getBestSellingProducts(25),
                        rs.getLowStockReport()
                ),
                b -> {
                    String cur = AppContext.getInstance().getCurrencySymbol();
                    var st = b.stats();
                    revenueBanner.setText(String.format(
                            "Net Profit (Selling - Purchase): %s%s   |   Total Sales: %s%s   |   Today: %s%s (%d sales)",
                            cur, FormatUtil.money(st.totalNetProfit()),
                            cur, FormatUtil.money(st.totalGrossSales()),
                            cur, FormatUtil.money(st.todaySalesRevenue()),
                            st.todaySalesCount()
                    ));
                    dailyTable.setItems(FXCollections.observableArrayList(b.daily()));
                    monthlyTable.setItems(FXCollections.observableArrayList(b.monthly()));
                    bestSellerTable.setItems(FXCollections.observableArrayList(b.bestSellers()));
                    lowStockTable.setItems(FXCollections.observableArrayList(b.lowStock()));
                },
                err -> UiHelper.showError("Reports Load Failed", err)
        );
    }

    @SuppressWarnings("unchecked")
    private void exportActiveTabCsv() {
        Tab selected = tabPane.getSelectionModel().getSelectedItem();
        if (selected == null || !(selected.getContent() instanceof TableView<?> tv)) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Report CSV");
        chooser.setInitialFileName(selected.getText().toLowerCase().replace(' ', '_') + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        File file = chooser.showSaveDialog(root.getScene().getWindow());
        if (file == null) {
            return;
        }
        try (PrintWriter out = new PrintWriter(file, StandardCharsets.UTF_8)) {
            var cols = (List<TableColumn<Object, ?>>) (List<?>) tv.getColumns();
            for (int i = 0; i < cols.size(); i++) {
                if (i > 0) out.print(",");
                out.print(escapeCsv(cols.get(i).getText()));
            }
            out.println();

            for (Object row : tv.getItems()) {
                for (int i = 0; i < cols.size(); i++) {
                    if (i > 0) out.print(",");
                    Object cellVal = cols.get(i).getCellData(row);
                    out.print(escapeCsv(cellVal == null ? "" : cellVal.toString()));
                }
                out.println();
            }
            UiHelper.showInfo("CSV Exported", "Saved report to:\n" + file.getAbsolutePath());
        } catch (Exception ex) {
            UiHelper.showError("CSV Export Failed", ex);
        }
    }

    private String escapeCsv(String val) {
        return "\"" + val.replace("\"", "\"\"") + "\"";
    }
}
