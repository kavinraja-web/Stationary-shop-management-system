package com.stationery.dao;

import com.stationery.model.Sale;
import com.stationery.model.SaleItem;
import com.stationery.util.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC Data Access Object for sales headers and line items.
 */
public class SalesDAO {

    public int insertSaleHeader(Connection conn, Sale sale) throws SQLException {
        String sql = "INSERT INTO sales (invoice_number, customer_name, subtotal, discount_amount, "
                   + "total_amount, payment_method, user_id) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, sale.getInvoiceNumber());
            ps.setString(2, sale.getCustomerName());
            ps.setBigDecimal(3, sale.getSubtotal());
            ps.setBigDecimal(4, sale.getDiscountAmount());
            ps.setBigDecimal(5, sale.getTotalAmount());
            ps.setString(6, sale.getPaymentMethod());
            if (sale.getUserId() == null) {
                ps.setNull(7, Types.INTEGER);
            } else {
                ps.setInt(7, sale.getUserId());
            }
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    sale.setSaleId(id);
                    return id;
                }
            }
        }
        throw new SQLException("Failed to retrieve generated sale_id.");
    }

    public void insertSaleItem(Connection conn, SaleItem item) throws SQLException {
        String sql = "INSERT INTO sale_items (sale_id, product_id, product_name, quantity, unit_price, line_total) "
                   + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, item.getSaleId());
            ps.setInt(2, item.getProductId());
            ps.setString(3, item.getProductName());
            ps.setInt(4, item.getQuantity());
            ps.setBigDecimal(5, item.getUnitPrice());
            ps.setBigDecimal(6, item.getLineTotal());
            ps.executeUpdate();
        }
    }

    public List<Sale> findRecentSales(int limit) throws SQLException {
        String sql = "SELECT sale_id, invoice_number, sale_date, customer_name, subtotal, discount_amount, "
                   + "total_amount, payment_method, user_id FROM sales ORDER BY sale_date DESC, sale_id DESC LIMIT ?";
        List<Sale> sales = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sales.add(mapSale(rs));
                }
            }
        }
        return sales;
    }

    public List<SaleItem> findItemsBySaleId(int saleId) throws SQLException {
        String sql = "SELECT sale_item_id, sale_id, product_id, product_name, quantity, unit_price, line_total "
                   + "FROM sale_items WHERE sale_id = ? ORDER BY sale_item_id ASC";
        List<SaleItem> items = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SaleItem item = new SaleItem();
                    item.setSaleItemId(rs.getInt("sale_item_id"));
                    item.setSaleId(rs.getInt("sale_id"));
                    item.setProductId(rs.getInt("product_id"));
                    item.setProductName(rs.getString("product_name"));
                    item.setQuantity(rs.getInt("quantity"));
                    item.setUnitPrice(rs.getBigDecimal("unit_price"));
                    item.setLineTotal(rs.getBigDecimal("line_total"));
                    items.add(item);
                }
            }
        }
        return items;
    }

    private Sale mapSale(ResultSet rs) throws SQLException {
        Sale s = new Sale();
        s.setSaleId(rs.getInt("sale_id"));
        s.setInvoiceNumber(rs.getString("invoice_number"));
        Timestamp ts = rs.getTimestamp("sale_date");
        if (ts != null) {
            s.setSaleDate(ts.toLocalDateTime());
        }
        s.setCustomerName(rs.getString("customer_name"));
        s.setSubtotal(rs.getBigDecimal("subtotal"));
        s.setDiscountAmount(rs.getBigDecimal("discount_amount"));
        s.setTotalAmount(rs.getBigDecimal("total_amount"));
        s.setPaymentMethod(rs.getString("payment_method"));
        int uid = rs.getInt("user_id");
        s.setUserId(rs.wasNull() ? null : uid);
        return s;
    }
}
