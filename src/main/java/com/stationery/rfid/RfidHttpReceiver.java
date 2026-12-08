package com.stationery.rfid;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight embedded HTTP endpoint for future ESP32-C3 Super Mini + RC522 Wi-Fi RFID readers.
 * Endpoints:
 *   GET  /api/rfid/health -> 200 OK status JSON
 *   POST /api/rfid/scan   -> accepts JSON {"uid":"E2003412"} or form/query uid=E2003412
 */
public class RfidHttpReceiver {

    private static final Pattern JSON_UID_PATTERN = Pattern.compile("\"uid\"\\s*:\\s*\"([^\"]+)\"");

    private final RfidScanService scanService;
    private HttpServer server;
    private int port;

    public RfidHttpReceiver(RfidScanService scanService) {
        this.scanService = scanService;
    }

    public synchronized void start(int port) throws IOException {
        if (server != null) {
            stop();
        }
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.createContext("/api/rfid/health", this::handleHealth);
        http.createContext("/api/rfid/scan", this::handleScan);
        http.setExecutor(Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "rfid-http-worker");
            t.setDaemon(true);
            return t;
        }));
        http.start();
        this.server = http;
        this.port = port;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        return port;
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        String json = "{\"status\":\"listening\",\"port\":" + port + ",\"hardwareConnected\":false}";
        sendJson(exchange, 200, json);
    }

    private void handleScan(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Use POST /api/rfid/scan\"}");
            return;
        }

        String body;
        try (InputStream is = exchange.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        String uid = extractUid(body, exchange.getRequestURI().getQuery());
        RfidScanResult result = scanService.processScan(uid);

        int code = switch (result.status()) {
            case MATCHED, DUPLICATE_IGNORED -> 200;
            case UNKNOWN_UID -> 404;
            case OUT_OF_STOCK -> 409;
            case INVALID_UID -> 400;
            case ERROR -> 500;
        };

        String productName = result.product() == null ? "" : escapeJson(result.product().getProductName());
        String response = String.format(
                "{\"status\":\"%s\",\"uid\":\"%s\",\"product\":\"%s\",\"message\":\"%s\"}",
                result.status().name(),
                escapeJson(result.uid()),
                productName,
                escapeJson(result.message())
        );
        sendJson(exchange, code, response);
    }

    private String extractUid(String body, String query) {
        if (body != null && !body.isBlank()) {
            Matcher m = JSON_UID_PATTERN.matcher(body);
            if (m.find()) {
                return m.group(1).trim();
            }
            for (String pair : body.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && "uid".equalsIgnoreCase(kv[0].trim())) {
                    return kv[1].trim();
                }
            }
            if (!body.contains("{") && !body.contains("=")) {
                return body.trim();
            }
        }
        if (query != null) {
            for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && "uid".equalsIgnoreCase(kv[0].trim())) {
                    return kv[1].trim();
                }
            }
        }
        return "";
    }

    private void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
