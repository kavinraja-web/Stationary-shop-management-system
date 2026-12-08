const params = new URLSearchParams(window.location.search);
const API_BASE = (params.get("api") || window.API_BASE || "").replace(/\/$/, "");

let currency = "INR ";
let shopMeta = { shopName: "Stationery Shop", shopAddress: "", shopPhone: "" };
let cart = [];
let productsById = {};
let salesById = {};
let lastSeenScanStamp = "";
let lastUnknownUid = "";
let latestScannedUid = "";

function apiUrl(path) {
  return API_BASE + path;
}

async function apiFetch(path, options = {}) {
  const res = await fetch(apiUrl(path), {
    headers: { "Content-Type": "application/json", ...(options.headers || {}) },
    ...options
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = new Error(data.error || data.message || `HTTP ${res.status}`);
    err.status = res.status;
    err.data = data;
    throw err;
  }
  return data;
}

function money(val) {
  return Number(val || 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function esc(str) {
  return String(str ?? "").replace(/[&<>"']/g, c => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
  }[c]));
}

// Navigation
const tabTitles = {
  dashboard: ["Dashboard", "Real-time MySQL inventory, sales, and net profit (Selling - Purchase)"],
  pos: ["Sales & RFID POS", "Scan RFID cards to display product details, bill customers, and update stock"],
  products: ["Products & RFID Registration", "Register stationery items and link unique RFID card UIDs"],
  stock: ["Inventory & Stock Management", "Monitor low stock, replenish quantities, and audit movements"],
  reports: ["Invoices & Sales Reports", "Daily/monthly sales, net profit, and billing history"]
};

document.querySelectorAll(".nav-btn").forEach(btn => {
  btn.addEventListener("click", () => switchTab(btn.dataset.tab));
});

function switchTab(tab) {
  document.querySelectorAll(".nav-btn").forEach(b => b.classList.toggle("active", b.dataset.tab === tab));
  document.querySelectorAll(".tab-panel").forEach(p => p.classList.toggle("active", p.id === `tab-${tab}`));
  const [title, sub] = tabTitles[tab] || ["StationeryPro", ""];
  document.getElementById("pageTitle").textContent = title;
  document.getElementById("pageSub").textContent = sub;

  if (tab === "dashboard") loadDashboard();
  if (tab === "pos") searchPosCatalog();
  if (tab === "products") loadProducts();
  if (tab === "stock") { loadStock(); loadStockHistory(null); }
  if (tab === "reports") loadReports();
}

async function loadHealthAndSettings() {
  try {
    const [health, settings] = await Promise.all([
      apiFetch("/api/health"),
      apiFetch("/api/settings").catch(() => ({}))
    ]);
    if (settings.shopCurrency) currency = `${settings.shopCurrency} `;
    if (settings.shopName) {
      shopMeta = settings;
      document.getElementById("shopBadge").textContent = settings.shopName;
    }
    const badge = document.getElementById("healthBadge");
    if (health.databaseConnected) {
      badge.className = "pill pill-ok";
      badge.textContent = health.hardwareConnected
        ? `DB OK | ESP32 ${health.serialPort}`
        : "MySQL Connected";
    } else {
      badge.className = "pill pill-err";
      badge.textContent = "DB Disconnected";
    }
  } catch (e) {
    const badge = document.getElementById("healthBadge");
    badge.className = "pill pill-err";
    badge.textContent = "API Offline";
  }
}

async function loadDashboard() {
  try {
    const data = await apiFetch("/api/reports/summary");
    const st = data.stats;
    document.getElementById("kpiProducts").textContent = st.totalProducts;
    document.getElementById("kpiLowStockSub").textContent = `${st.lowStockCount} low-stock item(s)`;
    document.getElementById("kpiTodaySales").textContent = currency + money(st.todaySalesRevenue);
    document.getElementById("kpiTodayCountSub").textContent = `${st.todaySalesCount} invoice(s) today`;
    document.getElementById("kpiTotalSales").textContent = currency + money(st.totalGrossSales);
    document.getElementById("kpiTotalCountSub").textContent = `${st.totalSalesCount} total invoice(s)`;
    document.getElementById("kpiNetProfit").textContent = currency + money(st.totalNetProfit);
    document.getElementById("kpiTodayProfitSub").textContent = `Today's Profit: ${currency}${money(st.todayNetProfit)}`;

    document.getElementById("dashLowStockBody").innerHTML = (data.lowStock || []).map(p => `
      <tr>
        <td>${esc(p.productName)}</td>
        <td>${p.availableQuantity}</td>
        <td>${p.minimumStock}</td>
        <td><span class="pill ${p.availableQuantity <= 0 ? "pill-err" : "pill-warn"}">${esc(p.stockStatus)}</span></td>
      </tr>
    `).join("") || `<tr><td colspan="4" class="muted">No low-stock products.</td></tr>`;

    document.getElementById("dashBestBody").innerHTML = (data.bestSellers || []).slice(0, 8).map(b => `
      <tr>
        <td>${esc(b.productName)}</td>
        <td>${b.unitsSold}</td>
        <td>${currency}${money(b.grossSales)}</td>
        <td class="ok-text"><strong>${currency}${money(b.netProfit)}</strong></td>
      </tr>
    `).join("") || `<tr><td colspan="4" class="muted">No sales recorded yet.</td></tr>`;
  } catch (e) {
    console.error("Dashboard load failed", e);
  }
}

// POS & RFID
async function searchPosCatalog() {
  const q = document.getElementById("posSearchInput").value.trim();
  const data = await apiFetch(`/api/products?q=${encodeURIComponent(q)}`);
  const body = document.getElementById("posCatalogBody");
  const list = data.products || [];
  list.forEach(p => { productsById[p.productId] = p; });
  body.innerHTML = list.map(p => `
    <tr>
      <td>#${p.productId}</td>
      <td><strong>${esc(p.productName)}</strong></td>
      <td>${esc(p.brand || "-")}</td>
      <td>${currency}${money(p.sellingPrice)}</td>
      <td>${p.availableQuantity}</td>
      <td><code>${esc(p.rfidUid || "-")}</code></td>
      <td><button class="btn btn-primary btn-sm" onclick="addProductToCart(productsById[${p.productId}])">Add</button></td>
    </tr>
  `).join("") || `<tr><td colspan="7" class="muted">No matching products.</td></tr>`;
}

async function manualRfidScan() {
  const input = document.getElementById("posRfidInput");
  const uid = input.value.trim();
  if (!uid) return;
  input.value = "";
  try {
    const res = await fetch(apiUrl("/api/rfid/scan"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ uid })
    });
    const scan = await res.json();
    applyScanToPos(scan);
  } catch (e) {
    setPosBanner("banner-err", "RFID scan error: " + e.message, "");
  }
}

function applyScanToPos(scan) {
  if (!scan) return;
  latestScannedUid = scan.uid || latestScannedUid;
  if (scan.status === "DUPLICATE_IGNORED") return;

  if (scan.status === "MATCHED" && scan.product) {
    renderScannedDetails(scan.product);
    addProductToCart(scan.product);
  } else if (scan.status === "UNKNOWN_UID") {
    renderUnknownDetails(scan.uid);
    setPosBanner("banner-err", `Product Not Registered (UID: ${scan.uid})`, scan.uid);
  } else if (scan.status === "OUT_OF_STOCK" && scan.product) {
    renderScannedDetails(scan.product);
    setPosBanner("banner-warn", scan.message, "");
  } else {
    setPosBanner("banner-err", scan.message || "Invalid RFID scan.", "");
  }
}

function renderScannedDetails(p) {
  document.getElementById("detUid").textContent = p.rfidUid || "-";
  document.getElementById("detId").textContent = "#" + p.productId;
  document.getElementById("detStock").textContent = `${p.availableQuantity} (${p.stockStatus})`;
  document.getElementById("detName").textContent = p.productName;
  document.getElementById("detCat").textContent = p.category;
  document.getElementById("detBrand").textContent = p.brand || "-";
  document.getElementById("detSell").textContent = currency + money(p.sellingPrice);
  document.getElementById("detBuy").textContent = currency + money(p.purchasePrice);
  document.getElementById("detMin").textContent = p.minimumStock;
  document.getElementById("detDesc").textContent = p.description || "-";
}

function renderUnknownDetails(uid) {
  document.getElementById("detUid").textContent = uid;
  document.getElementById("detId").textContent = "-";
  document.getElementById("detStock").textContent = "-";
  document.getElementById("detName").textContent = "Product Not Registered";
  document.getElementById("detCat").textContent = "-";
  document.getElementById("detBrand").textContent = "-";
  document.getElementById("detSell").textContent = "-";
  document.getElementById("detBuy").textContent = "-";
  document.getElementById("detMin").textContent = "-";
  document.getElementById("detDesc").textContent = `Click 'Register This RFID Card' to map UID ${uid} to a product.`;
}

function setPosBanner(cls, msg, unknownUid) {
  const banner = document.getElementById("posBanner");
  banner.className = `banner ${cls}`;
  banner.querySelector("span").textContent = msg;
  lastUnknownUid = unknownUid || "";
  document.getElementById("posRegisterBtn").classList.toggle("hidden", !unknownUid);
}

document.getElementById("posRegisterBtn").addEventListener("click", () => {
  resetProductForm();
  document.getElementById("prodRfid").value = lastUnknownUid;
  switchTab("products");
});

function addProductToCart(p) {
  if (p.availableQuantity <= 0) {
    setPosBanner("banner-warn", `Out of Stock: '${p.productName}' has 0 available.`, "");
    return;
  }
  const existing = cart.find(c => c.productId === p.productId);
  if (existing) {
    if (existing.quantity + 1 > p.availableQuantity) {
      setPosBanner("banner-warn", `Stock limit reached for '${p.productName}' (max ${p.availableQuantity}).`, "");
      return;
    }
    existing.quantity += 1;
  } else {
    cart.push({ productId: p.productId, productName: p.productName, unitPrice: Number(p.sellingPrice), availableStock: p.availableQuantity, quantity: 1 });
  }
  renderCart();
  setPosBanner("banner-success", `Added '${p.productName}' (${currency}${money(p.sellingPrice)}) to billing cart.`, "");
}

function adjustCart(idx, delta) {
  const item = cart[idx];
  const next = item.quantity + delta;
  if (next <= 0) {
    cart.splice(idx, 1);
  } else if (next > item.availableStock) {
    setPosBanner("banner-warn", `Cannot exceed available stock (${item.availableStock}).`, "");
    return;
  } else {
    item.quantity = next;
  }
  renderCart();
}

function clearCart() {
  cart = [];
  document.getElementById("cartDiscount").value = "0";
  renderCart();
}

function renderCart() {
  const body = document.getElementById("cartBody");
  body.innerHTML = cart.map((c, idx) => `
    <tr>
      <td>${esc(c.productName)}</td>
      <td>
        <button class="btn btn-sec btn-sm" onclick="adjustCart(${idx}, -1)">-</button>
        <strong>${c.quantity}</strong>
        <button class="btn btn-sec btn-sm" onclick="adjustCart(${idx}, 1)">+</button>
      </td>
      <td>${money(c.unitPrice)}</td>
      <td><strong>${money(c.unitPrice * c.quantity)}</strong></td>
      <td><button class="btn btn-danger btn-sm" onclick="adjustCart(${idx}, -9999)">x</button></td>
    </tr>
  `).join("") || `<tr><td colspan="5" class="muted">Cart is empty.</td></tr>`;

  const sub = cart.reduce((s, c) => s + c.unitPrice * c.quantity, 0);
  const disc = Math.max(0, Number(document.getElementById("cartDiscount").value || 0));
  const total = Math.max(0, sub - disc);
  document.getElementById("cartSubtotal").textContent = currency + money(sub);
  document.getElementById("cartTotal").textContent = currency + money(total);
}

document.getElementById("cartDiscount").addEventListener("input", renderCart);

async function checkoutCart() {
  if (!cart.length) {
    setPosBanner("banner-warn", "Billing cart is empty.", "");
    return;
  }
  try {
    const payload = {
      customerName: document.getElementById("cartCustomer").value.trim() || "Walk-in Customer",
      paymentMethod: document.getElementById("cartPayment").value,
      discountAmount: Number(document.getElementById("cartDiscount").value || 0),
      items: cart.map(c => ({ productId: c.productId, quantity: c.quantity }))
    };
    const res = await apiFetch("/api/sales/checkout", { method: "POST", body: JSON.stringify(payload) });
    clearCart();
    setPosBanner("banner-success", `Sale ${res.sale.invoiceNumber} saved & stock updated!`, "");
    showInvoiceModal(res.sale, res.sale.items || []);
    searchPosCatalog();
    loadDashboard();
  } catch (e) {
    setPosBanner("banner-err", "Checkout failed: " + e.message, "");
  }
}

// Products CRUD
async function loadProducts() {
  const q = document.getElementById("prodSearchInput").value.trim();
  const data = await apiFetch(`/api/products?q=${encodeURIComponent(q)}`);
  const list = data.products || [];
  list.forEach(p => { productsById[p.productId] = p; });
  document.getElementById("productsBody").innerHTML = list.map(p => `
    <tr>
      <td>#${p.productId}</td>
      <td><strong>${esc(p.productName)}</strong><br/><span class="muted">${esc(p.description || "")}</span></td>
      <td>${esc(p.brand || "-")}</td>
      <td>${esc(p.category)}</td>
      <td>${money(p.purchasePrice)} / <strong>${money(p.sellingPrice)}</strong></td>
      <td>${p.availableQuantity} (min ${p.minimumStock})</td>
      <td><code>${esc(p.rfidUid || "-")}</code></td>
      <td class="row-gap">
        <button class="btn btn-sec btn-sm" onclick="editProduct(productsById[${p.productId}])">Edit</button>
        <button class="btn btn-danger btn-sm" onclick="deleteProduct(${p.productId})">Del</button>
      </td>
    </tr>
  `).join("") || `<tr><td colspan="8" class="muted">No products registered.</td></tr>`;
}

function editProduct(p) {
  document.getElementById("prodFormTitle").textContent = `Edit Product #${p.productId}`;
  document.getElementById("prodId").value = p.productId;
  document.getElementById("prodName").value = p.productName;
  document.getElementById("prodCat").value = p.category;
  document.getElementById("prodBrand").value = p.brand || "";
  document.getElementById("prodBuy").value = p.purchasePrice;
  document.getElementById("prodSell").value = p.sellingPrice;
  document.getElementById("prodQty").value = p.availableQuantity;
  document.getElementById("prodMin").value = p.minimumStock;
  document.getElementById("prodRfid").value = p.rfidUid || "";
  document.getElementById("prodDesc").value = p.description || "";
}

function resetProductForm() {
  document.getElementById("prodFormTitle").textContent = "Register New Product";
  document.getElementById("productForm").reset();
  document.getElementById("prodId").value = "";
  document.getElementById("prodMin").value = "10";
  document.getElementById("prodQty").value = "0";
  document.getElementById("prodFormMsg").textContent = "";
}

async function fillLatestScannedUid() {
  try {
    const res = await apiFetch("/api/rfid/latest");
    if (res.hasScan && res.scan && res.scan.uid) {
      document.getElementById("prodRfid").value = res.scan.uid;
    } else if (latestScannedUid) {
      document.getElementById("prodRfid").value = latestScannedUid;
    }
  } catch (e) {
    if (latestScannedUid) document.getElementById("prodRfid").value = latestScannedUid;
  }
}

async function saveProduct(ev) {
  ev.preventDefault();
  const id = document.getElementById("prodId").value;
  const payload = {
    productName: document.getElementById("prodName").value.trim(),
    category: document.getElementById("prodCat").value.trim(),
    brand: document.getElementById("prodBrand").value.trim(),
    purchasePrice: document.getElementById("prodBuy").value,
    sellingPrice: document.getElementById("prodSell").value,
    availableQuantity: Number(document.getElementById("prodQty").value),
    minimumStock: Number(document.getElementById("prodMin").value),
    rfidUid: document.getElementById("prodRfid").value.trim(),
    description: document.getElementById("prodDesc").value.trim()
  };
  const msgEl = document.getElementById("prodFormMsg");
  try {
    if (id) {
      await apiFetch(`/api/products/${id}`, { method: "PUT", body: JSON.stringify(payload) });
      msgEl.className = "ok-text";
      msgEl.textContent = "Product updated in MySQL.";
    } else {
      await apiFetch("/api/products", { method: "POST", body: JSON.stringify(payload) });
      msgEl.className = "ok-text";
      msgEl.textContent = "Product registered in MySQL.";
      resetProductForm();
    }
    loadProducts();
  } catch (e) {
    msgEl.className = "warn-text";
    msgEl.textContent = e.message;
  }
}

async function deleteProduct(id) {
  if (!confirm(`Delete product #${id}?`)) return;
  try {
    await apiFetch(`/api/products/${id}`, { method: "DELETE" });
    loadProducts();
  } catch (e) {
    alert(e.message);
  }
}

// Stock & History
async function loadStock() {
  const data = await apiFetch("/api/stock");
  document.getElementById("stockBody").innerHTML = (data.products || []).map(p => `
    <tr>
      <td>#${p.productId}</td>
      <td><strong>${esc(p.productName)}</strong></td>
      <td>${esc(p.brand || "-")}</td>
      <td>${p.availableQuantity}</td>
      <td>${p.minimumStock}</td>
      <td><span class="pill ${p.availableQuantity <= 0 ? "pill-err" : (p.availableQuantity <= p.minimumStock ? "pill-warn" : "pill-ok")}">${esc(p.stockStatus)}</span></td>
      <td class="row-gap">
        <button class="btn btn-success btn-sm" onclick="restockPrompt(${p.productId})">+ Restock</button>
        <button class="btn btn-sec btn-sm" onclick="loadStockHistory(${p.productId})">History</button>
      </td>
    </tr>
  `).join("") || `<tr><td colspan="7" class="muted">No products found.</td></tr>`;
}

async function restockPrompt(productId) {
  const qty = prompt("Quantity to add (> 0):");
  if (!qty) return;
  try {
    await apiFetch(`/api/stock/${productId}/restock`, {
      method: "POST",
      body: JSON.stringify({ quantity: Number(qty), notes: "Web stock replenishment" })
    });
    loadStock();
    loadStockHistory(productId);
  } catch (e) {
    alert(e.message);
  }
}

async function loadStockHistory(productId) {
  document.getElementById("stockHistTitle").textContent = productId
    ? `Stock Movement History (Product #${productId})`
    : "Stock Movement History (All Products)";
  const q = productId ? `?productId=${productId}` : "";
  const data = await apiFetch(`/api/stock/history${q}`);
  document.getElementById("stockHistoryBody").innerHTML = (data.history || []).map(h => `
    <tr>
      <td>${esc(h.changedAt)}</td>
      <td>${esc(h.productName)}</td>
      <td>${esc(h.changeType)}</td>
      <td>${h.quantityChange > 0 ? "+" + h.quantityChange : h.quantityChange}</td>
      <td>${h.previousQuantity} &rarr; ${h.newQuantity}</td>
      <td>${esc((h.referenceCode ? h.referenceCode + " | " : "") + h.notes)}</td>
    </tr>
  `).join("") || `<tr><td colspan="6" class="muted">No stock history records.</td></tr>`;
}

// Reports & Sales History
async function loadReports() {
  const [rep, salesData] = await Promise.all([apiFetch("/api/reports/summary"), apiFetch("/api/sales")]);
  document.getElementById("dailyReportBody").innerHTML = (rep.dailySales || []).map(r => `
    <tr><td>${esc(r.periodLabel)}</td><td>${r.invoiceCount}</td><td>${currency}${money(r.grossSales)}</td><td class="ok-text"><strong>${currency}${money(r.netProfit)}</strong></td></tr>
  `).join("") || `<tr><td colspan="4" class="muted">No sales yet.</td></tr>`;

  document.getElementById("monthlyReportBody").innerHTML = (rep.monthlySales || []).map(r => `
    <tr><td>${esc(r.periodLabel)}</td><td>${r.invoiceCount}</td><td>${currency}${money(r.grossSales)}</td><td class="ok-text"><strong>${currency}${money(r.netProfit)}</strong></td></tr>
  `).join("") || `<tr><td colspan="4" class="muted">No monthly sales yet.</td></tr>`;

  const salesList = salesData.sales || [];
  salesList.forEach(s => { salesById[s.saleId] = s; });
  document.getElementById("salesHistoryBody").innerHTML = salesList.map(s => `
    <tr>
      <td><strong>${esc(s.invoiceNumber)}</strong></td>
      <td>${esc(s.saleDate)}</td>
      <td>${esc(s.customerName)}</td>
      <td>${esc(s.paymentMethod)}</td>
      <td>${currency}${money(s.subtotal)}</td>
      <td>${currency}${money(s.discountAmount)}</td>
      <td><strong>${currency}${money(s.totalAmount)}</strong></td>
      <td><button class="btn btn-sec btn-sm" onclick="openSaleInvoice(salesById[${s.saleId}])">Invoice</button></td>
    </tr>
  `).join("") || `<tr><td colspan="8" class="muted">No invoices recorded.</td></tr>`;
}

async function openSaleInvoice(sale) {
  const data = await apiFetch(`/api/sales/${sale.saleId}/items`);
  showInvoiceModal(sale, data.items || []);
}

function showInvoiceModal(sale, items) {
  const lines = [
    "====================================================",
    `  ${shopMeta.shopName || "Stationery Shop"}`,
    shopMeta.shopAddress ? `  ${shopMeta.shopAddress}` : "",
    shopMeta.shopPhone ? `  Tel: ${shopMeta.shopPhone}` : "",
    "====================================================",
    `Invoice #: ${sale.invoiceNumber}`,
    `Date     : ${sale.saleDate}`,
    `Customer : ${sale.customerName}`,
    `Payment  : ${sale.paymentMethod}`,
    "----------------------------------------------------",
    ...items.map(i => `${String(i.productName).padEnd(24).slice(0,24)} x${String(i.quantity).padEnd(3)} ${money(i.unitPrice).padStart(8)} = ${money(i.lineTotal).padStart(9)}`),
    "----------------------------------------------------",
    `Subtotal : ${currency}${money(sale.subtotal)}`,
    `Discount : ${currency}${money(sale.discountAmount)}`,
    `TOTAL    : ${currency}${money(sale.totalAmount)}`,
    "===================================================="
  ].filter(Boolean);
  document.getElementById("invoicePreview").textContent = lines.join("\n");
  document.getElementById("invoiceModal").classList.remove("hidden");
}

function closeInvoiceModal() {
  document.getElementById("invoiceModal").classList.add("hidden");
}

// Live RFID scan polling so hardware scans also reflect in the Web UI
setInterval(async () => {
  if (!document.getElementById("livePollToggle").checked) return;
  try {
    const res = await apiFetch("/api/rfid/latest");
    if (res.hasScan && res.scan) {
      const stamp = `${res.scan.isoTimestamp || res.scan.timestamp}|${res.scan.uid}|${res.scan.status}`;
      if (stamp !== lastSeenScanStamp) {
        const isFirstSync = lastSeenScanStamp === "";
        lastSeenScanStamp = stamp;
        latestScannedUid = res.scan.uid || latestScannedUid;
        if (!isFirstSync && document.getElementById("tab-pos").classList.contains("active")) {
          applyScanToPos(res.scan);
        }
      }
    }
  } catch (_) {}
}, 1500);

document.getElementById("posRfidInput").addEventListener("keydown", e => {
  if (e.key === "Enter") manualRfidScan();
});
document.getElementById("posSearchInput").addEventListener("keydown", e => {
  if (e.key === "Enter") searchPosCatalog();
});

const jfxLink = document.getElementById("openJavafxLink");
if (jfxLink) {
  if (window.location.port === "8085") {
    jfxLink.href = `${window.location.protocol}//${window.location.hostname}:6080/vnc.html?autoconnect=true&resize=scale`;
  } else {
    jfxLink.href = `${API_BASE}/javafx/`;
  }
}

loadHealthAndSettings();
loadDashboard();
renderCart();
