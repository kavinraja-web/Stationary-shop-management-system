package com.stationery.service;

import com.stationery.dao.ProductDAO;
import com.stationery.dao.StockHistoryDAO;
import com.stationery.model.Product;
import com.stationery.util.Database;
import com.stationery.util.ValidationUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Business logic for stationery product CRUD and initial stock auditing.
 */
public class ProductService {

    private final ProductDAO productDAO = new ProductDAO();
    private final StockHistoryDAO stockHistoryDAO = new StockHistoryDAO();

    public List<Product> getAllProducts() throws SQLException {
        return productDAO.findAll();
    }

    public List<Product> searchProducts(String keyword) throws SQLException {
        if (keyword == null || keyword.isBlank()) {
            return productDAO.findAll();
        }
        return productDAO.search(keyword);
    }

    public List<Product> getLowStockProducts() throws SQLException {
        return productDAO.findLowStock();
    }

    public Product findByRfidUid(String uid) throws SQLException {
        return productDAO.findByRfidUid(uid);
    }

    public int addProduct(Product product) throws SQLException {
        validateProduct(product);
        productDAO.ensureExtendedColumns();
        ensureUniqueRfidUid(product.getRfidUid(), 0);

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int id = productDAO.insert(conn, product);
                if (product.getAvailableQuantity() > 0) {
                    stockHistoryDAO.insertInTransaction(
                            conn,
                            id,
                            null,
                            "INITIAL",
                            product.getAvailableQuantity(),
                            0,
                            product.getAvailableQuantity(),
                            "INIT-" + id,
                            "Initial stock created with item"
                    );
                }
                conn.commit();
                return id;
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public boolean updateProduct(Product product) throws SQLException {
        if (product.getProductId() <= 0) {
            throw new IllegalArgumentException("Valid Product ID is required.");
        }
        validateProduct(product);
        productDAO.ensureExtendedColumns();
        ensureUniqueRfidUid(product.getRfidUid(), product.getProductId());
        return productDAO.update(product);
    }

    public boolean deleteProduct(int productId) throws SQLException {
        return productDAO.delete(productId);
    }

    private void ensureUniqueRfidUid(String rfidUid, int excludeProductId) throws SQLException {
        if (rfidUid == null || rfidUid.isBlank()) {
            return;
        }
        Product existing = productDAO.findByRfidUid(rfidUid);
        if (existing != null && existing.getProductId() != excludeProductId) {
            throw new IllegalArgumentException(
                    "RFID UID '" + rfidUid + "' is already registered to '"
                    + existing.getProductName() + "' (Product ID #" + existing.getProductId()
                    + "). Duplicate RFID UID registration is not allowed.");
        }
    }

    private void validateProduct(Product p) {
        p.setProductName(ValidationUtil.requireNonBlank(p.getProductName(), "Product name"));
        p.setCategory(ValidationUtil.requireNonBlank(p.getCategory(), "Category"));
        p.setBrand(p.getBrand() == null ? "" : p.getBrand().trim());
        p.setDescription(p.getDescription() == null ? "" : p.getDescription().trim());
        if (p.getPurchasePrice() == null || p.getPurchasePrice().signum() < 0) {
            throw new IllegalArgumentException("Purchase price cannot be negative.");
        }
        if (p.getSellingPrice() == null || p.getSellingPrice().signum() < 0) {
            throw new IllegalArgumentException("Selling price cannot be negative.");
        }
        if (p.getAvailableQuantity() < 0) {
            throw new IllegalArgumentException("Available quantity cannot be negative.");
        }
        if (p.getMinimumStock() < 0) {
            throw new IllegalArgumentException("Minimum stock cannot be negative.");
        }
        p.setRfidUid(ValidationUtil.normalizeOptionalRfid(p.getRfidUid()));
    }
}
