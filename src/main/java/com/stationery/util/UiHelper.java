package com.stationery.util;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.layout.VBox;

import java.util.Optional;

/**
 * Reusable JavaFX alert, KPI card, and table badge builders.
 */
public final class UiHelper {

    private UiHelper() {}

    public static void showError(String title, Throwable ex) {
        String msg = ex == null ? "Unknown error" : rootMessage(ex);
        showAlert(Alert.AlertType.ERROR, title, msg);
    }

    public static void showError(String title, String message) {
        showAlert(Alert.AlertType.ERROR, title, message);
    }

    public static void showInfo(String title, String message) {
        showAlert(Alert.AlertType.INFORMATION, title, message);
    }

    public static boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        Optional<ButtonType> res = alert.showAndWait();
        return res.isPresent() && res.get() == ButtonType.OK;
    }

    private static void showAlert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public static String rootMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : cur.toString();
    }

    public static VBox createKpiCard(String labelText, Label valueLabel, String accentStyleClass) {
        Label title = new Label(labelText);
        title.getStyleClass().add("kpi-label");
        valueLabel.getStyleClass().add("kpi-value");

        VBox box = new VBox(6, title, valueLabel);
        box.getStyleClass().addAll("kpi-card", accentStyleClass);
        return box;
    }

    public static <T> void applyStockBadgeFactory(TableColumn<T, String> column) {
        column.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(status);
                if ("OUT OF STOCK".equals(status)) {
                    badge.getStyleClass().add("badge-out");
                } else if ("LOW STOCK".equals(status)) {
                    badge.getStyleClass().add("badge-low");
                } else {
                    badge.getStyleClass().add("badge-ok");
                }
                setGraphic(badge);
                setText(null);
            }
        });
    }
}
