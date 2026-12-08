package com.stationery.rfid;

import com.stationery.model.Product;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RfidSerialReceiverTest {

    @Test
    void testSerialLineParsingFormatsAndNoiseFiltering() {
        assertEquals("C169EE66", RfidSerialParser.parseLine("RFID: C169EE66").orElseThrow());
        assertEquals("C169EE66", RfidSerialParser.parseLine("  rfid:  c1 69 ee 66 \r\n").orElseThrow());
        assertEquals("947229F4", RfidSerialParser.parseLine("Card UID: 94 72 29 F4").orElseThrow());
        assertEquals("D1BEC566", RfidSerialParser.parseLine("UID tag : D1 BE C5 66").orElseThrow());
        assertEquals("72C7B8E3", RfidSerialParser.parseLine("72 C7 B8 E3").orElseThrow());
        assertEquals("E2003412", RfidSerialParser.parseLine("UID: E2003412").orElseThrow());
        assertEquals("A1B2C3D4", RfidSerialParser.parseLine("a1b2c3d4").orElseThrow());

        assertTrue(RfidSerialParser.parseLine("STATUS: ESP32_RFID_READY").isEmpty());
        assertTrue(RfidSerialParser.parseLine("INFO: Waiting for card").isEmpty());
        assertTrue(RfidSerialParser.parseLine("ets Jul 29 2019 12:21:46").isEmpty());
        assertTrue(RfidSerialParser.parseLine("   ").isEmpty());
        assertTrue(RfidSerialParser.parseLine(null).isEmpty());
    }

    @Test
    void testBackgroundSerialReadingAndReconnectIntoRfidScanService() throws Exception {
        Product notebook = new Product(1, "A4 Notebook", "Paper",
                new BigDecimal("35.00"), new BigDecimal("50.00"), 10, 5, "C169EE66");
        Product pen = new Product(2, "Gel Pen", "Writing",
                new BigDecimal("10.00"), new BigDecimal("15.00"), 20, 5, "DEADBEEF");

        RfidScanService scanService = new RfidScanService(
                Map.of("C169EE66", notebook, "DEADBEEF", pen)::get,
                2000L
        );

        CountDownLatch twoMatchesLatch = new CountDownLatch(2);
        List<RfidScanResult> received = new CopyOnWriteArrayList<>();
        scanService.addListener(res -> {
            received.add(res);
            if (res.status() == RfidScanResult.Status.MATCHED) {
                twoMatchesLatch.countDown();
            }
        });

        Queue<byte[]> firstSessionChunks = new ConcurrentLinkedQueue<>();
        firstSessionChunks.add("STATUS: ESP32_RFID_READY\r\n".getBytes(StandardCharsets.UTF_8));
        firstSessionChunks.add("RFID: C169".getBytes(StandardCharsets.UTF_8));
        firstSessionChunks.add("EE66\r\n".getBytes(StandardCharsets.UTF_8));

        Queue<byte[]> secondSessionChunks = new ConcurrentLinkedQueue<>();
        secondSessionChunks.add("RFID: DEADBEEF\n".getBytes(StandardCharsets.UTF_8));

        AtomicInteger openCount = new AtomicInteger(0);
        CountDownLatch reconnectedLatch = new CountDownLatch(1);

        RfidSerialReceiver receiver = new RfidSerialReceiver(scanService, (port, baud) -> new RfidSerialReceiver.SerialLink() {
            private final int session = openCount.incrementAndGet();
            private volatile boolean open;
            private int polls;

            @Override
            public boolean open() {
                // Fail once during reconnect (attempt 2), succeed on attempt 3
                if (session == 2) {
                    return false;
                }
                open = true;
                return true;
            }

            @Override
            public boolean isOpen() {
                return open;
            }

            @Override
            public int readBytes(byte[] buffer) {
                Queue<byte[]> queue = session == 1 ? firstSessionChunks : secondSessionChunks;
                byte[] next = queue.poll();
                if (next != null) {
                    System.arraycopy(next, 0, buffer, 0, next.length);
                    return next.length;
                }
                polls++;
                if (session == 1 && polls >= 2) {
                    // Simulate USB unplug after delivering first UID
                    open = false;
                    return -1;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return 0;
            }

            @Override
            public void close() {
                open = false;
            }
        }, 60L);

        List<RfidSerialReceiver.ConnectionState> states = new CopyOnWriteArrayList<>();
        receiver.addStatusListener(status -> {
            states.add(status.state());
            if (status.state() == RfidSerialReceiver.ConnectionState.CONNECTED && states.size() > 1) {
                reconnectedLatch.countDown();
            }
        });

        receiver.connect("COM3 - USB-SERIAL CH340", 9600);
        assertTrue(reconnectedLatch.await(3, TimeUnit.SECONDS), "Expected receiver to reconnect after disconnect");
        assertTrue(twoMatchesLatch.await(3, TimeUnit.SECONDS), "Expected both RFID scans to reach RfidScanService");

        receiver.disconnect();
        assertFalse(receiver.isRunning());
        assertEquals(RfidSerialReceiver.ConnectionState.DISCONNECTED, receiver.getStatus().state());

        assertTrue(states.contains(RfidSerialReceiver.ConnectionState.CONNECTED));
        assertTrue(states.contains(RfidSerialReceiver.ConnectionState.RECONNECTING));
        assertTrue(states.contains(RfidSerialReceiver.ConnectionState.DISCONNECTED));

        List<String> matchedUids = received.stream()
                .filter(r -> r.status() == RfidScanResult.Status.MATCHED)
                .map(RfidScanResult::uid)
                .toList();
        assertEquals(List.of("C169EE66", "DEADBEEF"), matchedUids);
    }

    @Test
    void testConnectFailureSetsErrorState() {
        RfidScanService scanService = new RfidScanService(uid -> null, 2000L);
        RfidSerialReceiver receiver = new RfidSerialReceiver(scanService, (port, baud) -> new RfidSerialReceiver.SerialLink() {
            @Override public boolean open() { return false; }
            @Override public boolean isOpen() { return false; }
            @Override public int readBytes(byte[] buffer) { return -1; }
            @Override public void close() {}
        });

        assertThrows(IllegalStateException.class, () -> receiver.connect("COM99", 9600));
        assertEquals(RfidSerialReceiver.ConnectionState.ERROR, receiver.getStatus().state());
        assertFalse(receiver.isRunning());
    }
}
