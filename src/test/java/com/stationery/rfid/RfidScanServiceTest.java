package com.stationery.rfid;

import com.stationery.model.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RfidScanServiceTest {

    @Test
    void testMatchDebounceAndUnknownRejection() {
        Product notebook = new Product(1, "A4 Notebook", "Paper", "Classmate",
                new BigDecimal("35.00"), new BigDecimal("50.00"), 12, 5, "200 pages ruled", "947229F4");
        Product zeroStock = new Product(2, "Empty Marker", "Writing", "Camlin",
                new BigDecimal("10.00"), new BigDecimal("20.00"), 0, 5, "Black marker", "DEAD0001");

        Map<String, Product> mockCatalog = Map.of(
                "947229F4", notebook,
                "DEAD0001", zeroStock
        );

        RfidScanService service = new RfidScanService(mockCatalog::get, 2000L);

        // 1. Valid space-separated scan at t=1000
        RfidScanResult r1 = service.processScanAt("94 72 29 F4", 1000L);
        assertEquals(RfidScanResult.Status.MATCHED, r1.status());
        assertEquals("947229F4", r1.uid());
        assertEquals("A4 Notebook", r1.product().getProductName());
        assertEquals("Classmate", r1.product().getBrand());
        assertEquals("200 pages ruled", r1.product().getDescription());

        // 2. Duplicate scan within 2000 ms (t=1800) must be ignored
        RfidScanResult r2 = service.processScanAt("947229F4", 1800L);
        assertEquals(RfidScanResult.Status.DUPLICATE_IGNORED, r2.status());

        // 3. Scan after debounce interval (t=3500) succeeds again
        RfidScanResult r3 = service.processScanAt("947229F4", 3500L);
        assertEquals(RfidScanResult.Status.MATCHED, r3.status());

        // 4. Unknown UID rejected with "Product Not Registered"
        RfidScanResult unknown = service.processScanAt("C1 69 EE 66", 4000L);
        assertEquals(RfidScanResult.Status.UNKNOWN_UID, unknown.status());
        assertEquals("C169EE66", unknown.uid());
        assertTrue(unknown.message().contains("Product Not Registered"));

        // 5. Out-of-stock item rejected
        RfidScanResult oos = service.processScanAt("DEAD0001", 4500L);
        assertEquals(RfidScanResult.Status.OUT_OF_STOCK, oos.status());

        // 6. Blank UID rejected
        RfidScanResult blank = service.processScanAt("   ", 5000L);
        assertEquals(RfidScanResult.Status.INVALID_UID, blank.status());
    }
}
