package com.stationery.service;

import com.stationery.dao.ProductDAO;
import com.stationery.dao.SalesDAO;
import com.stationery.dao.StockHistoryDAO;
import com.stationery.model.CartItem;
import com.stationery.model.Sale;
import com.stationery.model.SaleItem;
import com.stationery.util.Database;
import com.stationery.util.FormatUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Transactional POS billing service.
 * Guarantees atomic invoice creation, line-item insertion, stock deduction, and audit logging.
 */
public class SalesService {

    private final ProductDAO productDAO = new ProductDAO();
    private final SalesDAO salesDAO = new SalesDAO();
    private final StockHistoryDAO stockHistoryDAO = new StockHistoryDAO();

    public Sale checkout(String customerName, String paymentMethod, BigDecimal discountAmount,
                         List<CartItem> cartItems, Integer userId) throws SQLException {
        if (cartItems == null || cartItems.isEmpty()) {
            throw new IllegalArgumentException("Billing cart is empty.");
        }
        String cleanCustomer = (customerName == null || customerName.isBlank())
                ? "Walk-in Customer" : customerName.trim();
        String cleanPayment = (paymentMethod == null || paymentMethod.isBlank())
                ? "Cash" : paymentMethod.trim();
        BigDecimal discount = discountAmount == null ? BigDecimal.ZERO : discountAmount;
        if (discount.signum() < 0) {
            throw new IllegalArgumentException("Discount cannot be negative.");
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (CartItem item : cartItems) {
            if (item.getQuantity() <= 0) {
                throw new IllegalArgumentException("Quantity must be positive for " + item.getProductName());
            }
            subtotal = subtotal.add(item.getLineTotal());
        }
        if (discount.compareTo(subtotal) > 0) {
            throw new IllegalArgumentException("Discount cannot exceed subtotal.");
        }
        BigDecimal total = subtotal.subtract(discount);

        Sale sale = new Sale();
        sale.setInvoiceNumber(FormatUtil.generateInvoiceNumber());
        sale.setSaleDate(LocalDateTime.now());
        sale.setCustomerName(cleanCustomer);
        sale.setSubtotal(subtotal);
        sale.setDiscountAmount(discount);
        sale.setTotalAmount(total);
        sale.setPaymentMethod(cleanPayment);
        sale.setUserId(userId);

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int saleId = salesDAO.insertSaleHeader(conn, sale);

                for (CartItem cartItem : cartItems) {
                    int productId = cartItem.getProductId();
                    int soldQty = cartItem.getQuantity();

                    Integer currentStock = productDAO.lockQuantityForUpdate(conn, productId);
                    if (currentStock == null) {
                        throw new IllegalStateException("Product #" + productId + " no longer exists.");
                    }
                    if (currentStock < soldQty) {
                        throw new IllegalStateException(
                                "Insufficient stock for '" + cartItem.getProductName()
                                + "'. Available: " + currentStock + ", Requested: " + soldQty);
                    }

                    int newStock = currentStock - soldQty;
                    productDAO.updateQuantityInTransaction(conn, productId, newStock);

                    SaleItem saleItem = new SaleItem(
                            productId,
                            cartItem.getProductName(),
                            soldQty,
                            cartItem.getUnitPrice()
                    );
                    saleItem.setSaleId(saleId);
                    salesDAO.insertSaleItem(conn, saleItem);
                    sale.getItems().add(saleItem);

                    stockHistoryDAO.insertInTransaction(
                            conn,
                            productId,
                            null,
                            "SALE",
                            -soldQty,
                            currentStock,
                            newStock,
                            sale.getInvoiceNumber(),
                            "Sold to " + cleanCustomer
                    );
                }

                conn.commit();
                return sale;
            } catch (SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public List<Sale> getRecentSales(int limit) throws SQLException {
        return salesDAO.findRecentSales(limit);
    }

    public List<SaleItem> getSaleItems(int saleId) throws SQLException {
        return salesDAO.findItemsBySaleId(saleId);
    }
}
