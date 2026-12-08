package com.stationery.dao;

import com.stationery.model.Product;
import com.stationery.util.Database;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * JDBC Data Access Object for stationery products.
 */
public class ProductDAO {

    private static volatile boolean extendedColumnsVerified;

    private static final String BASE_SELECT =
            "SELECT product_id, product_name, category, COALESCE(brand, '') AS brand, "
          + "purchase_price, selling_price, available_quantity, minimum_stock, "
          + "COALESCE(description, '') AS description, rfid_uid, updated_at FROM products";

    /**
     * Non-destructively ensures the optional brand and description columns exist on existing databases.
     */
    public void ensureExtendedColumns() throws SQLException {
        if (extendedColumnsVerified) {
            return;
        }
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
        }
    }

    public void ensureExtendedColumns(Connection conn) throws SQLException {
        if (extendedColumnsVerified) {
            return;
        }
        synchronized (ProductDAO.class) {
            if (extendedColumnsVerified) {
                return;
            }
            DatabaseMetaData meta = conn.getMetaData();
            String catalog = conn.getCatalog();
            boolean hasBrand = columnExists(meta, catalog, "products", "brand");
            boolean hasDescription = columnExists(meta, catalog, "products", "description");

            try (Statement st = conn.createStatement()) {
                if (!hasBrand) {
                    st.execute("ALTER TABLE products ADD COLUMN brand VARCHAR(80) NOT NULL DEFAULT '' AFTER category");
                }
                if (!hasDescription) {
                    st.execute("ALTER TABLE products ADD COLUMN description TEXT NULL AFTER minimum_stock");
                }
            }
            extendedColumnsVerified = true;
        }
    }

    private boolean columnExists(DatabaseMetaData meta, String catalog, String table, String column)
            throws SQLException {
        try (ResultSet rs = meta.getColumns(catalog, null, table, column)) {
            return rs.next();
        }
    }

    public List<Product> findAll() throws SQLException {
        String sql = BASE_SELECT + " ORDER BY product_id ASC";
        List<Product> list = new ArrayList<>();
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public List<Product> search(String keyword) throws SQLException {
        String term = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        String compactTerm = "%" + (keyword == null ? "" : keyword.replaceAll("\\s+", "")) + "%";
        String sql = BASE_SELECT
                   + " WHERE CAST(product_id AS CHAR) LIKE ? "
                   + "   OR product_name LIKE ? "
                   + "   OR category LIKE ? "
                   + "   OR COALESCE(brand, '') LIKE ? "
                   + "   OR COALESCE(description, '') LIKE ? "
                   + "   OR REPLACE(COALESCE(rfid_uid, ''), ' ', '') LIKE ? "
                   + "ORDER BY product_name ASC";
        List<Product> list = new ArrayList<>();
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, term);
                ps.setString(2, term);
                ps.setString(3, term);
                ps.setString(4, term);
                ps.setString(5, term);
                ps.setString(6, compactTerm);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapRow(rs));
                    }
                }
            }
        }
        return list;
    }

    public List<Product> findLowStock() throws SQLException {
        String sql = BASE_SELECT + " WHERE available_quantity <= minimum_stock "
                   + "ORDER BY available_quantity ASC, product_name ASC";
        List<Product> list = new ArrayList<>();
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Product findById(int productId) throws SQLException {
        String sql = BASE_SELECT + " WHERE product_id = ?";
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, productId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? mapRow(rs) : null;
                }
            }
        }
    }

    public Product findByRfidUid(String rfidUid) throws SQLException {
        if (rfidUid == null || rfidUid.isBlank()) {
            return null;
        }
        String clean = rfidUid.replaceAll("\\s+", "").toUpperCase();
        String sql = BASE_SELECT + " WHERE REPLACE(UPPER(rfid_uid), ' ', '') = ? LIMIT 1";
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, clean);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? mapRow(rs) : null;
                }
            }
        }
    }

    public int insert(Connection conn, Product p) throws SQLException {
        String sql = "INSERT INTO products (product_name, category, brand, purchase_price, selling_price, "
                   + "available_quantity, minimum_stock, description, rfid_uid) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, p.getProductName());
            ps.setString(2, p.getCategory());
            ps.setString(3, p.getBrand() == null ? "" : p.getBrand().trim());
            ps.setBigDecimal(4, p.getPurchasePrice());
            ps.setBigDecimal(5, p.getSellingPrice());
            ps.setInt(6, p.getAvailableQuantity());
            ps.setInt(7, p.getMinimumStock());
            String desc = p.getDescription() == null ? "" : p.getDescription().trim();
            if (desc.isEmpty()) {
                ps.setNull(8, Types.VARCHAR);
            } else {
                ps.setString(8, desc);
            }
            if (p.getRfidUid() == null || p.getRfidUid().isBlank()) {
                ps.setNull(9, Types.VARCHAR);
            } else {
                ps.setString(9, p.getRfidUid().replaceAll("\\s+", "").toUpperCase());
            }
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    p.setProductId(id);
                    return id;
                }
            }
        }
        throw new SQLException("Failed to retrieve generated product_id.");
    }

    public boolean update(Product p) throws SQLException {
        String sql = "UPDATE products SET product_name = ?, category = ?, brand = ?, purchase_price = ?, "
                   + "selling_price = ?, available_quantity = ?, minimum_stock = ?, description = ?, rfid_uid = ? "
                   + "WHERE product_id = ?";
        try (Connection conn = Database.getConnection()) {
            ensureExtendedColumns(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, p.getProductName());
                ps.setString(2, p.getCategory());
                ps.setString(3, p.getBrand() == null ? "" : p.getBrand().trim());
                ps.setBigDecimal(4, p.getPurchasePrice());
                ps.setBigDecimal(5, p.getSellingPrice());
                ps.setInt(6, p.getAvailableQuantity());
                ps.setInt(7, p.getMinimumStock());
                String desc = p.getDescription() == null ? "" : p.getDescription().trim();
                if (desc.isEmpty()) {
                    ps.setNull(8, Types.VARCHAR);
                } else {
                    ps.setString(8, desc);
                }
                if (p.getRfidUid() == null || p.getRfidUid().isBlank()) {
                    ps.setNull(9, Types.VARCHAR);
                } else {
                    ps.setString(9, p.getRfidUid().replaceAll("\\s+", "").toUpperCase());
                }
                ps.setInt(10, p.getProductId());
                return ps.executeUpdate() > 0;
            }
        }
    }

    public boolean delete(int productId) throws SQLException {
        String sql = "DELETE FROM products WHERE product_id = ?";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, productId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Locks and reads current stock quantity inside an active JDBC transaction.
     */
    public Integer lockQuantityForUpdate(Connection conn, int productId) throws SQLException {
        String sql = "SELECT available_quantity FROM products WHERE product_id = ? FOR UPDATE";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("available_quantity") : null;
            }
        }
    }

    public boolean updateQuantityInTransaction(Connection conn, int productId, int newQuantity) throws SQLException {
        if (newQuantity < 0) {
            throw new SQLException("Stock quantity cannot be negative.");
        }
        String sql = "UPDATE products SET available_quantity = ? WHERE product_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, newQuantity);
            ps.setInt(2, productId);
            return ps.executeUpdate() > 0;
        }
    }

    private Product mapRow(ResultSet rs) throws SQLException {
        Product p = new Product();
        p.setProductId(rs.getInt("product_id"));
        p.setProductName(rs.getString("product_name"));
        p.setCategory(rs.getString("category"));
        p.setBrand(rs.getString("brand"));
        p.setPurchasePrice(rs.getBigDecimal("purchase_price"));
        p.setSellingPrice(rs.getBigDecimal("selling_price"));
        p.setAvailableQuantity(rs.getInt("available_quantity"));
        p.setMinimumStock(rs.getInt("minimum_stock"));
        p.setDescription(rs.getString("description"));
        p.setRfidUid(rs.getString("rfid_uid"));
        Timestamp ts = rs.getTimestamp("updated_at");
        if (ts != null) {
            p.setUpdatedAt(ts.toLocalDateTime());
        }
        return p;
    }
}
