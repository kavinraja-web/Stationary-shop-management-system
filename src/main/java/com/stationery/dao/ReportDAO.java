package com.stationery.dao;

import com.stationery.util.Database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC Data Access Object for Dashboard KPIs and Operational Reports.
 * Computes both gross sales and net profit (selling revenue minus product purchase cost).
 */
public class ReportDAO {

    public record DashboardStats(
            int totalProducts,
            int totalSalesCount,
            int todaySalesCount,
            BigDecimal todaySalesRevenue,
            BigDecimal todayPurchaseCost,
            BigDecimal totalGrossSales,
            BigDecimal totalPurchaseCost,
            int lowStockCount
    ) {
        public BigDecimal todayNetProfit() {
            return safe(todaySalesRevenue).subtract(safe(todayPurchaseCost));
        }

        public BigDecimal totalNetProfit() {
            return safe(totalGrossSales).subtract(safe(totalPurchaseCost));
        }

        private static BigDecimal safe(BigDecimal val) {
            return val == null ? BigDecimal.ZERO : val;
        }
    }

    public record SalesSummaryRow(String periodLabel, int invoiceCount, BigDecimal grossSales, BigDecimal netProfit) {}

    public record BestSellerRow(int productId, String productName, String category,
                                int unitsSold, BigDecimal grossSales, BigDecimal netProfit) {}

    public DashboardStats getDashboardStats() throws SQLException {
        String sql = "SELECT "
                   + "(SELECT COUNT(*) FROM products) AS total_products, "
                   + "(SELECT COUNT(*) FROM sales) AS total_sales_count, "
                   + "(SELECT COUNT(*) FROM sales WHERE DATE(sale_date) = CURDATE()) AS today_sales_count, "
                   + "(SELECT COALESCE(SUM(total_amount), 0.00) FROM sales WHERE DATE(sale_date) = CURDATE()) AS today_revenue, "
                   + "(SELECT COALESCE(SUM(si.quantity * p.purchase_price), 0.00) "
                   + "   FROM sale_items si "
                   + "   JOIN sales s ON si.sale_id = s.sale_id "
                   + "   JOIN products p ON si.product_id = p.product_id "
                   + "   WHERE DATE(s.sale_date) = CURDATE()) AS today_cost, "
                   + "(SELECT COALESCE(SUM(total_amount), 0.00) FROM sales) AS total_gross_sales, "
                   + "(SELECT COALESCE(SUM(si.quantity * p.purchase_price), 0.00) "
                   + "   FROM sale_items si "
                   + "   JOIN products p ON si.product_id = p.product_id) AS total_cost, "
                   + "(SELECT COUNT(*) FROM products WHERE available_quantity <= minimum_stock) AS low_stock_count";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new DashboardStats(
                        rs.getInt("total_products"),
                        rs.getInt("total_sales_count"),
                        rs.getInt("today_sales_count"),
                        rs.getBigDecimal("today_revenue"),
                        rs.getBigDecimal("today_cost"),
                        rs.getBigDecimal("total_gross_sales"),
                        rs.getBigDecimal("total_cost"),
                        rs.getInt("low_stock_count")
                );
            }
        }
        return new DashboardStats(0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0);
    }

    public List<SalesSummaryRow> getDailySales(int daysLimit) throws SQLException {
        String sql = "SELECT s_agg.period_label, s_agg.invoice_count, s_agg.gross_sales, "
                   + "(s_agg.gross_sales - COALESCE(c_agg.purchase_cost, 0.00)) AS net_profit "
                   + "FROM ("
                   + "   SELECT DATE(sale_date) AS dt, DATE_FORMAT(sale_date, '%Y-%m-%d') AS period_label, "
                   + "          COUNT(*) AS invoice_count, COALESCE(SUM(total_amount), 0.00) AS gross_sales "
                   + "   FROM sales GROUP BY DATE(sale_date), DATE_FORMAT(sale_date, '%Y-%m-%d')"
                   + ") s_agg "
                   + "LEFT JOIN ("
                   + "   SELECT DATE(s.sale_date) AS dt, "
                   + "          COALESCE(SUM(si.quantity * p.purchase_price), 0.00) AS purchase_cost "
                   + "   FROM sale_items si "
                   + "   JOIN sales s ON si.sale_id = s.sale_id "
                   + "   JOIN products p ON si.product_id = p.product_id "
                   + "   GROUP BY DATE(s.sale_date)"
                   + ") c_agg ON s_agg.dt = c_agg.dt "
                   + "ORDER BY s_agg.dt DESC LIMIT ?";
        List<SalesSummaryRow> list = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, daysLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new SalesSummaryRow(
                            rs.getString("period_label"),
                            rs.getInt("invoice_count"),
                            rs.getBigDecimal("gross_sales"),
                            rs.getBigDecimal("net_profit")
                    ));
                }
            }
        }
        return list;
    }

    public List<SalesSummaryRow> getMonthlySales() throws SQLException {
        String sql = "SELECT s_agg.period_label, s_agg.invoice_count, s_agg.gross_sales, "
                   + "(s_agg.gross_sales - COALESCE(c_agg.purchase_cost, 0.00)) AS net_profit "
                   + "FROM ("
                   + "   SELECT DATE_FORMAT(sale_date, '%Y-%m') AS period_label, "
                   + "          COUNT(*) AS invoice_count, COALESCE(SUM(total_amount), 0.00) AS gross_sales "
                   + "   FROM sales GROUP BY DATE_FORMAT(sale_date, '%Y-%m')"
                   + ") s_agg "
                   + "LEFT JOIN ("
                   + "   SELECT DATE_FORMAT(s.sale_date, '%Y-%m') AS period_label, "
                   + "          COALESCE(SUM(si.quantity * p.purchase_price), 0.00) AS purchase_cost "
                   + "   FROM sale_items si "
                   + "   JOIN sales s ON si.sale_id = s.sale_id "
                   + "   JOIN products p ON si.product_id = p.product_id "
                   + "   GROUP BY DATE_FORMAT(s.sale_date, '%Y-%m')"
                   + ") c_agg ON s_agg.period_label = c_agg.period_label "
                   + "ORDER BY s_agg.period_label DESC";
        List<SalesSummaryRow> list = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new SalesSummaryRow(
                        rs.getString("period_label"),
                        rs.getInt("invoice_count"),
                        rs.getBigDecimal("gross_sales"),
                        rs.getBigDecimal("net_profit")
                ));
            }
        }
        return list;
    }

    public List<BestSellerRow> getBestSellingProducts(int limit) throws SQLException {
        String sql = "SELECT si.product_id, si.product_name, COALESCE(p.category, 'N/A') AS category, "
                   + "SUM(si.quantity) AS units_sold, "
                   + "SUM(si.line_total) AS gross_sales, "
                   + "SUM(si.line_total - (si.quantity * COALESCE(p.purchase_price, 0.00))) AS net_profit "
                   + "FROM sale_items si "
                   + "LEFT JOIN products p ON si.product_id = p.product_id "
                   + "GROUP BY si.product_id, si.product_name, p.category "
                   + "ORDER BY units_sold DESC, net_profit DESC LIMIT ?";
        List<BestSellerRow> list = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new BestSellerRow(
                            rs.getInt("product_id"),
                            rs.getString("product_name"),
                            rs.getString("category"),
                            rs.getInt("units_sold"),
                            rs.getBigDecimal("gross_sales"),
                            rs.getBigDecimal("net_profit")
                    ));
                }
            }
        }
        return list;
    }
}
