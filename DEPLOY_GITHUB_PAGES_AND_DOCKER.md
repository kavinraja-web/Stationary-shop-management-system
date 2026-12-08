# Deploying Dockerized JavaFX + Web POS + GitHub Pages (`<yourregno>.github.io`)

## Why a Tunnel or Cloud Host Is Required
GitHub Pages (`https://<your-github-username>.github.io`) serves **static files only** (`docs/index.html`) and cannot run Java 21, JavaFX, MySQL, or Docker containers on GitHub's servers.

To satisfy **"opening `<yourregno>.github.io` opens the Docker-deployed JavaFX app"**:
1. Docker runs **two containers**:
   - `stationery-mysql`: MySQL 8.4 (`stationery_shop`)
   - `stationery-app`: JavaFX 21 desktop window streamed live to browsers via **Xvfb + x11vnc + noVNC** (`/javafx/`), **Web POS + REST API** (`/` and `/api/*`), unified on port `8080` via `nginx`.
2. A free **Cloudflare Quick Tunnel** (or cloud Docker VM) exposes `localhost:8080` over HTTPS.
3. GitHub Pages (`docs/index.html`) connects directly to that HTTPS URL and opens both the **Live JavaFX Window** and the **Web POS**.

---

## Step 1: Start the Dockerized App (Preserving Existing MySQL Data)

From `StationeryShopManagement/`:

```powershell
# If your existing stationery-mysql container is already running:
docker compose up -d --build --no-deps app

# Or on a fresh machine (starts both MySQL and App):
# docker compose up -d --build
```

Verify locally in your browser:
- **Live JavaFX Desktop GUI (noVNC):** `http://localhost:8080/javafx/` (or `http://localhost:6080`)
- **Web POS & Reports:** `http://localhost:8080/` (or `http://localhost:8085`)

---

## Step 2: Connect Physical ESP32 + RC522 (`COM3`) on Windows (Optional)

Docker Desktop on Windows does not directly expose `COM3` inside Linux containers. Keep **Arduino Serial Monitor closed** and run:

```powershell
.\tools\rfid-usb-bridge.ps1 -Port COM3 -Baud 9600
```

Tapping an RFID card on the RC522 reader sends the UID over HTTP to Docker (`http://localhost:8085/api/rfid/scan`), updating both the **JavaFX POS** (in noVNC) and the **Web POS**.

---

## Step 3: Expose Docker Over HTTPS for `<yourregno>.github.io`

Install/run Cloudflare Tunnel (`winget install Cloudflare.cloudflared`):

```powershell
cloudflared tunnel --url http://localhost:8080
```

Copy the generated `https://xxxx-xxxx.trycloudflare.com` URL.

---

## Step 4: Publish `docs/` to GitHub Pages

1. Create a GitHub repository named `<your-github-username>.github.io` (or any repo with GitHub Pages enabled from `/docs`).
2. *(Optional for 1-click demo)* Set `DEFAULT_BACKEND_URL = "https://xxxx-xxxx.trycloudflare.com";` in `docs/index.html` before pushing—or pass `?backend=https://xxxx-xxxx.trycloudflare.com` in the URL or paste it into the portal bar on the page.
3. Push `docs/` to GitHub and enable **Settings → Pages → Deploy from a branch → `/docs`**.
4. Visit `https://<your-github-username>.github.io` to open the live Dockerized JavaFX application in your browser.
