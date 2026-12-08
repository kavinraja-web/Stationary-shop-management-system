package com.stationery.controller;

import com.stationery.AppContext;
import com.stationery.dao.ReportDAO;
import com.stationery.model.Product;
import com.stationery.model.Sale;
import com.stationery.util.AsyncTaskUtil;
import com.stationery.util.FormatUtil;
import com.stationery.util.UiHelper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Collections;
import java.util.List;

/**
 * Screen 1: Live MySQL-backed Dashboard displaying KPIs (including Net Profit = Selling - Purchase),
 * Low-Stock items, Recent Sales, and Daily Sales/Profit Chart.
 */
public class DashboardController extends BaseViewController {

    private final ScrollPane scrollPane = new ScrollPane();
    private final VBox root = new VBox(18);

    private final Label totalProductsVal = new Label("0");
    private final Label lowStockSub = new Label("0 low-stock item(s)");
    private final Label todaySalesVal = new Label("0.00");
    private final Label todayCountSub = new Label("0 invoice(s) today");
    private final Label totalSalesVal = new Label("0.00");
    private final Label totalCountSub = new Label("0 total invoice(s)");
    private final Label totalRevenueVal = new Label("0.00");
    private final Label profitSub = new Label("Selling - Purchase cost");

    private final TableView<Product> lowStockTable = new TableView<>();
    private final TableView<Sale> recentSalesTable = new TableView<>();
    private final BarChart<String, Number> salesChart;

    public DashboardController() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setLabel("Date");
        yAxis.setLabel("Amount");
        salesChart = new BarChart<>(xAxis, yAxis);
        salesChart.setTitle("Recent Daily Sales & Net Profit (MySQL)");
        salesChart.setLegendVisible(true);
        salesChart.setAnimated(false);
        salesChart.setPrefHeight(260);
        buildUi();
    }

    @Override
    public Parent getView() {
        return scrollPane;
    }

    private void buildUi() {
        root.setPadding(new Insets(2));

        // KPI Row
        GridPane kpiGrid = new GridPane();
        kpiGrid.setHgap(14);
        kpiGrid.setVgap(14);

        VBox card1 = UiHelper.createKpiCard("Total Products", totalProductsVal, "kpi-navy");
        lowStockSub.setStyle("-fx-text-fill: #B45309; -fx-font-size: 11.5px; -fx-font-weight: 600;");
        card1.getChildren().add(lowStockSub);

        VBox card2 = UiHelper.createKpiCard("Today's Sales", todaySalesVal, "kpi-blue");
        todayCountSub.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11.5px;");
        card2.getChildren().add(todayCountSub);

        VBox card3 = UiHelper.createKpiCard("Total Sales", totalSalesVal, "kpi-emerald");
        totalCountSub.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11.5px;");
        card3.getChildren().add(totalCountSub);

        VBox card4 = UiHelper.createKpiCard("Total Revenue (Profit)", totalRevenueVal, "kpi-amber");
        profitSub.setStyle("-fx-text-fill: #059669; -fx-font-size: 11.5px; -fx-font-weight: 600;");
        card4.getChildren().add(profitSub);

        for (int i = 0; i < 4; i++) {
            javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
            cc.setPercentWidth(25);
            kpiGrid.getColumnConstraints().add(cc);
        }
        kpiGrid.add(card1, 0, 0);
        kpiGrid.add(card2, 1, 0);
        kpiGrid.add(card3, 2, 0);
        kpiGrid.add(card4, 3, 0);

        // Tables Row
        VBox lowStockCard = buildLowStockCard();
        VBox recentSalesCard = buildRecentSalesCard();
        HBox.setHgrow(lowStockCard, Priority.ALWAYS);
        HBox.setHgrow(recentSalesCard, Priority.ALWAYS);
        HBox tablesRow = new HBox(16, lowStockCard, recentSalesCard);

        // Sales Summary Chart Card
        VBox chartCard = new VBox(10);
        chartCard.getStyleClass().add("card");
        HBox chartHeader = new HBox(10);
        Label chartTitle = new Label("Sales & Profit Summary");
        chartTitle.getStyleClass().add("section-heading");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button refreshBtn = new Button("Refresh Dashboard");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refreshData());
        chartHeader.getChildren().addAll(chartTitle, spacer, refreshBtn);
        chartCard.getChildren().addAll(chartHeader, salesChart);

        root.getChildren().addAll(kpiGrid, tablesRow, chartCard);

        scrollPane.setContent(root);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
    }

    private VBox buildLowStockCard() {
        Label heading = new Label("Low-Stock Products");
        heading.getStyleClass().add("section-heading");

        TableColumn<Product, String> nameCol = new TableColumn<>("Product");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));

        TableColumn<Product, String> qtyCol = new TableColumn<>("Available");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getAvailableQuantity())));

        TableColumn<Product, String> minCol = new TableColumn<>("Min Stock");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getMinimumStock())));

        TableColumn<Product, String> statusCol = new TableColumn<>("Status");
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStockStatus()));
        UiHelper.applyStockBadgeFactory(statusCol);

        lowStockTable.getColumns().setAll(List.of(nameCol, qtyCol, minCol, statusCol));
        lowStockTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        lowStockTable.setPrefHeight(240);
        lowStockTable.setPlaceholder(new Label("No low-stock products in MySQL."));

        VBox card = new VBox(10, heading, lowStockTable);
        card.getStyleClass().add("card");
        return card;
    }

    private VBox buildRecentSalesCard() {
        Label heading = new Label("Recent Sales");
        heading.getStyleClass().add("section-heading");

        TableColumn<Sale, String> invCol = new TableColumn<>("Invoice");
        invCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getInvoiceNumber()));

        TableColumn<Sale, String> custCol = new TableColumn<>("Customer");
        custCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCustomerName()));

        TableColumn<Sale, String> totalCol = new TableColumn<>("Total");
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(
                AppContext.getInstance().getCurrencySymbol() + FormatUtil.money(c.getValue().getTotalAmount())));

        TableColumn<Sale, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(FormatUtil.dateTime(c.getValue().getSaleDate())));

        recentSalesTable.getColumns().setAll(List.of(invCol, custCol, totalCol, dateCol));
        recentSalesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        recentSalesTable.setPrefHeight(240);
        recentSalesTable.setPlaceholder(new Label("No sales recorded yet."));

        VBox card = new VBox(10, heading, recentSalesTable);
        card.getStyleClass().add("card");
        return card;
    }

    @Override
    public void refreshData() {
        var ctx = AppContext.getInstance();
        record DashboardPayload(
                ReportDAO.DashboardStats stats,
                List<Product> lowStock,
                List<Sale> recentSales,
                List<ReportDAO.SalesSummaryRow> dailySales
        ) {}

        AsyncTaskUtil.runAsync(
                () -> new DashboardPayload(
                        ctx.getReportService().getDashboardStats(),
                        ctx.getProductService().getLowStockProducts(),
                        ctx.getSalesService().getRecentSales(10),
                        ctx.getReportService().getDailySales(7)
                ),
                payload -> {
                    String cur = ctx.getCurrencySymbol();
                    var st = payload.stats();
                    totalProductsVal.setText(String.valueOf(st.totalProducts()));
                    lowStockSub.setText(st.lowStockCount() + " low-stock item(s)");

                    todaySalesVal.setText(cur + FormatUtil.money(st.todaySalesRevenue()));
                    todayCountSub.setText(st.todaySalesCount() + " invoice(s) today");

                    totalSalesVal.setText(cur + FormatUtil.money(st.totalGrossSales()));
                    totalCountSub.setText(st.totalSalesCount() + " total invoice(s)");

                    totalRevenueVal.setText(cur + FormatUtil.money(st.totalNetProfit()));
                    profitSub.setText("Today's Profit: " + cur + FormatUtil.money(st.todayNetProfit())
                            + " (Selling - Purchase)");

                    lowStockTable.setItems(FXCollections.observableArrayList(payload.lowStock()));
                    recentSalesTable.setItems(FXCollections.observableArrayList(payload.recentSales()));

                    XYChart.Series<String, Number> salesSeries = new XYChart.Series<>();
                    salesSeries.setName("Gross Sales");
                    XYChart.Series<String, Number> profitSeries = new XYChart.Series<>();
                    profitSeries.setName("Net Profit (Selling - Purchase)");

                    List<ReportDAO.SalesSummaryRow> reversed = new java.util.ArrayList<>(payload.dailySales());
                    Collections.reverse(reversed);
                    for (var row : reversed) {
                        salesSeries.getData().add(new XYChart.Data<>(row.periodLabel(), row.grossSales()));
                        profitSeries.getData().add(new XYChart.Data<>(row.periodLabel(), row.netProfit()));
                    }
                    salesChart.getData().setAll(List.of(salesSeries, profitSeries));
                },
                err -> UiHelper.showError("Dashboard Load Failed", err)
        );
    }
}
