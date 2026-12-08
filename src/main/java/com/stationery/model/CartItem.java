package com.stationery.model;

import java.math.BigDecimal;

/**
 * Represents a line item in the POS Billing or Purchase Cart UI.
 */
public class CartItem {
    private final Product product;
    private int quantity;
    private BigDecimal unitPrice;

    public CartItem(Product product, int quantity, BigDecimal unitPrice) {
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }

    public Product getProduct() { return product; }
    public int getProductId() { return product.getProductId(); }
    public String getProductName() { return product.getProductName(); }
    public int getAvailableStock() { return product.getAvailableQuantity(); }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }

    public BigDecimal getLineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
