"use strict";

const API = "";

// ============================================================
// NEXUS CONNECT – DASHBOARD THEMES
// ============================================================

const themeSelect = document.getElementById("themeSelect");
const themeStorageKey = "nexus-dashboard-theme";
const validThemes = ["dark", "light", "nexus"];

function applyDashboardTheme(theme, persist = false) {
    const selectedTheme = validThemes.includes(theme) ? theme : "dark";

    document.documentElement.dataset.theme = selectedTheme;

    if (themeSelect) {
        themeSelect.value = selectedTheme;
    }

    const themeMeta = document.querySelector('meta[name="theme-color"]');
    if (themeMeta) {
        const colors = {
            dark: "#090d18",
            light: "#edf2f8",
            nexus: "#080f18"
        };
        themeMeta.setAttribute("content", colors[selectedTheme]);
    }

    if (persist) {
        try {
            localStorage.setItem(themeStorageKey, selectedTheme);
        } catch {
            // Theme bleibt für die aktuelle Sitzung aktiv.
        }
    }
}

let initialTheme = "dark";

try {
    const savedTheme = localStorage.getItem(themeStorageKey);
    if (validThemes.includes(savedTheme)) {
        initialTheme = savedTheme;
    }
} catch {
    // Ohne lokalen Speicher wird Dark als Standard verwendet.
}

applyDashboardTheme(initialTheme);

if (themeSelect) {
    themeSelect.addEventListener("change", () => {
        applyDashboardTheme(themeSelect.value, true);
    });
}



const loginPanel = document.getElementById("loginPanel");
const dashboardPanel = document.getElementById("dashboardPanel");
const loginForm = document.getElementById("loginForm");
const loginButton = document.getElementById("loginButton");
const loginMessage = document.getElementById("loginMessage");
const passwordInput = document.getElementById("password");
const deviceList = document.getElementById("deviceList");
const locationDeviceSelect = document.getElementById("locationDeviceSelect");
const refreshLocationButton = document.getElementById("refreshLocationButton");
const deleteLocationButton = document.getElementById("deleteLocationButton");
const locationMessage = document.getElementById("locationMessage");
const locationDetails = document.getElementById("locationDetails");
const locationLatitude = document.getElementById("locationLatitude");
const locationLongitude = document.getElementById("locationLongitude");
const locationAccuracy = document.getElementById("locationAccuracy");
const locationCapturedAt = document.getElementById("locationCapturedAt");
const locationMap = document.getElementById("locationMap");
const locationMapLink = document.getElementById("locationMapLink");
const connectionText = document.getElementById("connectionText");
const refreshSystemButton = document.getElementById("refreshSystemButton");
const systemOverviewMessage = document.getElementById("systemOverviewMessage");


let sessionToken = null;
let sessionTimer = null;
let systemRefreshTimer = null;
let systemOverviewLoading = false;

function stopSystemAutoRefresh() {
    if (systemRefreshTimer !== null) {
        clearTimeout(systemRefreshTimer);
        systemRefreshTimer = null;
    }
}

function scheduleSystemAutoRefresh() {
    stopSystemAutoRefresh();

    if (!sessionToken || document.hidden) return;

    systemRefreshTimer = setTimeout(async () => {
        systemRefreshTimer = null;

        if (!sessionToken || document.hidden) return;

        await loadSystemOverview();
        scheduleSystemAutoRefresh();
    }, 30000);
}

function startSystemAutoRefresh() {
    stopSystemAutoRefresh();

    if (sessionToken && !document.hidden) {
        scheduleSystemAutoRefresh();
    }
}

document.addEventListener("visibilitychange", () => {
    if (document.hidden) {
        stopSystemAutoRefresh();
    } else {
        startSystemAutoRefresh();
        if (sessionToken) loadSystemOverview();
    }
});

async function api(path, options = {}) {
    const headers = {
        "Accept": "application/json",
        ...(options.headers || {})
    };

    if (sessionToken) {
        headers.Authorization = `Bearer ${sessionToken}`;
    }

    const response = await fetch(API + path, {
        ...options,
        headers
    });

    const data = await response.json().catch(() => ({}));

    if (response.status === 401 && path !== "/admin/login") {
        logout("Deine Admin-Sitzung ist abgelaufen.");
        throw new Error("Admin-Sitzung abgelaufen.");
    }

    if (!response.ok) {
        throw new Error(data.detail || `HTTP ${response.status}`);
    }

    return data;
}

function showDashboard() {
    loginPanel.hidden = true;
    dashboardPanel.hidden = false;
    connectionText.textContent = "Admin verbunden";
    document.querySelector(".dot").style.background = "#55d99b";
}

function showLogin() {
    dashboardPanel.hidden = true;
    loginPanel.hidden = false;
    connectionText.textContent = "Nicht angemeldet";
    document.querySelector(".dot").style.background = "#e0a33c";
}

async function logout(message = "") {
    const token = sessionToken;

    sessionToken = null;
    clearTimeout(sessionTimer);
    stopSystemAutoRefresh();
    showLogin();
    loginMessage.textContent = message;
    passwordInput.value = "";

    if (token) {
        try {
            await fetch(API + "/admin/logout", {
                method: "POST",
                headers: {
                    "Accept": "application/json",
                    "Authorization": `Bearer ${token}`
                }
            });
        } catch (error) {
            console.warn("Server-Logout nicht erreichbar:", error);
        }
    }
}

loginForm.addEventListener("submit", async (event) => {
    event.preventDefault();

    loginButton.disabled = true;
    loginMessage.textContent = "Anmeldung wird geprüft …";

    try {
        const result = await api("/admin/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ password: passwordInput.value })
        });

        sessionToken = result.access_token;
        passwordInput.value = "";

        sessionTimer = setTimeout(
            () => logout("Sitzung nach 30 Minuten beendet."),
            result.expires_in * 1000
        );

        loginMessage.textContent = "";
        showDashboard();
        startSystemAutoRefresh();
        await loadDevices();
        await loadFiles();
        await loadActivity();
        await loadSystemOverview();
    } catch (error) {
        loginMessage.textContent = error.message;
    } finally {
        loginButton.disabled = false;
    }
});

function formatSystemUptime(seconds) {
    if (!Number.isFinite(seconds) || seconds < 0) return "Nicht verfügbar";

    const total = Math.floor(seconds);
    const days = Math.floor(total / 86400);
    const hours = Math.floor((total % 86400) / 3600);
    const minutes = Math.floor((total % 3600) / 60);

    return `${days} Tage · ${hours} Std. · ${minutes} Min.`;
}

function formatSystemDate(value) {
    if (!value) return "Keine Aktivität erfasst";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "Zeitstempel ungültig";
    return date.toLocaleString("de-DE");
}

async function loadSystemOverview() {
    if (!sessionToken || systemOverviewLoading) return;

    systemOverviewLoading = true;
    refreshSystemButton.disabled = true;
    systemOverviewMessage.textContent = "Systemdaten werden geladen …";

    try {
        const requestStartedAt = performance.now();
        const result = await api("/admin/system/overview");
        const responseTimeMs = Math.round(
            performance.now() - requestStartedAt
        );

        if (
            !result.success ||
            !result.server ||
            !result.devices ||
            !result.files ||
            !result.storage ||
            !result.database
        ) {
            throw new Error("Ungültige Serverantwort.");
        }

        document.getElementById("systemBackendStatus").textContent =
            result.server.status === "online" ? "Online" : "Nicht verfügbar";
        document.getElementById("systemBackendVersion").textContent =
            `Version ${result.server.version ?? "unbekannt"}`;
        document.getElementById("systemUptime").textContent =
            formatSystemUptime(result.server.uptime_seconds);

        const databaseLabels = {
            online: "Online",
            warning: "Warnung",
            unavailable: "Nicht verfügbar"
        };

        document.getElementById("systemDatabaseStatus").textContent =
            databaseLabels[result.database.status] ?? "Unbekannt";

        document.getElementById("systemApiResponseTime").textContent =
            `${responseTimeMs} ms`;

        document.getElementById("systemDeviceTotal").textContent =
            Number.isFinite(result.devices.total) ? result.devices.total : "–";
        document.getElementById("systemDeviceBreakdown").textContent =
            `${result.devices.active ?? "–"} aktiv · ${result.devices.revoked ?? "–"} widerrufen`;

        document.getElementById("systemFileTotal").textContent =
            Number.isFinite(result.files.total) ? result.files.total : "–";
        document.getElementById("systemFileSize").textContent =
            `Gesamtgröße: ${formatFileSize(result.files.total_bytes)}`;

        document.getElementById("systemStorageUsed").textContent =
            formatFileSize(result.storage.used_bytes);
        document.getElementById("systemStorageTotal").textContent =
            `Gesamt: ${formatFileSize(result.storage.total_bytes)}`;
        document.getElementById("systemStorageFree").textContent =
            formatFileSize(result.storage.free_bytes);

        const storageTotal = result.storage.total_bytes;
        const storageUsed = result.storage.used_bytes;
        const storageValid =
            Number.isFinite(storageTotal) &&
            Number.isFinite(storageUsed) &&
            storageTotal > 0 &&
            storageUsed >= 0;

        const storagePercent = storageValid
            ? Math.min(100, Math.max(0, Math.round(
                storageUsed / storageTotal * 100
            )))
            : null;

        const progress = document.getElementById("systemStorageProgress");
        const progressFill = document.getElementById("systemStorageProgressFill");

        document.getElementById("systemStoragePercent").textContent =
            storageValid ? `${storagePercent}%` : "–";

        document.getElementById("systemStorageProgressText").textContent =
            storageValid
                ? `${formatFileSize(storageUsed)} von ${formatFileSize(storageTotal)} belegt`
                : "Speicherauslastung nicht verfügbar";

        progress.setAttribute(
            "aria-valuenow",
            storageValid ? String(storagePercent) : "0"
        );
        progress.setAttribute(
            "aria-valuetext",
            storageValid ? `${storagePercent}% belegt` : "Nicht verfügbar"
        );
        progressFill.style.width =
            storageValid ? `${storagePercent}%` : "0%";

        document.getElementById("systemLatestActivity").textContent =
            formatSystemDate(result.latest_activity);

        systemOverviewMessage.textContent =
            `Zuletzt aktualisiert: ${new Date().toLocaleTimeString("de-DE")}`;
    } catch (error) {
        systemOverviewMessage.textContent =
            "Systemübersicht konnte nicht geladen werden: " + error.message;
    } finally {
        systemOverviewLoading = false;
        refreshSystemButton.disabled = false;
    }
}

async function loadDevices() {
    deviceList.innerHTML = '<div class="empty">Geräte werden geladen …</div>';

    try {
        const result = await api("/admin/devices");
        const devices = result.devices;
        updateLocationDeviceOptions(devices);

        document.getElementById("totalDevices").textContent = devices.length;
        document.getElementById("activeDevices").textContent =
            devices.filter(device => !device.revoked).length;
        document.getElementById("revokedDevices").textContent =
            devices.filter(device => device.revoked).length;

        deviceList.replaceChildren();

        if (devices.length === 0) {
            deviceList.innerHTML = '<div class="empty">Keine Geräte registriert.</div>';
        }

        for (const device of devices) {
            const row = document.createElement("article");
            row.className = "device";

            const info = document.createElement("div");
            const name = document.createElement("div");
            name.className = "device-name";
            name.textContent = device.device_name;

            const meta = document.createElement("div");
            meta.className = "device-meta";
            meta.textContent = `Geräte-ID ${device.device_id} · Registriert: ${device.created_at}`;

            const status = document.createElement("div");
            status.className = device.revoked ? "status revoked" : "status";
            status.textContent = device.revoked ? "Zugang widerrufen" : "Aktiv";

            info.append(name, meta, status);
            row.append(info);

            if (!device.revoked) {
                const button = document.createElement("button");
                button.className = "revoke-button";
                button.textContent = "Widerrufen";
                button.addEventListener("click", () => revokeDevice(device.device_id, device.device_name));
                row.append(button);
            }

            deviceList.append(row);
        }

        document.getElementById("lastUpdated").textContent =
            "Aktualisiert: " + new Date().toLocaleTimeString("de-DE");
    } catch (error) {
        deviceList.textContent = error.message;
    }
}

function clearLocationDisplay(message) {
    locationDetails.hidden = true;
    locationMap.hidden = true;
    locationMap.removeAttribute("src");
    locationMapLink.href = "#";
    deleteLocationButton.disabled = true;
    locationMessage.textContent = message;
}

function updateLocationDeviceOptions(devices) {
    const previousValue = locationDeviceSelect.value;
    const activeDevices = devices.filter(device => !device.revoked);

    locationDeviceSelect.replaceChildren();

    const placeholder = document.createElement("option");
    placeholder.value = "";
    placeholder.textContent = "Bitte Gerät auswählen";
    locationDeviceSelect.append(placeholder);

    for (const device of activeDevices) {
        const option = document.createElement("option");
        option.value = String(device.device_id);
        option.textContent =
            `${device.device_name} (ID ${device.device_id})`;
        locationDeviceSelect.append(option);
    }

    const stillAvailable = activeDevices.some(
        device => String(device.device_id) === previousValue
    );

    locationDeviceSelect.value = stillAvailable ? previousValue : "";

    refreshLocationButton.disabled = !locationDeviceSelect.value;
    deleteLocationButton.disabled = true;

    if (!stillAvailable) {
        clearLocationDisplay(
            activeDevices.length
                ? "Bitte ein aktives Gerät auswählen."
                : "Keine aktiven Geräte vorhanden."
        );
    }
}

async function loadSelectedLocation() {
    const deviceId = locationDeviceSelect.value;

    if (!deviceId) {
        clearLocationDisplay("Bitte zuerst ein Gerät auswählen.");
        return;
    }

    refreshLocationButton.disabled = true;
    deleteLocationButton.disabled = true;
    locationMessage.textContent = "Standort wird geladen …";
    locationDetails.hidden = true;
    locationMap.hidden = true;

    try {
        const result = await api(
            `/admin/devices/${encodeURIComponent(deviceId)}/location`
        );

        const latitude = Number(result.latitude);
        const longitude = Number(result.longitude);
        const accuracy = Number(result.accuracy_m);

        if (
            !Number.isFinite(latitude) ||
            !Number.isFinite(longitude) ||
            !Number.isFinite(accuracy) ||
            latitude < -90 || latitude > 90 ||
            longitude < -180 || longitude > 180
        ) {
            throw new Error("Der Server hat ungültige Standortdaten geliefert.");
        }

        locationLatitude.textContent = latitude.toFixed(6) + "°";
        locationLongitude.textContent = longitude.toFixed(6) + "°";
        locationAccuracy.textContent = accuracy.toFixed(1) + " m";

        const capturedDate = new Date(result.captured_at);
        locationCapturedAt.textContent =
            Number.isNaN(capturedDate.getTime())
                ? result.captured_at
                : capturedDate.toLocaleString("de-DE");

        const padding = 0.01;
        const west = Math.max(-180, longitude - padding);
        const east = Math.min(180, longitude + padding);
        const south = Math.max(-90, latitude - padding);
        const north = Math.min(90, latitude + padding);

        const bounds = [west, south, east, north].join(",");

        locationMap.src =
            "https://www.openstreetmap.org/export/embed.html" +
            `?bbox=${bounds}` +
            `&layer=mapnik&marker=${latitude},${longitude}`;

        locationMapLink.href =
            "https://www.openstreetmap.org/" +
            `?mlat=${latitude}&mlon=${longitude}` +
            `#map=16/${latitude}/${longitude}`;

        locationDetails.hidden = false;
        locationMap.hidden = false;
        deleteLocationButton.disabled = false;

        locationMessage.textContent =
            `Standort von ${result.device_name} erfolgreich geladen.`;
    } catch (error) {
        clearLocationDisplay(error.message);
    } finally {
        refreshLocationButton.disabled = !locationDeviceSelect.value;
    }
}

async function deleteSelectedLocation() {
    const deviceId = locationDeviceSelect.value;

    if (!deviceId) return;

    const deviceName =
        locationDeviceSelect.selectedOptions[0]?.textContent || deviceId;

    if (!window.confirm(
        `Soll der gespeicherte Standort von "${deviceName}" wirklich gelöscht werden?`
    )) {
        return;
    }

    deleteLocationButton.disabled = true;

    try {
        const result = await api(
            `/admin/devices/${encodeURIComponent(deviceId)}/location`,
            { method: "DELETE" }
        );

        clearLocationDisplay(
            result.deleted
                ? "Der gespeicherte Standort wurde gelöscht."
                : "Es war kein gespeicherter Standort mehr vorhanden."
        );
    } catch (error) {
        locationMessage.textContent =
            "Löschen fehlgeschlagen: " + error.message;
        deleteLocationButton.disabled = false;
    }
}

locationDeviceSelect.addEventListener("change", () => {
    refreshLocationButton.disabled = !locationDeviceSelect.value;
    clearLocationDisplay(
        locationDeviceSelect.value
            ? "Gerät ausgewählt. Standort kann manuell geladen werden."
            : "Bitte ein Gerät auswählen."
    );
});

refreshLocationButton.addEventListener(
    "click",
    loadSelectedLocation
);

deleteLocationButton.addEventListener(
    "click",
    deleteSelectedLocation
);

async function revokeDevice(id, name) {
    const confirmed = window.confirm(
        `Soll der Zugang von "${name}" (ID ${id}) wirklich widerrufen werden?\n\nDas Gerät verliert danach seinen Serverzugang.`
    );

    if (!confirmed) return;

    try {
        await api(`/admin/devices/${id}/revoke`, { method: "POST" });
        await loadDevices();
    } catch (error) {
        window.alert("Widerruf fehlgeschlagen: " + error.message);
    }
}


const createPairingButton = document.getElementById("createPairingButton");
const pairingMessage = document.getElementById("pairingMessage");
const pairingResult = document.getElementById("pairingResult");
const pairingCodeElement = document.getElementById("pairingCode");
const pairingExpiry = document.getElementById("pairingExpiry");
const copyPairingButton = document.getElementById("copyPairingButton");

async function createPairingCode() {
    createPairingButton.disabled = true;
    pairingResult.hidden = true;
    pairingMessage.textContent = "Pairing-Code wird erzeugt ...";

    try {
        const result = await api("/admin/pairing-codes", {
            method: "POST"
        });

        pairingCodeElement.textContent = result.code;
        pairingExpiry.textContent =
            "Gültig bis: " +
            new Date(result.expires_at).toLocaleString("de-DE");

        pairingResult.hidden = false;
        pairingMessage.textContent =
            "Code erfolgreich erstellt. Bitte nur an dein eigenes Gerät weitergeben.";
    } catch (error) {
        pairingMessage.textContent =
            "Pairing-Code konnte nicht erstellt werden: " + error.message;
    } finally {
        createPairingButton.disabled = false;
    }
}

async function copyPairingCode() {
    const code = pairingCodeElement.textContent;

    if (!code) return;

    try {
        await navigator.clipboard.writeText(code);
        pairingMessage.textContent = "Pairing-Code wurde kopiert.";
    } catch {
        pairingMessage.textContent =
            "Kopieren nicht möglich. Bitte den Code manuell markieren.";
    }
}

createPairingButton.addEventListener("click", createPairingCode);
copyPairingButton.addEventListener("click", copyPairingCode);

document.getElementById("refreshButton").addEventListener("click", loadDevices);
document.getElementById("logoutButton").addEventListener("click", () => logout("Du wurdest abgemeldet."));

showLogin();



// ============================================================
// NEXUS CONNECT – ADMIN-DATEIVERWALTUNG
// ============================================================

const fileList = document.getElementById("fileList");
const fileMessage = document.getElementById("fileMessage");
const totalFiles = document.getElementById("totalFiles");
const totalFileSize = document.getElementById("totalFileSize");
const refreshFilesButton = document.getElementById("refreshFilesButton");
const adminFileInput = document.getElementById("adminFileInput");
const adminUploadButton = document.getElementById("adminUploadButton");

async function uploadAdminFile() {
    if (!sessionToken) return;

    const file = adminFileInput.files?.[0];

    if (!file) {
        fileMessage.textContent = "Bitte zuerst eine Datei auswählen.";
        return;
    }

    if (file.size === 0) {
        fileMessage.textContent = "Leere Dateien sind nicht erlaubt.";
        return;
    }

    if (file.size > 100 * 1024 * 1024) {
        fileMessage.textContent = "Die Datei überschreitet die Grenze von 100 MB.";
        return;
    }

    const formData = new FormData();
    formData.append("file", file);

    adminUploadButton.disabled = true;
    refreshFilesButton.disabled = true;
    fileMessage.textContent = `Upload läuft: ${file.name}`;

    try {
        const result = await api("/admin/files/upload", {
            method: "POST",
            body: formData
        });

        if (!result.success) {
            throw new Error("Der Server hat den Upload nicht bestätigt.");
        }

        adminFileInput.value = "";
        fileMessage.textContent =
            `Upload erfolgreich: ${result.filename} (${formatFileSize(result.size_bytes)})`;

        await loadFiles();
        await loadActivity();

    } catch (error) {
        fileMessage.textContent = "Upload fehlgeschlagen: " + error.message;
    } finally {
        adminUploadButton.disabled = false;
        refreshFilesButton.disabled = false;
    }
}

adminUploadButton.addEventListener("click", uploadAdminFile);

function formatFileSize(bytes) {
    if (!Number.isFinite(bytes) || bytes < 0) return "Unbekannt";
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    if (bytes < 1024 * 1024 * 1024) {
        return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
    }
    return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}


async function previewVideo(file) {
    if (!sessionToken) return;

    const dialog = document.createElement("dialog");
    dialog.className = "video-preview-dialog";

    const heading = document.createElement("h3");
    heading.textContent = file.filename || "Video-Vorschau";

    const closeButton = document.createElement("button");
    closeButton.type = "button";
    closeButton.className = "video-preview-close";
    closeButton.textContent = "Schließen";

    const video = document.createElement("video");
    video.className = "video-preview-player";
    video.controls = true;
    video.playsInline = true;
    video.preload = "metadata";

    const message = document.createElement("p");
    message.className = "video-preview-message";
    message.textContent = "Streaming wird vorbereitet …";

    const header = document.createElement("div");
    header.className = "video-preview-header";
    header.append(heading, closeButton);

    dialog.append(header, video, message);
    document.body.append(dialog);

    let closed = false;

    function closePreview() {
        if (closed) return;
        closed = true;

        video.pause();
        video.removeAttribute("src");
        video.load();

        dialog.close();
        dialog.remove();
    }

    closeButton.addEventListener("click", closePreview);

    dialog.addEventListener("click", (event) => {
        if (event.target === dialog) closePreview();
    });

    dialog.addEventListener("cancel", closePreview);

    video.addEventListener("loadedmetadata", () => {
        if (!closed) message.textContent = "Video bereit.";
    });

    video.addEventListener("error", () => {
        if (!closed) {
            message.textContent =
                "Videostream konnte nicht geladen werden. " +
                "Das Streaming-Ticket könnte abgelaufen sein.";
        }
    });

    dialog.showModal();

    try {
        const fileId = encodeURIComponent(file.file_id);
        const expectedPath = `/admin/files/${fileId}/stream`;

        const response = await fetch(
            `${API}/admin/files/${fileId}/stream-ticket`,
            {
                method: "POST",
                credentials: "same-origin",
                cache: "no-store",
                headers: {
                    "Accept": "application/json",
                    "Authorization": `Bearer ${sessionToken}`
                }
            }
        );

        if (closed) return;

        if (response.status === 401) {
            closePreview();
            logout("Deine Admin-Sitzung ist abgelaufen.");
            return;
        }

        if (!response.ok) {
            throw new Error(`Ticket-Anforderung: HTTP ${response.status}`);
        }

        const result = await response.json();

        if (
            !result.success ||
            result.stream_url !== expectedPath
        ) {
            throw new Error("Ungültige Streaming-Antwort.");
        }

        if (closed) return;

        video.src = `${API}${result.stream_url}`;
        message.textContent = "Video wird geladen …";

    } catch (error) {
        if (!closed) {
            message.textContent =
                "Video konnte nicht gestartet werden: " + error.message;
        }
    }
}

function createFileElement(file) {
    const row = document.createElement("article");
    row.className = "file-row";

    const info = document.createElement("div");
    info.className = "file-info";

    const name = document.createElement("div");
    name.className = "file-name";
    name.textContent = file.filename || "Unbenannte Datei";

    const meta = document.createElement("div");
    meta.className = "file-meta";
    const uploadSource = file.uploaded_by === "admin"
        ? "Dashboard-Administrator"
        : (file.device_name || "Unbekanntes Gerät");

    meta.textContent =
        `${uploadSource} · ` +
        `${file.content_type || "Unbekannter Typ"} · ` +
        `${formatFileSize(file.size_bytes)} · ` +
        `${file.created_at || "Datum unbekannt"}`;

    info.append(name, meta);

    const actions = document.createElement("div");
    actions.className = "file-actions";

    const isVideo = [
        "video/mp4",
        "video/quicktime",
        "video/webm"
    ].includes((file.content_type || "").toLowerCase());

    if (isVideo) {
        const previewButton = document.createElement("button");
        previewButton.type = "button";
        previewButton.className = "file-preview";
        previewButton.textContent = "Vorschau";
        previewButton.addEventListener("click", () => previewVideo(file));
        actions.append(previewButton);
    }

    const downloadButton = document.createElement("button");
    downloadButton.type = "button";
    downloadButton.className = "file-download";
    downloadButton.textContent = "Download";
    downloadButton.addEventListener("click", () => downloadFile(file));

    const deleteButton = document.createElement("button");
    deleteButton.type = "button";
    deleteButton.className = "file-delete";
    deleteButton.textContent = "Löschen";
    deleteButton.addEventListener("click", () => deleteFile(file));

    actions.append(downloadButton, deleteButton);
    row.append(info, actions);

    return row;
}

async function loadFiles() {
    if (!sessionToken) return;

    refreshFilesButton.disabled = true;
    fileMessage.textContent = "Dateien werden geladen …";
    fileList.replaceChildren();

    try {
        const result = await api("/admin/files");

        if (!Array.isArray(result.files)) {
            throw new Error("Ungültige Serverantwort.");
        }

        totalFiles.textContent = result.files.length;

        const totalBytes = result.files.reduce(
            (sum, file) => sum + (
                Number.isFinite(Number(file.size_bytes))
                    ? Number(file.size_bytes)
                    : 0
            ),
            0
        );

        totalFileSize.textContent =
            `Speicherplatz: ${formatFileSize(totalBytes)}`;

        if (result.files.length === 0) {
            const empty = document.createElement("div");
            empty.className = "empty";
            empty.textContent = "Keine Dateien gespeichert.";
            fileList.append(empty);
        } else {
            for (const file of result.files) {
                fileList.append(createFileElement(file));
            }
        }

        fileMessage.textContent =
            `Dateiliste aktualisiert: ${new Date().toLocaleTimeString("de-DE")}`;
    } catch (error) {
        fileMessage.textContent =
            "Dateien konnten nicht geladen werden: " + error.message;
    } finally {
        refreshFilesButton.disabled = false;
    }
}

async function downloadFile(file) {
    if (!sessionToken) return;

    try {
        const response = await fetch(
            `${API}/admin/files/${encodeURIComponent(file.file_id)}/download`,
            {
                method: "GET",
                headers: {
                    "Accept": "application/octet-stream",
                    "Authorization": `Bearer ${sessionToken}`
                }
            }
        );

        if (response.status === 401) {
            logout("Deine Admin-Sitzung ist abgelaufen.");
            return;
        }

        if (!response.ok) {
            let message = `HTTP ${response.status}`;
            try {
                const data = await response.json();
                message = data.detail || message;
            } catch {}
            throw new Error(message);
        }

        const blob = await response.blob();
        const objectUrl = URL.createObjectURL(blob);
        const link = document.createElement("a");

        link.href = objectUrl;
        link.download = file.filename || `nexus-datei-${file.file_id}`;
        document.body.append(link);
        link.click();
        link.remove();

        setTimeout(() => URL.revokeObjectURL(objectUrl), 60000);

        fileMessage.textContent =
            `Download gestartet: ${file.filename}`;
    } catch (error) {
        fileMessage.textContent =
            "Download fehlgeschlagen: " + error.message;
    }
}

async function deleteFile(file) {
    if (!sessionToken) return;

    const confirmed = window.confirm(
        `Möchtest du diese Datei wirklich endgültig löschen?\n\n` +
        `Datei: ${file.filename}\n` +
        `Gerät: ${file.device_name || "Unbekannt"}\n\n` +
        "Diese Aktion kann nicht rückgängig gemacht werden."
    );

    if (!confirmed) return;

    try {
        await api(`/admin/files/${encodeURIComponent(file.file_id)}`, {
            method: "DELETE"
        });

        fileMessage.textContent =
            `Datei gelöscht: ${file.filename}`;

        await loadFiles();
    } catch (error) {
        fileMessage.textContent =
            "Löschen fehlgeschlagen: " + error.message;
    }
}

refreshFilesButton.addEventListener("click", loadFiles);

// ============================================================
// NEXUS CONNECT – AKTIVITÄTENPROTOKOLL
// ============================================================

const activityList = document.getElementById("activityList");
const activityMessage = document.getElementById("activityMessage");
const activityCount = document.getElementById("activityCount");
const refreshActivityButton =
    document.getElementById("refreshActivityButton");

const activityLabels = {
    pairing_code_created: "Pairing-Code erstellt",
    device_paired: "Gerät gekoppelt",
    device_revoked: "Gerätezugang widerrufen",
    file_uploaded: "Datei hochgeladen",
    file_download_requested: "Datei-Download angefordert",
    video_preview_requested: "Videovorschau angefordert",
    file_deleted: "Datei gelöscht"
};

function formatActivityDate(value) {
    if (typeof value !== "string") return "Zeitpunkt unbekannt";

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "Zeitpunkt unbekannt";
    }

    return date.toLocaleString("de-DE");
}

function parseActivityDetails(value) {
    if (typeof value !== "string" || !value) return {};

    try {
        const parsed = JSON.parse(value);

        if (
            parsed &&
            typeof parsed === "object" &&
            !Array.isArray(parsed)
        ) {
            return parsed;
        }
    } catch {
        // Ungültige Details werden nicht angezeigt.
    }

    return {};
}

function createActivityElement(activity) {
    const row = document.createElement("article");
    row.className = "activity-entry";

    const heading = document.createElement("div");
    heading.className = "activity-entry-heading";

    const title = document.createElement("strong");
    title.className = "activity-title";
    title.textContent =
        activityLabels[activity.event_type] ||
        activity.event_type ||
        "Unbekanntes Ereignis";

    const date = document.createElement("time");
    date.className = "activity-date";
    date.textContent = formatActivityDate(activity.created_at);

    heading.append(title, date);

    const meta = document.createElement("div");
    meta.className = "activity-meta";

    const actorLabels = {
        admin: "Administrator",
        device: "Gerät",
        system: "System"
    };

    const actor = document.createElement("span");
    actor.textContent =
        actorLabels[activity.actor_type] || "Unbekannter Akteur";

    meta.append(actor);

    if (activity.device_name) {
        const device = document.createElement("span");
        device.textContent = `Gerät: ${activity.device_name}`;
        meta.append(device);
    }

    if (activity.file_name) {
        const file = document.createElement("span");
        file.textContent = `Datei: ${activity.file_name}`;
        meta.append(file);
    }

    if (activity.device_id !== null && activity.device_id !== undefined) {
        const deviceId = document.createElement("span");
        deviceId.textContent = `Geräte-ID: ${activity.device_id}`;
        meta.append(deviceId);
    }

    if (activity.file_id !== null && activity.file_id !== undefined) {
        const fileId = document.createElement("span");
        fileId.textContent = `Datei-ID: ${activity.file_id}`;
        meta.append(fileId);
    }

    row.append(heading, meta);

    const details = parseActivityDetails(activity.details);

    if (
        activity.event_type === "file_uploaded" &&
        Number.isFinite(details.size_bytes) &&
        details.size_bytes >= 0
    ) {
        const size = document.createElement("div");
        size.className = "activity-details";
        size.textContent =
            `Dateigröße: ${formatFileSize(details.size_bytes)}`;
        row.append(size);
    }

    return row;
}

async function loadActivity() {
    if (!sessionToken) return;

    refreshActivityButton.disabled = true;
    activityMessage.textContent = "Aktivitäten werden geladen …";
    activityList.replaceChildren();

    try {
        const result = await api("/admin/activity?limit=50");

        if (
            !result.success ||
            !Array.isArray(result.activities) ||
            !Number.isInteger(result.count)
        ) {
            throw new Error("Ungültige Serverantwort.");
        }

        activityCount.textContent =
            `${result.count} ${result.count === 1 ? "Aktivität" : "Aktivitäten"}`;

        if (result.activities.length === 0) {
            const empty = document.createElement("div");
            empty.className = "empty";
            empty.textContent = "Noch keine Aktivitäten vorhanden.";
            activityList.append(empty);
        } else {
            for (const activity of result.activities) {
                activityList.append(createActivityElement(activity));
            }
        }

        activityMessage.textContent =
            `Protokoll aktualisiert: ${new Date().toLocaleTimeString("de-DE")}`;
    } catch (error) {
        activityCount.textContent = "Protokoll nicht verfügbar";
        activityMessage.textContent =
            "Aktivitäten konnten nicht geladen werden: " + error.message;

        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "Bitte Verbindung und Anmeldung prüfen.";
        activityList.append(empty);
    } finally {
        refreshActivityButton.disabled = false;
    }
}

refreshActivityButton.addEventListener("click", loadActivity);
refreshSystemButton.addEventListener("click", loadSystemOverview);

