package com.stationery.web;

import com.stationery.model.Product;
import com.stationery.rfid.RfidScanService;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.service.ProductService;
import com.stationery.service.ReportService;
import com.stationery.service.SalesService;
import com.stationery.service.SettingsService;
import com.stationery.service.StockService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WebApiServerTest {

    @Test
    void testJsonParseAndSerialize() {
        String raw = "{\"customerName\":\"Walk-in\",\"discountAmount\":5.50,\"items\":[{\"productId\":1,\"quantity\":2}]}";
        Map<String, Object> parsed = JsonUtil.parseObject(raw);
        assertEquals("Walk-in", JsonUtil.getString(parsed, "customerName", ""));
        assertEquals(new BigDecimal("5.50"), JsonUtil.getDecimal(parsed, "discountAmount", BigDecimal.ZERO));
        assertTrue(parsed.get("items") instanceof List<?>);

        String back = JsonUtil.toJson(parsed);
        assertTrue(back.contains("\"customerName\":\"Walk-in\""));
        assertTrue(back.contains("\"productId\":1"));
    }

    @Test
    void testRestServerServesWebRootAndRfidScanEndpoints() throws Exception {
        Product pen = new Product(1, "Gel Pen", "Writing", "Reynolds",
                new BigDecimal("8.00"), new BigDecimal("15.00"), 10, 3, "Blue ink", "C169EE66");
        RfidScanService scanService = new RfidScanService(
                uid -> "C169EE66".equals(uid) ? pen : null,
                2000L
        );
        RfidSerialReceiver serialReceiver = new RfidSerialReceiver(scanService);

        WebApiServer server = new WebApiServer(
                new ProductService(),
                new StockService(),
                new SalesService(),
                new ReportService(),
                new SettingsService(),
                scanService,
                serialReceiver
        );

        server.start(0);
        try {
            int port = server.getPort();
            HttpClient client = HttpClient.newHttpClient();

            // 1. Static web page served
            HttpResponse<String> htmlResp = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, htmlResp.statusCode());
            assertTrue(htmlResp.body().contains("StationeryPro"));

            // 2. Registered RFID scan returns 200 + product details
            HttpResponse<String> matchResp = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/rfid/scan"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"uid\":\"C1 69 EE 66\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, matchResp.statusCode());
            assertTrue(matchResp.body().contains("\"status\":\"MATCHED\""));
            assertTrue(matchResp.body().contains("\"brand\":\"Reynolds\""));

            // 3. Unregistered RFID scan returns 404 + "Product Not Registered"
            HttpResponse<String> unknownResp = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/rfid/scan"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"uid\":\"94 72 29 F4\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(404, unknownResp.statusCode());
            assertTrue(unknownResp.body().contains("Product Not Registered"));

            // 4. Latest scan endpoint returns last scan
            HttpResponse<String> latestResp = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/rfid/latest")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertEquals(200, latestResp.statusCode());
            assertTrue(latestResp.body().contains("947229F4"));
        } finally {
            server.stop();
        }
    }
}
