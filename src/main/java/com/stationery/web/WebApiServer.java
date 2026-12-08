package com.stationery.web;

import com.stationery.dao.ProductDAO;
import com.stationery.dao.ReportDAO;
import com.stationery.model.CartItem;
import com.stationery.model.Product;
import com.stationery.model.Sale;
import com.stationery.model.SaleItem;
import com.stationery.model.StockHistoryEntry;
import com.stationery.rfid.RfidScanResult;
import com.stationery.rfid.RfidScanService;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.service.ProductService;
import com.stationery.service.ReportService;
import com.stationery.service.SalesService;
import com.stationery.service.SettingsService;
import com.stationery.service.StockService;
import com.stationery.util.Database;
import com.stationery.util.FormatUtil;
import com.stationery.util.ValidationUtil;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Embedded Java REST API and static Web Interface server sharing the exact same backend services
 * and MySQL database as the JavaFX desktop application (never exposing DB credentials to clients).
 */
public class WebApiServer {

    private static final Logger LOG = Logger.getLogger(WebApiServer.class.getName());
    public static final int DEFAULT_PORT = 8085;

    private final ProductService productService;
    private final StockService stockService;
    private final SalesService salesService;
    private final ReportService reportService;
    private final SettingsService settingsService;
    private final RfidScanService rfidScanService;
    private final RfidSerialReceiver rfidSerialReceiver;
    private final ProductDAO productDAO = new ProductDAO();

    private HttpServer server;
    private int port;

    public WebApiServer(ProductService productService,
                        StockService stockService,
                        SalesService salesService,
                        ReportService reportService,
                        SettingsService settingsService,
                        RfidScanService rfidScanService,
                        RfidSerialReceiver rfidSerialReceiver) {
        this.productService = productService;
        this.stockService = stockService;
        this.salesService = salesService;
        this.reportService = reportService;
        this.settingsService = settingsService;
        this.rfidScanService = rfidScanService;
        this.rfidSerialReceiver = rfidSerialReceiver;
    }

    public synchronized void start(int port) throws IOException {
        if (server != null) {
            stop();
        }
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/api/health", this::handleHealth);
        http.createContext("/api/rfid/health", this::handleHealth);
        http.createContext("/api/rfid/scan", this::handleRfidScan);
        http.createContext("/api/rfid/latest", this::handleRfidLatest);
        http.createContext("/api/rfid/logs", this::handleRfidLogs);
        http.createContext("/api/products", this::handleProducts);
        http.createContext("/api/stock", this::handleStock);
        http.createContext("/api/sales", this::handleSales);
        http.createContext("/api/reports", this::handleReports);
        http.createContext("/api/settings", this::handleSettings);
        http.createContext("/", this::handleStatic);

        http.setExecutor(Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "stationery-web-api");
            t.setDaemon(true);
            return t;
        }));
        http.start();
        this.server = http;
        this.port = http.getAddress().getPort();
        LOG.info("WebApiServer started on port " + this.port);
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            LOG.info("WebApiServer stopped.");
        }
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        return port;
    }

    private void handleHealth(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        boolean dbOk = false;
        String dbError = "";
        try {
            dbOk = Database.testConnection();
        } catch (Exception e) {
            dbError = e.getMessage();
        }
        var serial = rfidSerialReceiver.getStatus();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "listening");
        body.put("port", port);
        body.put("databaseConnected", dbOk);
        body.put("databaseError", dbError);
        body.put("serialState", serial.state().name());
        body.put("serialPort", serial.portName());
        body.put("serialMessage", serial.message());
        body.put("hardwareConnected", serial.state() == RfidSerialReceiver.ConnectionState.CONNECTED);
        sendJson(ex, 200, body);
    }

    private void handleRfidScan(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "Use POST /api/rfid/scan");
            return;
        }
        String rawBody = readBody(ex);
        String uid = extractUidFromScanRequest(rawBody, ex.getRequestURI().getRawQuery());
        RfidScanResult result = rfidScanService.processScan(uid);
        int code = switch (result.status()) {
            case MATCHED, DUPLICATE_IGNORED -> 200;
            case UNKNOWN_UID -> 404;
            case OUT_OF_STOCK -> 409;
            case INVALID_UID -> 400;
            case ERROR -> 500;
        };
        sendJson(ex, code, scanResultToMap(result));
    }

    private void handleRfidLatest(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        RfidScanResult latest = rfidScanService.getLatestScan();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("hasScan", latest != null);
        resp.put("scan", latest == null ? null : scanResultToMap(latest));
        sendJson(ex, 200, resp);
    }

    private void handleRfidLogs(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        List<Map<String, Object>> logs = rfidScanService.getRecentLog().stream()
                .limit(25)
                .map(this::scanResultToMap)
                .toList();
        sendJson(ex, 200, Map.of("logs", logs));
    }

    private void handleProducts(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod().toUpperCase();

        try {
            if ("/api/products".equals(path) || "/api/products/".equals(path)) {
                if ("GET".equals(method)) {
                    String q = queryParam(ex.getRequestURI().getRawQuery(), "q");
                    List<Product> products = productService.searchProducts(q);
                    sendJson(ex, 200, Map.of("products", products.stream().map(this::productToMap).toList()));
                    return;
                }
                if ("POST".equals(method)) {
                    Map<String, Object> body = JsonUtil.parseObject(readBody(ex));
                    Product p = parseProductFromJson(body, 0);
                    int id = productService.addProduct(p);
                    if (p.getRfidUid() != null) {
                        rfidScanService.clearDebounce(p.getRfidUid());
                    }
                    Product saved = productDAO.findById(id);
                    sendJson(ex, 201, Map.of("message", "Product registered successfully.",
                            "product", productToMap(saved != null ? saved : p)));
                    return;
                }
                sendError(ex, 405, "Method not allowed");
                return;
            }

            if (path.startsWith("/api/products/rfid/")) {
                if (!"GET".equals(method)) {
                    sendError(ex, 405, "Use GET /api/products/rfid/{uid}");
                    return;
                }
                String rawUid = URLDecoder.decode(path.substring("/api/products/rfid/".length()), StandardCharsets.UTF_8);
                String uid = ValidationUtil.normalizeOptionalRfid(rawUid);
                if (uid == null) {
                    sendError(ex, 400, "RFID UID is required.");
                    return;
                }
                Product found = productService.findByRfidUid(uid);
                if (found == null) {
                    sendJson(ex, 404, Map.of("error", "Product Not Registered", "uid", uid));
                } else {
                    sendJson(ex, 200, Map.of("product", productToMap(found)));
                }
                return;
            }

            if (path.startsWith("/api/products/")) {
                int id = Integer.parseInt(path.substring("/api/products/".length()));
                if ("GET".equals(method)) {
                    Product p = productDAO.findById(id);
                    if (p == null) {
                        sendError(ex, 404, "Product not found.");
                    } else {
                        sendJson(ex, 200, Map.of("product", productToMap(p)));
                    }
                    return;
                }
                if ("PUT".equals(method)) {
                    Map<String, Object> body = JsonUtil.parseObject(readBody(ex));
                    Product p = parseProductFromJson(body, id);
                    boolean ok = productService.updateProduct(p);
                    if (!ok) {
                        sendError(ex, 404, "Product #" + id + " not found.");
                        return;
                    }
                    if (p.getRfidUid() != null) {
                        rfidScanService.clearDebounce(p.getRfidUid());
                    }
                    Product updated = productDAO.findById(id);
                    sendJson(ex, 200, Map.of("message", "Product updated.",
                            "product", productToMap(updated != null ? updated : p)));
                    return;
                }
                if ("DELETE".equals(method)) {
                    boolean deleted = productService.deleteProduct(id);
                    if (!deleted) {
                        sendError(ex, 404, "Product #" + id + " not found.");
                    } else {
                        sendJson(ex, 200, Map.of("message", "Product deleted."));
                    }
                    return;
                }
            }
            sendError(ex, 404, "Endpoint not found.");
        } catch (IllegalArgumentException exArg) {
            int code = exArg.getMessage() != null && exArg.getMessage().contains("Duplicate") ? 409 : 400;
            sendError(ex, code, exArg.getMessage());
        } catch (SQLException sqlEx) {
            LOG.log(Level.WARNING, "Product API database error", sqlEx);
            sendError(ex, 500, sqlEx.getMessage());
        }
    }

    private void handleStock(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod().toUpperCase();

        try {
            if ("/api/stock".equals(path) && "GET".equals(method)) {
                List<Product> products = productService.getAllProducts();
                long lowCount = products.stream().filter(Product::isLowStock).count();
                long outCount = products.stream().filter(p -> p.getAvailableQuantity() <= 0).count();
                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("products", products.stream().map(this::productToMap).toList());
                resp.put("lowStockCount", lowCount);
                resp.put("outOfStockCount", outCount);
                sendJson(ex, 200, resp);
                return;
            }
            if ("/api/stock/history".equals(path) && "GET".equals(method)) {
                String pidParam = queryParam(ex.getRequestURI().getRawQuery(), "productId");
                List<StockHistoryEntry> history = (pidParam != null && !pidParam.isBlank())
                        ? stockService.getProductHistory(Integer.parseInt(pidParam), 100)
                        : stockService.getRecentHistory(100);
                sendJson(ex, 200, Map.of("history", history.stream().map(this::historyToMap).toList()));
                return;
            }
            if (path.startsWith("/api/stock/") && path.endsWith("/restock") && "POST".equals(method)) {
                int id = extractMiddleId(path, "/api/stock/", "/restock");
                Map<String, Object> body = JsonUtil.parseObject(readBody(ex));
                int qty = JsonUtil.getInt(body, "quantity", 0);
                String notes = JsonUtil.getString(body, "notes", "Web stock replenishment");
                stockService.restockProduct(id, qty, null, notes);
                sendJson(ex, 200, Map.of("message", "Stock replenished."));
                return;
            }
            if (path.startsWith("/api/stock/") && path.endsWith("/adjust") && "POST".equals(method)) {
                int id = extractMiddleId(path, "/api/stock/", "/adjust");
                Map<String, Object> body = JsonUtil.parseObject(readBody(ex));
                int target = JsonUtil.getInt(body, "targetQuantity", -1);
                String notes = JsonUtil.getString(body, "notes", "Web stock adjustment");
                stockService.adjustStock(id, target, notes);
                sendJson(ex, 200, Map.of("message", "Stock adjusted."));
                return;
            }
            sendError(ex, 404, "Endpoint not found.");
        } catch (IllegalArgumentException exArg) {
            sendError(ex, 400, exArg.getMessage());
        } catch (SQLException sqlEx) {
            LOG.log(Level.WARNING, "Stock API database error", sqlEx);
            sendError(ex, 500, sqlEx.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void handleSales(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod().toUpperCase();

        try {
            if ("/api/sales".equals(path) && "GET".equals(method)) {
                List<Sale> sales = salesService.getRecentSales(100);
                sendJson(ex, 200, Map.of("sales", sales.stream().map(s -> saleToMap(s, false)).toList()));
                return;
            }
            if (path.startsWith("/api/sales/") && path.endsWith("/items") && "GET".equals(method)) {
                int saleId = extractMiddleId(path, "/api/sales/", "/items");
                List<SaleItem> items = salesService.getSaleItems(saleId);
                sendJson(ex, 200, Map.of("items", items.stream().map(this::saleItemToMap).toList()));
                return;
            }
            if ("/api/sales/checkout".equals(path) && "POST".equals(method)) {
                Map<String, Object> body = JsonUtil.parseObject(readBody(ex));
                String customer = JsonUtil.getString(body, "customerName", "Walk-in Customer");
                String payment = JsonUtil.getString(body, "paymentMethod", "Cash");
                BigDecimal discount = JsonUtil.getDecimal(body, "discountAmount", BigDecimal.ZERO);
                Object rawItems = body.get("items");
                if (!(rawItems instanceof List<?> itemList) || itemList.isEmpty()) {
                    sendError(ex, 400, "Cart items are required.");
                    return;
                }

                List<CartItem> cart = new ArrayList<>();
                for (Object entryObj : itemList) {
                    if (!(entryObj instanceof Map<?, ?> rawMap)) {
                        sendError(ex, 400, "Invalid cart item entry.");
                        return;
                    }
                    Map<String, Object> itemMap = (Map<String, Object>) rawMap;
                    int productId = JsonUtil.getInt(itemMap, "productId", 0);
                    int qty = JsonUtil.getInt(itemMap, "quantity", 0);
                    if (productId <= 0 || qty <= 0) {
                        sendError(ex, 400, "Valid productId and positive quantity are required.");
                        return;
                    }
                    Product prod = productDAO.findById(productId);
                    if (prod == null) {
                        sendError(ex, 404, "Product #" + productId + " not found.");
                        return;
                    }
                    cart.add(new CartItem(prod, qty, prod.getSellingPrice()));
                }

                Sale completed = salesService.checkout(customer, payment, discount, cart, null);
                sendJson(ex, 201, Map.of("message", "Sale completed successfully.", "sale", saleToMap(completed, true)));
                return;
            }
            sendError(ex, 404, "Endpoint not found.");
        } catch (IllegalArgumentException | IllegalStateException exUser) {
            sendError(ex, 400, exUser.getMessage());
        } catch (SQLException sqlEx) {
            LOG.log(Level.WARNING, "Sales API database error", sqlEx);
            sendError(ex, 500, sqlEx.getMessage());
        }
    }

    private void handleReports(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "Use GET");
            return;
        }
        try {
            ReportDAO.DashboardStats stats = reportService.getDashboardStats();
            List<ReportDAO.SalesSummaryRow> daily = reportService.getDailySales(30);
            List<ReportDAO.SalesSummaryRow> monthly = reportService.getMonthlySales();
            List<ReportDAO.BestSellerRow> best = reportService.getBestSellingProducts(25);
            List<Product> lowStock = reportService.getLowStockReport();

            Map<String, Object> statsMap = new LinkedHashMap<>();
            statsMap.put("totalProducts", stats.totalProducts());
            statsMap.put("totalSalesCount", stats.totalSalesCount());
            statsMap.put("todaySalesCount", stats.todaySalesCount());
            statsMap.put("todaySalesRevenue", stats.todaySalesRevenue());
            statsMap.put("todayPurchaseCost", stats.todayPurchaseCost());
            statsMap.put("todayNetProfit", stats.todayNetProfit());
            statsMap.put("totalGrossSales", stats.totalGrossSales());
            statsMap.put("totalPurchaseCost", stats.totalPurchaseCost());
            statsMap.put("totalNetProfit", stats.totalNetProfit());
            statsMap.put("lowStockCount", stats.lowStockCount());

            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("stats", statsMap);
            resp.put("dailySales", daily.stream().map(this::summaryToMap).toList());
            resp.put("monthlySales", monthly.stream().map(this::summaryToMap).toList());
            resp.put("bestSellers", best.stream().map(this::bestSellerToMap).toList());
            resp.put("lowStock", lowStock.stream().map(this::productToMap).toList());
            sendJson(ex, 200, resp);
        } catch (SQLException sqlEx) {
            LOG.log(Level.WARNING, "Reports API database error", sqlEx);
            sendError(ex, 500, sqlEx.getMessage());
        }
    }

    private void handleSettings(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        try {
            Map<String, String> all = settingsService.loadSettings();
            Map<String, Object> safe = new LinkedHashMap<>();
            safe.put("shopName", all.getOrDefault("shop.name", "Stationery Shop"));
            safe.put("shopAddress", all.getOrDefault("shop.address", ""));
            safe.put("shopPhone", all.getOrDefault("shop.phone", ""));
            safe.put("shopCurrency", all.getOrDefault("shop.currency", "INR"));
            safe.put("rfidDebounceMs", all.getOrDefault("rfid.debounce.ms", "2000"));
            sendJson(ex, 200, safe);
        } catch (SQLException sqlEx) {
            sendError(ex, 500, sqlEx.getMessage());
        }
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        String path = ex.getRequestURI().getPath();
        if ("/".equals(path) || path.isBlank()) {
            path = "/index.html";
        }
        String resourceName = switch (path) {
            case "/index.html" -> "/web/index.html";
            case "/styles.css" -> "/web/styles.css";
            case "/app.js" -> "/web/app.js";
            default -> null;
        };
        if (resourceName == null) {
            sendError(ex, 404, "Resource not found: " + path);
            return;
        }
        try (InputStream is = WebApiServer.class.getResourceAsStream(resourceName)) {
            if (is == null) {
                sendError(ex, 404, "Missing web resource: " + resourceName);
                return;
            }
            byte[] bytes = is.readAllBytes();
            String contentType = path.endsWith(".css") ? "text/css; charset=UTF-8"
                    : (path.endsWith(".js") ? "application/javascript; charset=UTF-8" : "text/html; charset=UTF-8");
            addCorsHeaders(ex);
            ex.getResponseHeaders().set("Content-Type", contentType);
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    private Product parseProductFromJson(Map<String, Object> body, int productId) {
        Product p = new Product();
        p.setProductId(productId);
        p.setProductName(JsonUtil.getString(body, "productName", ""));
        p.setCategory(JsonUtil.getString(body, "category", ""));
        p.setBrand(JsonUtil.getString(body, "brand", ""));
        p.setPurchasePrice(JsonUtil.getDecimal(body, "purchasePrice", BigDecimal.ZERO));
        p.setSellingPrice(JsonUtil.getDecimal(body, "sellingPrice", BigDecimal.ZERO));
        p.setAvailableQuantity(JsonUtil.getInt(body, "availableQuantity", 0));
        p.setMinimumStock(JsonUtil.getInt(body, "minimumStock", 10));
        p.setDescription(JsonUtil.getString(body, "description", ""));
        p.setRfidUid(JsonUtil.getString(body, "rfidUid", ""));
        return p;
    }

    private Map<String, Object> scanResultToMap(RfidScanResult r) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("status", r.status().name());
        map.put("uid", r.uid());
        map.put("message", r.message());
        map.put("timestamp", FormatUtil.dateTime(r.timestamp()));
        map.put("isoTimestamp", r.timestamp() == null ? "" : r.timestamp().toString());
        map.put("product", r.product() == null ? null : productToMap(r.product()));
        return map;
    }

    private Map<String, Object> productToMap(Product p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productId", p.getProductId());
        m.put("productName", p.getProductName());
        m.put("category", p.getCategory());
        m.put("brand", p.getBrand() == null ? "" : p.getBrand());
        m.put("purchasePrice", p.getPurchasePrice());
        m.put("sellingPrice", p.getSellingPrice());
        m.put("availableQuantity", p.getAvailableQuantity());
        m.put("minimumStock", p.getMinimumStock());
        m.put("description", p.getDescription() == null ? "" : p.getDescription());
        m.put("rfidUid", p.getRfidUid() == null ? "" : p.getRfidUid());
        m.put("stockStatus", p.getStockStatus());
        return m;
    }

    private Map<String, Object> historyToMap(StockHistoryEntry h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("historyId", h.getHistoryId());
        m.put("productId", h.getProductId());
        m.put("productName", h.getProductName());
        m.put("changeType", h.getChangeType());
        m.put("quantityChange", h.getQuantityChange());
        m.put("previousQuantity", h.getPreviousQuantity());
        m.put("newQuantity", h.getNewQuantity());
        m.put("referenceCode", h.getReferenceCode() == null ? "" : h.getReferenceCode());
        m.put("notes", h.getNotes() == null ? "" : h.getNotes());
        m.put("changedAt", FormatUtil.dateTime(h.getChangedAt()));
        return m;
    }

    private Map<String, Object> saleToMap(Sale s, boolean includeItems) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("saleId", s.getSaleId());
        m.put("invoiceNumber", s.getInvoiceNumber());
        m.put("saleDate", FormatUtil.dateTime(s.getSaleDate()));
        m.put("customerName", s.getCustomerName());
        m.put("subtotal", s.getSubtotal());
        m.put("discountAmount", s.getDiscountAmount());
        m.put("totalAmount", s.getTotalAmount());
        m.put("paymentMethod", s.getPaymentMethod());
        if (includeItems) {
            m.put("items", s.getItems().stream().map(this::saleItemToMap).toList());
        }
        return m;
    }

    private Map<String, Object> saleItemToMap(SaleItem si) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productId", si.getProductId());
        m.put("productName", si.getProductName());
        m.put("quantity", si.getQuantity());
        m.put("unitPrice", si.getUnitPrice());
        m.put("lineTotal", si.getLineTotal());
        return m;
    }

    private Map<String, Object> summaryToMap(ReportDAO.SalesSummaryRow row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("periodLabel", row.periodLabel());
        m.put("invoiceCount", row.invoiceCount());
        m.put("grossSales", row.grossSales());
        m.put("netProfit", row.netProfit());
        return m;
    }

    private Map<String, Object> bestSellerToMap(ReportDAO.BestSellerRow row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productId", row.productId());
        m.put("productName", row.productName());
        m.put("category", row.category());
        m.put("unitsSold", row.unitsSold());
        m.put("grossSales", row.grossSales());
        m.put("netProfit", row.netProfit());
        return m;
    }

    private String extractUidFromScanRequest(String body, String query) {
        if (body != null && !body.isBlank()) {
            if (body.trim().startsWith("{")) {
                try {
                    Map<String, Object> parsed = JsonUtil.parseObject(body);
                    String uid = JsonUtil.getString(parsed, "uid", "");
                    if (!uid.isBlank()) return uid.trim();
                } catch (RuntimeException ignored) {
                }
            }
            for (String pair : body.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && "uid".equalsIgnoreCase(kv[0].trim())) {
                    return URLDecoder.decode(kv[1].trim(), StandardCharsets.UTF_8);
                }
            }
            if (!body.contains("{") && !body.contains("=")) {
                return body.trim();
            }
        }
        String qUid = queryParam(query, "uid");
        return qUid == null ? "" : qUid.trim();
    }

    private String queryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isBlank()) return "";
        for (String pair : rawQuery.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && key.equalsIgnoreCase(kv[0].trim())) {
                return URLDecoder.decode(kv[1].trim(), StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    private int extractMiddleId(String path, String prefix, String suffix) {
        String sub = path.substring(prefix.length(), path.length() - suffix.length());
        return Integer.parseInt(sub);
    }

    private String readBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private boolean handleCorsPreflight(HttpExchange ex) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            addCorsHeaders(ex);
            ex.sendResponseHeaders(204, -1);
            ex.close();
            return true;
        }
        return false;
    }

    private void addCorsHeaders(HttpExchange ex) {
        var h = ex.getResponseHeaders();
        h.set("Access-Control-Allow-Origin", "*");
        h.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private void sendError(HttpExchange ex, int code, String message) throws IOException {
        sendJson(ex, code, Map.of("error", message == null ? "Request failed" : message));
    }

    private void sendJson(HttpExchange ex, int statusCode, Object payload) throws IOException {
        byte[] bytes = JsonUtil.toJson(payload).getBytes(StandardCharsets.UTF_8);
        addCorsHeaders(ex);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
