package com.stationery.service;

import com.stationery.dao.SettingsDAO;

import java.sql.SQLException;
import java.util.Map;

/**
 * Persists shop metadata and RFID settings in MySQL shop_settings.
 */
public class SettingsService {

    private final SettingsDAO settingsDAO = new SettingsDAO();

    public Map<String, String> loadSettings() throws SQLException {
        return settingsDAO.findAll();
    }

    public void saveSettings(Map<String, String> entries) throws SQLException {
        for (Map.Entry<String, String> e : entries.entrySet()) {
            settingsDAO.upsert(e.getKey(), e.getValue() == null ? "" : e.getValue().trim());
        }
    }
}
