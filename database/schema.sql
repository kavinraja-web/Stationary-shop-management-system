-- ============================================================================
-- STATIONERY SHOP MANAGEMENT SYSTEM
-- Complete MySQL 8.4 Relational Database Schema
-- Database: stationery_shop
-- ============================================================================

CREATE DATABASE IF NOT EXISTS stationery_shop
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE stationery_shop;

-- Drop tables in reverse foreign-key order for clean re-initialization
DROP TABLE IF EXISTS stock_history;
DROP TABLE IF EXISTS purchase_items;
DROP TABLE IF EXISTS purchases;
DROP TABLE IF EXISTS sale_items;
DROP TABLE IF EXISTS sales;
DROP TABLE IF EXISTS products;
DROP TABLE IF EXISTS vendors;
DROP TABLE IF EXISTS shop_settings;
DROP TABLE IF EXISTS users;

-- ============================================================================
-- 1. USERS TABLE
-- Stores application login accounts with salted SHA-256 password hashes.
-- ============================================================================
CREATE TABLE users (
    user_id INT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL,
    password_hash VARCHAR(160) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    role ENUM('ADMIN', 'CASHIER') NOT NULL DEFAULT 'ADMIN',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_users_username UNIQUE (username)
) ENGINE=InnoDB;

-- Initial setup administrator account (username: admin, initial password: Admin@123)
-- Change this password immediately from the Settings screen after first login.
INSERT INTO users (username, password_hash, full_name, role)
VALUES ('admin', CONCAT('init_salt_01:', SHA2('init_salt_01:Admin@123', 256)), 'Shop Administrator', 'ADMIN');

-- ============================================================================
-- 2. SHOP_SETTINGS TABLE
-- Stores configurable shop metadata and RFID listener defaults.
-- ============================================================================
CREATE TABLE shop_settings (
    setting_key VARCHAR(64) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

INSERT INTO shop_settings (setting_key, setting_value) VALUES
    ('shop.name', 'Campus Stationery & Supplies'),
    ('shop.address', '123 University Avenue'),
    ('shop.phone', '+91-00000-00000'),
    ('shop.currency', 'INR'),
    ('rfid.http.port', '8085'),
    ('rfid.debounce.ms', '2000'),
    ('rfid.serial.port', ''),
    ('rfid.serial.baud', '9600');

-- ============================================================================
-- 3. VENDORS TABLE
-- Stores supplier details. Loaded into custom VendorHashTable at runtime.
-- ============================================================================
CREATE TABLE vendors (
    vendor_id INT AUTO_INCREMENT PRIMARY KEY,
    vendor_name VARCHAR(120) NOT NULL,
    phone VARCHAR(25) NOT NULL,
    address VARCHAR(255) NOT NULL,
    email VARCHAR(120) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_vendors_phone UNIQUE (phone),
    CONSTRAINT uq_vendors_email UNIQUE (email)
) ENGINE=InnoDB;

CREATE INDEX idx_vendors_name ON vendors (vendor_name);

-- ============================================================================
-- 4. PRODUCTS TABLE
-- Stores stationery inventory catalog, pricing, stock, thresholds, and RFID UID.
-- ============================================================================
CREATE TABLE products (
    product_id INT AUTO_INCREMENT PRIMARY KEY,
    product_name VARCHAR(140) NOT NULL,
    category VARCHAR(80) NOT NULL,
    brand VARCHAR(80) NOT NULL DEFAULT '',
    purchase_price DECIMAL(10, 2) NOT NULL,
    selling_price DECIMAL(10, 2) NOT NULL,
    available_quantity INT NOT NULL DEFAULT 0,
    minimum_stock INT NOT NULL DEFAULT 10,
    description TEXT NULL,
    rfid_uid VARCHAR(64) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_products_name_category UNIQUE (product_name, category),
    CONSTRAINT uq_products_rfid_uid UNIQUE (rfid_uid),
    CONSTRAINT chk_products_purchase_price CHECK (purchase_price >= 0),
    CONSTRAINT chk_products_selling_price CHECK (selling_price >= 0),
    CONSTRAINT chk_products_available_qty CHECK (available_quantity >= 0),
    CONSTRAINT chk_products_minimum_stock CHECK (minimum_stock >= 0)
) ENGINE=InnoDB;

CREATE INDEX idx_products_name ON products (product_name);
CREATE INDEX idx_products_category ON products (category);
CREATE INDEX idx_products_stock ON products (available_quantity, minimum_stock);

-- ============================================================================
-- 5. SALES TABLE
-- Stores customer invoice headers.
-- ============================================================================
CREATE TABLE sales (
    sale_id INT AUTO_INCREMENT PRIMARY KEY,
    invoice_number VARCHAR(36) NOT NULL,
    sale_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    customer_name VARCHAR(120) NOT NULL DEFAULT 'Walk-in Customer',
    subtotal DECIMAL(12, 2) NOT NULL,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(12, 2) NOT NULL,
    payment_method VARCHAR(30) NOT NULL DEFAULT 'Cash',
    user_id INT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sales_invoice UNIQUE (invoice_number),
    CONSTRAINT chk_sales_subtotal CHECK (subtotal >= 0),
    CONSTRAINT chk_sales_discount CHECK (discount_amount >= 0),
    CONSTRAINT chk_sales_total CHECK (total_amount >= 0),
    CONSTRAINT fk_sales_user FOREIGN KEY (user_id)
        REFERENCES users (user_id)
        ON DELETE SET NULL
        ON UPDATE CASCADE
) ENGINE=InnoDB;

CREATE INDEX idx_sales_date ON sales (sale_date);

-- ============================================================================
-- 6. SALE_ITEMS TABLE
-- Stores line items per sales invoice.
-- ============================================================================
CREATE TABLE sale_items (
    sale_item_id INT AUTO_INCREMENT PRIMARY KEY,
    sale_id INT NOT NULL,
    product_id INT NOT NULL,
    product_name VARCHAR(140) NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL,
    line_total DECIMAL(12, 2) NOT NULL,
    CONSTRAINT chk_sale_items_qty CHECK (quantity > 0),
    CONSTRAINT chk_sale_items_price CHECK (unit_price >= 0),
    CONSTRAINT chk_sale_items_total CHECK (line_total >= 0),
    CONSTRAINT fk_sale_items_sale FOREIGN KEY (sale_id)
        REFERENCES sales (sale_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT fk_sale_items_product FOREIGN KEY (product_id)
        REFERENCES products (product_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE
) ENGINE=InnoDB;

CREATE INDEX idx_sale_items_sale ON sale_items (sale_id);
CREATE INDEX idx_sale_items_product ON sale_items (product_id);

-- ============================================================================
-- 7. PURCHASES TABLE
-- Stores vendor restock / purchase order headers.
-- ============================================================================
CREATE TABLE purchases (
    purchase_id INT AUTO_INCREMENT PRIMARY KEY,
    purchase_number VARCHAR(36) NOT NULL,
    vendor_id INT NOT NULL,
    purchase_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    total_amount DECIMAL(12, 2) NOT NULL,
    notes VARCHAR(255) NULL,
    user_id INT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_purchases_number UNIQUE (purchase_number),
    CONSTRAINT chk_purchases_total CHECK (total_amount >= 0),
    CONSTRAINT fk_purchases_vendor FOREIGN KEY (vendor_id)
        REFERENCES vendors (vendor_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE,
    CONSTRAINT fk_purchases_user FOREIGN KEY (user_id)
        REFERENCES users (user_id)
        ON DELETE SET NULL
        ON UPDATE CASCADE
) ENGINE=InnoDB;

CREATE INDEX idx_purchases_vendor ON purchases (vendor_id);
CREATE INDEX idx_purchases_date ON purchases (purchase_date);

-- ============================================================================
-- 8. PURCHASE_ITEMS TABLE
-- Stores line items belonging to each vendor purchase.
-- ============================================================================
CREATE TABLE purchase_items (
    purchase_item_id INT AUTO_INCREMENT PRIMARY KEY,
    purchase_id INT NOT NULL,
    product_id INT NOT NULL,
    product_name VARCHAR(140) NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(10, 2) NOT NULL,
    line_total DECIMAL(12, 2) NOT NULL,
    CONSTRAINT chk_purchase_items_qty CHECK (quantity > 0),
    CONSTRAINT chk_purchase_items_cost CHECK (unit_cost >= 0),
    CONSTRAINT chk_purchase_items_total CHECK (line_total >= 0),
    CONSTRAINT fk_purchase_items_purchase FOREIGN KEY (purchase_id)
        REFERENCES purchases (purchase_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT fk_purchase_items_product FOREIGN KEY (product_id)
        REFERENCES products (product_id)
        ON DELETE RESTRICT
        ON UPDATE CASCADE
) ENGINE=InnoDB;

CREATE INDEX idx_purchase_items_purchase ON purchase_items (purchase_id);
CREATE INDEX idx_purchase_items_product ON purchase_items (product_id);

-- ============================================================================
-- 9. STOCK_HISTORY TABLE
-- Complete audit trail of every stock change (INITIAL, PURCHASE, SALE, RESTOCK, ADJUSTMENT).
-- ============================================================================
CREATE TABLE stock_history (
    history_id INT AUTO_INCREMENT PRIMARY KEY,
    product_id INT NOT NULL,
    vendor_id INT NULL,
    change_type ENUM('INITIAL', 'PURCHASE', 'SALE', 'RESTOCK', 'ADJUSTMENT') NOT NULL,
    quantity_change INT NOT NULL,
    previous_quantity INT NOT NULL,
    new_quantity INT NOT NULL,
    reference_code VARCHAR(40) NULL,
    notes VARCHAR(255) NULL,
    changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_stock_history_prev CHECK (previous_quantity >= 0),
    CONSTRAINT chk_stock_history_new CHECK (new_quantity >= 0),
    CONSTRAINT fk_stock_history_product FOREIGN KEY (product_id)
        REFERENCES products (product_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT fk_stock_history_vendor FOREIGN KEY (vendor_id)
        REFERENCES vendors (vendor_id)
        ON DELETE SET NULL
        ON UPDATE CASCADE
) ENGINE=InnoDB;

CREATE INDEX idx_stock_history_product ON stock_history (product_id);
CREATE INDEX idx_stock_history_date ON stock_history (changed_at);
