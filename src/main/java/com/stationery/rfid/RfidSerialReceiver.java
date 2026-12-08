package com.stationery.rfid;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Background USB serial reader for ESP32 DevKit V1 + RC522 RFID hardware.
 * Reads lines continuously off the JavaFX Application Thread, handles USB unplug/replug
 * reconnection, and forwards valid UIDs to {@link RfidScanService}.
 */
public class RfidSerialReceiver {

    public static final int DEFAULT_BAUD_RATE = 9600;
    private static final int READ_TIMEOUT_MS = 250;
    private static final long RECONNECT_INTERVAL_MS = 2000L;

    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        RECONNECTING,
        ERROR
    }

    public record SerialPortInfo(String systemPortName, String descriptiveName) {
        public String displayLabel() {
            if (descriptiveName == null || descriptiveName.isBlank()
                    || descriptiveName.equalsIgnoreCase(systemPortName)) {
                return systemPortName;
            }
            return systemPortName + " - " + descriptiveName;
        }
    }

    public record ConnectionStatus(
            ConnectionState state,
            String portName,
            int baudRate,
            String message
    ) {}

    @FunctionalInterface
    public interface SerialStatusListener {
        void onStatusChanged(ConnectionStatus status);
    }

    /**
     * Minimal serial port abstraction so background reader & reconnect logic can be unit tested.
     */
    public interface SerialLink extends AutoCloseable {
        boolean open();
        boolean isOpen();
        int readBytes(byte[] buffer) throws IOException;
        default String lastErrorDetail() { return ""; }
        @Override
        void close();
    }

    @FunctionalInterface
    public interface SerialLinkFactory {
        SerialLink create(String portName, int baudRate);
    }

    private final RfidScanService scanService;
    private final SerialLinkFactory linkFactory;
    private final long reconnectIntervalMs;
    private final List<SerialStatusListener> statusListeners = new CopyOnWriteArrayList<>();

    private volatile boolean running;
    private volatile boolean autoReconnect = true;
    private volatile ConnectionStatus currentStatus =
            new ConnectionStatus(ConnectionState.DISCONNECTED, "", DEFAULT_BAUD_RATE,
                    "ESP32 USB Serial not connected.");
    private volatile SerialLink activeLink;
    private Thread readerThread;

    public RfidSerialReceiver(RfidScanService scanService) {
        this(scanService, RfidSerialReceiver::openJSerialCommLink, RECONNECT_INTERVAL_MS);
    }

    public RfidSerialReceiver(RfidScanService scanService, SerialLinkFactory linkFactory) {
        this(scanService, linkFactory, RECONNECT_INTERVAL_MS);
    }

    public RfidSerialReceiver(RfidScanService scanService, SerialLinkFactory linkFactory, long reconnectIntervalMs) {
        this.scanService = Objects.requireNonNull(scanService, "scanService");
        this.linkFactory = Objects.requireNonNull(linkFactory, "linkFactory");
        this.reconnectIntervalMs = Math.max(50L, reconnectIntervalMs);
    }

    public List<SerialPortInfo> listAvailablePorts() {
        SerialPort[] ports = SerialPort.getCommPorts();
        List<SerialPortInfo> list = new ArrayList<>(ports.length);
        for (SerialPort p : ports) {
            list.add(new SerialPortInfo(p.getSystemPortName(), p.getDescriptivePortName()));
        }
        return list;
    }

    public synchronized void connect(String portName, int baudRate) {
        if (portName == null || portName.isBlank()) {
            updateStatus(ConnectionState.ERROR, "", baudRate,
                    "No COM port selected. Connect ESP32 via USB and refresh ports.");
            throw new IllegalArgumentException("Please select a valid COM port.");
        }
        if (baudRate <= 0) {
            throw new IllegalArgumentException("Baud rate must be positive (default: 9600).");
        }

        String cleanPort = extractSystemPortName(portName);
        disconnect();

        SerialLink initialLink = linkFactory.create(cleanPort, baudRate);
        if (!initialLink.open()) {
            String detail = initialLink.lastErrorDetail();
            initialLink.close();
            String msg = "Unable to open serial port " + cleanPort + " at " + baudRate + " baud."
                       + (detail != null && !detail.isBlank() ? " " + detail : "")
                       + " Close Arduino Serial Monitor (only one app can use a COM port at a time).";
            updateStatus(ConnectionState.ERROR, cleanPort, baudRate, msg);
            throw new IllegalStateException(msg);
        }

        this.activeLink = initialLink;
        this.running = true;
        updateStatus(ConnectionState.CONNECTED, cleanPort, baudRate,
                "Connected to ESP32 on " + cleanPort + " (" + baudRate + " baud).");

        readerThread = new Thread(() -> runReaderLoop(cleanPort, baudRate), "rfid-serial-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    public synchronized void disconnect() {
        running = false;
        SerialLink link = activeLink;
        activeLink = null;
        if (link != null) {
            try {
                link.close();
            } catch (Exception ignored) {
            }
        }
        Thread t = readerThread;
        readerThread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(600);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (currentStatus.state() != ConnectionState.DISCONNECTED) {
            updateStatus(ConnectionState.DISCONNECTED, currentStatus.portName(),
                    currentStatus.baudRate(), "ESP32 USB Serial disconnected.");
        }
    }

    public void setAutoReconnect(boolean autoReconnect) {
        this.autoReconnect = autoReconnect;
    }

    public boolean isAutoReconnect() {
        return autoReconnect;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isConnected() {
        return currentStatus.state() == ConnectionState.CONNECTED;
    }

    public ConnectionStatus getStatus() {
        return currentStatus;
    }

    public void addStatusListener(SerialStatusListener listener) {
        if (listener != null && !statusListeners.contains(listener)) {
            statusListeners.add(listener);
        }
    }

    public void removeStatusListener(SerialStatusListener listener) {
        statusListeners.remove(listener);
    }

    private void runReaderLoop(String portName, int baudRate) {
        StringBuilder lineBuffer = new StringBuilder();
        byte[] chunk = new byte[256];

        while (running) {
            SerialLink link = activeLink;
            if (link == null || !link.isOpen()) {
                if (!handleDisconnectAndReconnect(portName, baudRate,
                        "ESP32 disconnected from " + portName + ". Waiting to reconnect...")) {
                    break;
                }
                lineBuffer.setLength(0);
                continue;
            }

            try {
                int read = link.readBytes(chunk);
                if (read < 0) {
                    if (!handleDisconnectAndReconnect(portName, baudRate,
                            "ESP32 serial connection lost on " + portName + ". Attempting to reconnect...")) {
                        break;
                    }
                    lineBuffer.setLength(0);
                    continue;
                }
                if (read > 0) {
                    String text = new String(chunk, 0, read, StandardCharsets.UTF_8);
                    processIncomingChunk(text, lineBuffer);
                }
            } catch (Exception ex) {
                if (!running) {
                    break;
                }
                if (!handleDisconnectAndReconnect(portName, baudRate,
                        "Serial read error on " + portName + ": " + ex.getMessage())) {
                    break;
                }
                lineBuffer.setLength(0);
            }
        }
    }

    private void processIncomingChunk(String text, StringBuilder lineBuffer) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n' || ch == '\r') {
                if (!lineBuffer.isEmpty()) {
                    String line = lineBuffer.toString();
                    lineBuffer.setLength(0);
                    Optional<String> uid = RfidSerialParser.parseLine(line);
                    uid.ifPresent(scanService::processScan);
                }
            } else {
                // Guard against unbounded line growth from corrupted serial noise
                if (lineBuffer.length() < 512) {
                    lineBuffer.append(ch);
                }
            }
        }
    }

    private boolean handleDisconnectAndReconnect(String portName, int baudRate, String reason) {
        SerialLink old = activeLink;
        activeLink = null;
        if (old != null) {
            try {
                old.close();
            } catch (Exception ignored) {
            }
        }

        if (!running) {
            return false;
        }
        if (!autoReconnect) {
            running = false;
            updateStatus(ConnectionState.ERROR, portName, baudRate, reason);
            return false;
        }

        updateStatus(ConnectionState.RECONNECTING, portName, baudRate, reason);
        while (running) {
            try {
                Thread.sleep(reconnectIntervalMs);
            } catch (InterruptedException e) {
                if (!running) {
                    return false;
                }
                Thread.currentThread().interrupt();
            }
            if (!running) {
                return false;
            }
            SerialLink candidate = linkFactory.create(portName, baudRate);
            if (candidate.open()) {
                activeLink = candidate;
                updateStatus(ConnectionState.CONNECTED, portName, baudRate,
                        "Reconnected to ESP32 on " + portName + " (" + baudRate + " baud).");
                return true;
            } else {
                candidate.close();
            }
        }
        return false;
    }

    private void updateStatus(ConnectionState state, String portName, int baudRate, String message) {
        ConnectionStatus next = new ConnectionStatus(state, portName == null ? "" : portName, baudRate, message);
        this.currentStatus = next;
        for (SerialStatusListener listener : statusListeners) {
            listener.onStatusChanged(next);
        }
    }

    /**
     * Supports either raw system port names (e.g. "COM3") or display labels ("COM3 - Silicon Labs CP210x...").
     */
    public static String extractSystemPortName(String rawSelection) {
        if (rawSelection == null) {
            return "";
        }
        String trimmed = rawSelection.trim();
        int sep = trimmed.indexOf(" - ");
        return sep > 0 ? trimmed.substring(0, sep).trim() : trimmed;
    }

    private static SerialLink openJSerialCommLink(String portName, int baudRate) {
        SerialPort serialPort = SerialPort.getCommPort(portName);
        serialPort.setComPortParameters(baudRate, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
        serialPort.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        serialPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, READ_TIMEOUT_MS, 0);

        return new SerialLink() {
            private volatile String openError = "";

            @Override
            public boolean open() {
                boolean ok = serialPort.openPort();
                if (ok) {
                    // Keep ESP32 out of reset / flash-bootloader states on CP2102/CH340 auto-reset circuits
                    serialPort.clearDTR();
                    serialPort.clearRTS();
                    openError = "";
                } else {
                    int errCode = serialPort.getLastErrorCode();
                    if (errCode == 5) {
                        openError = "Port is busy/locked by another application (Access Denied, code 5).";
                    } else if (errCode != 0) {
                        openError = "OS error code: " + errCode + ".";
                    }
                }
                return ok;
            }

            @Override
            public String lastErrorDetail() {
                return openError;
            }

            @Override
            public boolean isOpen() {
                return serialPort.isOpen();
            }

            @Override
            public int readBytes(byte[] buffer) {
                if (!serialPort.isOpen()) {
                    return -1;
                }
                int n = serialPort.readBytes(buffer, buffer.length);
                if (n < 0) {
                    return -1;
                }
                // On Windows, unplugged USB CDC ports may report 0 bytes while isOpen drops or bytesAvailable < 0
                if (n == 0 && (!serialPort.isOpen() || serialPort.bytesAvailable() < 0)) {
                    return -1;
                }
                return n;
            }

            @Override
            public void close() {
                if (serialPort.isOpen()) {
                    serialPort.closePort();
                }
            }
        };
    }
}
