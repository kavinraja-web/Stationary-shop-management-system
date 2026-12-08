package com.stationery.controller;

/**
 * Implemented by all workspace screens so data reloads cleanly from MySQL on navigation.
 */
public interface RefreshableView {
    void refreshData();
}
