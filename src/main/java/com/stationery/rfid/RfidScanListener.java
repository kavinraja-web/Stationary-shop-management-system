package com.stationery.rfid;

/**
 * Callback interface implemented by POS Billing or diagnostic views to handle RFID scans.
 */
@FunctionalInterface
public interface RfidScanListener {
    void onRfidScan(RfidScanResult result);
}
