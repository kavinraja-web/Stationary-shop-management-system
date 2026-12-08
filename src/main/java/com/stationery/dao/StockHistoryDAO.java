package com.stationery.dao;

import com.stationery.model.StockHistoryEntry;
import com.stationery.util.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC Data Access Object for stock_history audit logs.
 */
public class StockHistoryDAO {

    public void insertInTransaction(Connection conn, int productId, Integer vendorId, String changeType,
                                    int quantityChange, int previousQty, int newQty,
                                    String referenceCode, String notes) throws SQLException {
        String sql = "INSERT INTO stock_history (product_id, vendor_id, change_type, quantity_change, "
                   + "previous_quantity, new_quantity, reference_code, notes) "
                   + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, productId);
            if (vendorId == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, vendorId);
            }
            ps.setString(3, changeType);
            ps.setInt(4, quantityChange);
            ps.setInt(5, previousQty);
            ps.setInt(6, newQty);
            ps.setString(7, referenceCode);
            ps.setString(8, notes);
            ps.executeUpdate();
        }
    }

    public List<StockHistoryEntry> findRecent(int limit) throws SQLException {
        return queryHistory(null, limit);
    }

    public List<StockHistoryEntry> findByProductId(int productId, int limit) throws SQLException {
        return queryHistory(productId, limit);
    }

    private List<StockHistoryEntry> queryHistory(Integer productId, int limit) throws SQLException {
        String where = productId == null ? "" : "WHERE sh.product_id = ? ";
        String sql = "SELECT sh.history_id, sh.product_id, p.product_name, sh.vendor_id, v.vendor_name, "
                   + "sh.change_type, sh.quantity_change, sh.previous_quantity, sh.new_quantity, "
                   + "sh.reference_code, sh.notes, sh.changed_at "
                   + "FROM stock_history sh "
                   + "JOIN products p ON sh.product_id = p.product_id "
                   + "LEFT JOIN vendors v ON sh.vendor_id = v.vendor_id "
                   + where
                   + "ORDER BY sh.changed_at DESC, sh.history_id DESC LIMIT ?";
        List<StockHistoryEntry> list = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = 1;
            if (productId != null) {
                ps.setInt(idx++, productId);
            }
            ps.setInt(idx, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    StockHistoryEntry e = new StockHistoryEntry();
                    e.setHistoryId(rs.getInt("history_id"));
                    e.setProductId(rs.getInt("product_id"));
                    e.setProductName(rs.getString("product_name"));
                    int vid = rs.getInt("vendor_id");
                    e.setVendorId(rs.wasNull() ? null : vid);
                    e.setVendorName(rs.getString("vendor_name"));
                    e.setChangeType(rs.getString("change_type"));
                    e.setQuantityChange(rs.getInt("quantity_change"));
                    e.setPreviousQuantity(rs.getInt("previous_quantity"));
                    e.setNewQuantity(rs.getInt("new_quantity"));
                    e.setReferenceCode(rs.getString("reference_code"));
                    e.setNotes(rs.getString("notes"));
                    Timestamp ts = rs.getTimestamp("changed_at");
                    if (ts != null) {
                        e.setChangedAt(ts.toLocalDateTime());
                    }
                    list.add(e);
                }
            }
        }
        return list;
    }
}
