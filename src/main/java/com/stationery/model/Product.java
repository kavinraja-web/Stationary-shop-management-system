package com.stationery.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Represents a stationery item/product in inventory.
 */
public class Product {
    private int productId;
    private String productName;
    private String category;
    private String brand = "";
    private BigDecimal purchasePrice;
    private BigDecimal sellingPrice;
    private int availableQuantity;
    private int minimumStock;
    private String description = "";
    private String rfidUid;
    private LocalDateTime updatedAt;

    public Product() {}

    public Product(int productId, String productName, String category,
                   BigDecimal purchasePrice, BigDecimal sellingPrice,
                   int availableQuantity, int minimumStock, String rfidUid) {
        this(productId, productName, category, "", purchasePrice, sellingPrice,
                availableQuantity, minimumStock, "", rfidUid);
    }

    public Product(int productId, String productName, String category, String brand,
                   BigDecimal purchasePrice, BigDecimal sellingPrice,
                   int availableQuantity, int minimumStock, String description, String rfidUid) {
        this.productId = productId;
        this.productName = productName;
        this.category = category;
        this.brand = brand == null ? "" : brand;
        this.purchasePrice = purchasePrice;
        this.sellingPrice = sellingPrice;
        this.availableQuantity = availableQuantity;
        this.minimumStock = minimumStock;
        this.description = description == null ? "" : description;
        this.rfidUid = rfidUid;
    }

    public int getProductId() { return productId; }
    public void setProductId(int productId) { this.productId = productId; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand == null ? "" : brand; }

    public BigDecimal getPurchasePrice() { return purchasePrice; }
    public void setPurchasePrice(BigDecimal purchasePrice) { this.purchasePrice = purchasePrice; }

    public BigDecimal getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(BigDecimal sellingPrice) { this.sellingPrice = sellingPrice; }

    public int getAvailableQuantity() { return availableQuantity; }
    public void setAvailableQuantity(int availableQuantity) { this.availableQuantity = availableQuantity; }

    public int getMinimumStock() { return minimumStock; }
    public void setMinimumStock(int minimumStock) { this.minimumStock = minimumStock; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description == null ? "" : description; }

    public String getRfidUid() { return rfidUid; }
    public void setRfidUid(String rfidUid) { this.rfidUid = rfidUid; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public boolean isLowStock() {
        return availableQuantity <= minimumStock;
    }

    public String getStockStatus() {
        if (availableQuantity <= 0) {
            return "OUT OF STOCK";
        }
        if (availableQuantity <= minimumStock) {
            return "LOW STOCK";
        }
        return "IN STOCK";
    }

    @Override
    public String toString() {
        return productName + " (#" + productId + " | Stock: " + availableQuantity + ")";
    }
}
