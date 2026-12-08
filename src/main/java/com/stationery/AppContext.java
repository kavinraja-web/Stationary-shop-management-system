package com.stationery;

import com.stationery.rfid.RfidHttpReceiver;
import com.stationery.rfid.RfidScanService;
import com.stationery.rfid.RfidSerialReceiver;
import com.stationery.service.ProductService;
import com.stationery.service.ReportService;
import com.stationery.service.SalesService;
import com.stationery.service.SettingsService;
import com.stationery.service.StockService;
import com.stationery.web.WebApiServer;

/**
 * Shared application service container and session state.
 */
public class AppContext {

    private static final AppContext INSTANCE = new AppContext();

    private final ProductService productService = new ProductService();
    private final StockService stockService = new StockService();
    private final SalesService salesService = new SalesService();
    private final ReportService reportService = new ReportService();
    private final SettingsService settingsService = new SettingsService();
    private final RfidScanService rfidScanService = new RfidScanService();
    private final RfidHttpReceiver rfidHttpReceiver = new RfidHttpReceiver(rfidScanService);
    private final RfidSerialReceiver rfidSerialReceiver = new RfidSerialReceiver(rfidScanService);
    private final WebApiServer webApiServer = new WebApiServer(
            productService, stockService, salesService, reportService,
            settingsService, rfidScanService, rfidSerialReceiver);

    private String currencySymbol = "INR ";

    private AppContext() {}

    public static AppContext getInstance() {
        return INSTANCE;
    }

    public ProductService getProductService() { return productService; }
    public StockService getStockService() { return stockService; }
    public SalesService getSalesService() { return salesService; }
    public ReportService getReportService() { return reportService; }
    public SettingsService getSettingsService() { return settingsService; }
    public RfidScanService getRfidScanService() { return rfidScanService; }
    public RfidHttpReceiver getRfidHttpReceiver() { return rfidHttpReceiver; }
    public RfidSerialReceiver getRfidSerialReceiver() { return rfidSerialReceiver; }
    public WebApiServer getWebApiServer() { return webApiServer; }

    public String getCurrencySymbol() { return currencySymbol; }
    public void setCurrencySymbol(String currencySymbol) {
        if (currencySymbol != null && !currencySymbol.isBlank()) {
            this.currencySymbol = currencySymbol.trim() + " ";
        }
    }
}
