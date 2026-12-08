# Stationery Shop Management System (RFID + JavaFX + Web POS + Docker)

A desktop and web Point-of-Sale (POS) and inventory management application built with **Java 21**, **JavaFX 21**, **JDBC**, **MySQL 8.4**, **ESP32 + RC522 RFID** (`jSerialComm`), an embedded **Java REST API & Web Interface**, and **Docker + noVNC**.

---

## Key Features

- **Direct Dashboard Launch** – Opens straight to the live MySQL dashboard showing Total Products, Today's Sales, Total Sales, **Total Revenue / Net Profit (`Selling - Purchase Cost`)**, Low-Stock Alerts, Recent Sales, and a Daily Sales & Profit `BarChart`.
- **ESP32 + RC522 RFID Integration** – Reads real RFID card UIDs over USB Serial (`jSerialComm` at configurable COM port & baud rate, default `9600`) or HTTP `/api/rfid/scan`, normalizes space-separated UIDs (e.g. `94 72 29 F4` / `C1 69 EE 66`), debounces repeated scans, and handles USB disconnect/reconnect.
- **Product & RFID Registration** – Full CRUD for `Product ID`, `Name`, `Category`, `Brand`, `Purchase Price`, `Selling Price`, `Available Stock`, `Minimum Stock`, `Description`, and unique `RFID UID` with live physical card-tap capture and duplicate-UID prevention.
- **Transactional POS Billing** – Scanning a registered RFID card displays full product details and auto-adds/increments the item in the cart (blocking overselling). Unregistered cards show **"Product Not Registered"** with 1-click registration. Checkout runs inside ACID JDBC transactions (`SELECT ... FOR UPDATE`).
- **Stock Management & Reports** – Current stock status badges (`IN STOCK`, `LOW STOCK`, `OUT OF STOCK`), replenishment, adjustments, product-wise `stock_history`, Daily/Monthly Sales & Profit reports, Best-Selling Products, and CSV export.
- **Embedded Java REST API & Web Interface** – Shares the exact same Java services and MySQL database on port `8085` (zero DB credentials in frontend code).
- **Docker + noVNC Browser JavaFX** – Runs the JavaFX 21 desktop UI (`Xvfb` + `x11vnc` + `noVNC`) and Web POS behind `nginx` on port `8080`.

---

## Project Structure

```text
StationeryShopManagement/
├── pom.xml
├── Dockerfile
├── compose.yaml
├── docker/
│   ├── entrypoint.sh
│   └── nginx.conf
├── config/
│   └── db.properties.example
├── database/
│   ├── schema.sql
│   └── migrations/001_add_product_brand_description.sql
├── firmware/
│   └── esp32_rc522_rfid/esp32_rc522_rfid.ino
├── tools/
│   └── rfid-usb-bridge.ps1
├── docs/                           # GitHub Pages launcher & documentation
│   ├── index.html
│   └── styles.css
└── src/
    ├── main/java/com/stationery/
    │   ├── Launcher.java
    │   ├── MainApp.java
    │   ├── AppContext.java
    │   ├── controller/
    │   ├── dao/
    │   ├── model/
    │   ├── rfid/
    │   ├── service/
    │   ├── util/
    │   └── web/
    ├── main/resources/
    │   ├── styles/application.css
    │   └── web/
    └── test/java/com/stationery/
```

---

## Quick Start

### 1. Run Locally (Maven / Eclipse)
1. Copy `config/db.properties.example` to `config/db.properties` and enter your MySQL credentials (or configure inside **Settings** in the app).
2. Run tests and launch:
   ```powershell
   mvn clean test
   mvn javafx:run
   ```
   Or in Eclipse: **Import → Existing Maven Projects** → run `com.stationery.Launcher`.

### 2. Run in Docker (JavaFX in Browser + Web POS + MySQL)
```powershell
docker compose up -d --build
```
- **JavaFX Desktop GUI (noVNC):** `http://localhost:8080/javafx/` (or `http://localhost:6080`)
- **Web POS & Reports:** `http://localhost:8080/` (or `http://localhost:8085`)

See [DEPLOY_GITHUB_PAGES_AND_DOCKER.md](DEPLOY_GITHUB_PAGES_AND_DOCKER.md) for GitHub Pages + Cloudflare Tunnel setup and `tools/rfid-usb-bridge.ps1` USB forwarding.
