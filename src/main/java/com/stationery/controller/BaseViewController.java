package com.stationery.controller;

import javafx.scene.Parent;

/**
 * Base class for workspace views managed inside MainShellController.
 */
public abstract class BaseViewController implements RefreshableView {
    public abstract Parent getView();
}
