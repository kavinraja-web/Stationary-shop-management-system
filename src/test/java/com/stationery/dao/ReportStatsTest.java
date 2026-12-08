package com.stationery.dao;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ReportStatsTest {

    @Test
    void testNetProfitSubtractsPurchaseCostFromSales() {
        var stats = new ReportDAO.DashboardStats(
                5,
                12,
                3,
                new BigDecimal("150.00"),
                new BigDecimal("95.00"),
                new BigDecimal("1200.00"),
                new BigDecimal("780.00"),
                1
        );

        assertEquals(new BigDecimal("55.00"), stats.todayNetProfit());
        assertEquals(new BigDecimal("420.00"), stats.totalNetProfit());
    }

    @Test
    void testNetProfitHandlesNullSafely() {
        var stats = new ReportDAO.DashboardStats(0, 0, 0, null, null, null, null, 0);
        assertEquals(BigDecimal.ZERO, stats.todayNetProfit());
        assertEquals(BigDecimal.ZERO, stats.totalNetProfit());
    }
}
