package com.stationery.service;

import com.stationery.dao.ProductDAO;
import com.stationery.dao.StockHistoryDAO;
import com.stationery.model.StockHistoryEntry;
import com.stationery.util.Database;
import com.stationery.util.ValidationUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Transactional stock restocking, manual adjustment, and audit history service.
 * Enforces non-negative stock invariants inside MySQL transactions.
 */
public class StockService {

    private final ProductDAO productDAO = new ProductDAO();
    private final StockHistoryDAO stockHistoryDAO = new StockHistoryDAO();

    public void restockProduct(int productId, int quantityToAdd, Integer vendorId, String notes) throws SQLException {
        if (quantityToAdd <= 0) {
            throw new IllegalArgumentException("Restock quantity must be greater than zero.");
        }
        String cleanNotes = (notes == null || notes.isBlank()) ? "Manual restock" : notes.trim();

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Integer prevQty = productDAO.lockQuantityForUpdate(conn, productId);
                if (prevQty == null) {
                    throw new IllegalArgumentException("Product #" + productId + " not found.");
                }
                int newQty = prevQty + quantityToAdd;
                productDAO.updateQuantityInTransaction(conn, productId, newQty);
                stockHistoryDAO.insertInTransaction(
                        conn, productId, vendorId, "RESTOCK",
                        quantityToAdd, prevQty, newQty, "RST-" + productId, cleanNotes
                );
                conn.commit();
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public void adjustStock(int productId, int targetQuantity, String notes) throws SQLException {
        if (targetQuantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative.");
        }
        String cleanNotes = ValidationUtil.requireNonBlank(notes, "Adjustment reason");

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Integer prevQty = productDAO.lockQuantityForUpdate(conn, productId);
                if (prevQty == null) {
                    throw new IllegalArgumentException("Product #" + productId + " not found.");
                }
                int delta = targetQuantity - prevQty;
                if (delta == 0) {
                    conn.rollback();
                    return;
                }
                productDAO.updateQuantityInTransaction(conn, productId, targetQuantity);
                stockHistoryDAO.insertInTransaction(
                        conn, productId, null, "ADJUSTMENT",
                        delta, prevQty, targetQuantity, "ADJ-" + productId, cleanNotes
                );
                conn.commit();
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public List<StockHistoryEntry> getRecentHistory(int limit) throws SQLException {
        return stockHistoryDAO.findRecent(limit);
    }

    public List<StockHistoryEntry> getProductHistory(int productId, int limit) throws SQLException {
        return stockHistoryDAO.findByProductId(productId, limit);
    }
}
