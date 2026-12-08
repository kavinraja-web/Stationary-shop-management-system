package com.stationery.rfid;

import com.stationery.model.Product;

import java.time.LocalDateTime;

/**
 * Outcome of processing an incoming RFID UID scan.
 */
public record RfidScanResult(
        Status status,
        String uid,
        Product product,
        String message,
        LocalDateTime timestamp
) {
    public enum Status {
        MATCHED,
        DUPLICATE_IGNORED,
        UNKNOWN_UID,
        OUT_OF_STOCK,
        INVALID_UID,
        ERROR
    }
}
