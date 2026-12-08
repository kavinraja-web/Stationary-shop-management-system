package com.stationery.rfid;

import com.stationery.dao.ProductDAO;
import com.stationery.model.Product;
import com.stationery.util.ValidationUtil;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Processes RFID UID values from external devices (ESP32 USB Serial or Wi-Fi HTTP)
 * or manual test input:
 * - Validates and normalizes UID format (supporting space-separated hex like "94 72 29 F4")
 * - Prevents accidental duplicate scans within a configurable debounce interval
 * - Looks up matching product in MySQL
 * - Flags unregistered UIDs ("Product Not Registered") and out-of-stock products
 */
public class RfidScanService {

    private static final Logger LOG = Logger.getLogger(RfidScanService.class.getName());

    @FunctionalInterface
    public interface ProductLookup {
        Product findByUid(String normalizedUid) throws SQLException;
    }

    private final ProductLookup productLookup;
    private final Map<String, Long> lastSeenByUid = new ConcurrentHashMap<>();
    private final List<RfidScanListener> listeners = new CopyOnWriteArrayList<>();
    private final List<RfidScanResult> recentLog = Collections.synchronizedList(new ArrayList<>());
    private volatile long debounceMillis;
    private volatile boolean captureMode;
    private volatile RfidScanResult latestScan;

    public RfidScanService() {
        this(new ProductDAO()::findByRfidUid, 2000L);
    }

    public RfidScanService(ProductLookup productLookup, long debounceMillis) {
        this.productLookup = productLookup;
        this.debounceMillis = Math.max(0L, debounceMillis);
    }

    public void setDebounceMillis(long debounceMillis) {
        this.debounceMillis = Math.max(0L, debounceMillis);
    }

    public long getDebounceMillis() {
        return debounceMillis;
    }

    /**
     * When true, a product-registration dialog is capturing the next tapped RFID card
     * so POS billing views should pause automatic cart additions.
     */
    public void setCaptureMode(boolean captureMode) {
        this.captureMode = captureMode;
    }

    public boolean isCaptureMode() {
        return captureMode;
    }

    public RfidScanResult getLatestScan() {
        return latestScan;
    }

    public void clearDebounce(String rawUid) {
        try {
            String uid = ValidationUtil.normalizeOptionalRfid(rawUid);
            if (uid != null) {
                lastSeenByUid.remove(uid);
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    public void addListener(RfidScanListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(RfidScanListener listener) {
        listeners.remove(listener);
    }

    public List<RfidScanResult> getRecentLog() {
        synchronized (recentLog) {
            return new ArrayList<>(recentLog);
        }
    }

    public RfidScanResult processScan(String rawUid) {
        return processScanAt(rawUid, System.currentTimeMillis());
    }

    public RfidScanResult processScanAt(String rawUid, long nowMillis) {
        LocalDateTime now = LocalDateTime.now();
        String uid;
        try {
            uid = ValidationUtil.normalizeOptionalRfid(rawUid);
            if (uid == null) {
                return publish(new RfidScanResult(
                        RfidScanResult.Status.INVALID_UID, "", null,
                        "Rejected empty RFID UID.", now));
            }
        } catch (IllegalArgumentException ex) {
            return publish(new RfidScanResult(
                    RfidScanResult.Status.INVALID_UID, rawUid == null ? "" : rawUid, null,
                    "Rejected malformed RFID UID: " + ex.getMessage(), now));
        }

        Long previous = lastSeenByUid.get(uid);
        if (previous != null && (nowMillis - previous) < debounceMillis) {
            return publish(new RfidScanResult(
                    RfidScanResult.Status.DUPLICATE_IGNORED, uid, null,
                    "Duplicate scan ignored within " + debounceMillis + " ms debounce window.", now));
        }
        lastSeenByUid.put(uid, nowMillis);

        try {
            Product product = productLookup.findByUid(uid);
            if (product == null) {
                LOG.info(() -> "RFID scan unregistered UID: " + uid);
                return publish(new RfidScanResult(
                        RfidScanResult.Status.UNKNOWN_UID, uid, null,
                        "Product Not Registered (UID: " + uid + ")", now));
            }
            if (product.getAvailableQuantity() <= 0) {
                LOG.info(() -> "RFID scan out of stock: " + product.getProductName() + " (" + uid + ")");
                return publish(new RfidScanResult(
                        RfidScanResult.Status.OUT_OF_STOCK, uid, product,
                        "Out of Stock: '" + product.getProductName() + "' (UID: " + uid + ").", now));
            }
            LOG.info(() -> "RFID scan matched: " + product.getProductName() + " (" + uid + ")");
            return publish(new RfidScanResult(
                    RfidScanResult.Status.MATCHED, uid, product,
                    "Matched '" + product.getProductName() + "' (UID: " + uid + ").", now));
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Database lookup failed for RFID UID " + uid, ex);
            return publish(new RfidScanResult(
                    RfidScanResult.Status.ERROR, uid, null,
                    "Database lookup failed for UID '" + uid + "': " + ex.getMessage(), now));
        }
    }

    private RfidScanResult publish(RfidScanResult result) {
        this.latestScan = result;
        synchronized (recentLog) {
            recentLog.add(0, result);
            if (recentLog.size() > 50) {
                recentLog.remove(recentLog.size() - 1);
            }
        }
        for (RfidScanListener listener : listeners) {
            listener.onRfidScan(result);
        }
        return result;
    }
}
