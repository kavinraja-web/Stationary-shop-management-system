package com.stationery.service;

import com.stationery.dao.ProductDAO;
import com.stationery.dao.ReportDAO;
import com.stationery.model.Product;

import java.sql.SQLException;
import java.util.List;

/**
 * Aggregated reporting and dashboard statistics service.
 */
public class ReportService {

    private final ReportDAO reportDAO = new ReportDAO();
    private final ProductDAO productDAO = new ProductDAO();

    public ReportDAO.DashboardStats getDashboardStats() throws SQLException {
        return reportDAO.getDashboardStats();
    }

    public List<ReportDAO.SalesSummaryRow> getDailySales(int daysLimit) throws SQLException {
        return reportDAO.getDailySales(daysLimit);
    }

    public List<ReportDAO.SalesSummaryRow> getMonthlySales() throws SQLException {
        return reportDAO.getMonthlySales();
    }

    public List<ReportDAO.BestSellerRow> getBestSellingProducts(int limit) throws SQLException {
        return reportDAO.getBestSellingProducts(limit);
    }

    public List<Product> getLowStockReport() throws SQLException {
        return productDAO.findLowStock();
    }
}
