package de.nexusconnect.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.core.content.ContextCompat
import java.time.Instant

import android.os.Bundle
import android.os.Build
import android.net.Uri
import android.provider.OpenableColumns
import de.nexusconnect.app.network.NexusApiClient
import de.nexusconnect.app.security.TokenStore
import de.nexusconnect.app.settings.SettingsStore
import androidx.compose.material3.Switch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NexusBackground = Color(0xFF0B1020)
private val NexusCard = Color(0xFF151D30)
private val NexusAccent = Color(0xFF55D6BE)
private val NexusMuted = Color(0xFF9AA8BD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            NexusConnectApp()
        }
    }
}

@Composable
fun NexusConnectApp() {
    val context = LocalContext.current

    var settingsOpen by remember { mutableStateOf(false) }
    var showDeviceInfo by remember {
        mutableStateOf(SettingsStore.showDeviceInfo(context))
    }
    var showConnectionInfo by remember {
        mutableStateOf(SettingsStore.showConnectionInfo(context))
    }
    var showAppInfo by remember {
        mutableStateOf(SettingsStore.showAppInfo(context))
    }

    val colors = darkColorScheme(
        primary = NexusAccent,
        background = NexusBackground,
        surface = NexusCard,
        onPrimary = Color(0xFF071411),
        onBackground = Color.White,
        onSurface = Color.White
    )

    MaterialTheme(colorScheme = colors) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = NexusBackground
        ) {
            if (settingsOpen) {
                SettingsScreen(
                    showDeviceInfo = showDeviceInfo,
                    showConnectionInfo = showConnectionInfo,
                    showAppInfo = showAppInfo,
                    onShowDeviceInfoChange = {
                        showDeviceInfo = it
                        SettingsStore.setShowDeviceInfo(context, it)
                    },
                    onShowConnectionInfoChange = {
                        showConnectionInfo = it
                        SettingsStore.setShowConnectionInfo(context, it)
                    },
                    onShowAppInfoChange = {
                        showAppInfo = it
                        SettingsStore.setShowAppInfo(context, it)
                    },
                    onBack = { settingsOpen = false }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 28.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Header(onSettingsClick = { settingsOpen = true })
                    }

                    if (showConnectionInfo) {
                        item { ConnectionCard() }
                    }

                    item { PairingCard() }

                    item { SectionTitle("GERÄTEFUNKTIONEN") }

                    item { FileUploadCard() }
                    item { FileListCard() }
                    item { LocationCard() }

                    item {
                        FeatureCard(
                            symbol = "🔔",
                            title = "Benachrichtigungen",
                            description = "Freigegebene Benachrichtigungen anzeigen",
                            status = "Systemfreigabe erforderlich"
                        )
                    }

                    if (showDeviceInfo) {
                        item { DeviceInfoCard() }
                    }

                    item {
                        FeatureCard(
                            symbol = "📋",
                            title = "Aktivitätsprotokoll",
                            description = "Nachvollziehbare Aktionen und Übertragungen",
                            status = "Noch nicht implementiert"
                        )
                    }

                    if (showAppInfo) {
                        item { SectionTitle("SYSTEM") }
                        item { Footer() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    showDeviceInfo: Boolean,
    showConnectionInfo: Boolean,
    showAppInfo: Boolean,
    onShowDeviceInfoChange: (Boolean) -> Unit,
    onShowConnectionInfoChange: (Boolean) -> Unit,
    onShowAppInfoChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 28.dp,
            bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "EINSTELLUNGEN",
                    color = NexusAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                )
                Text(
                    text = "NEXUS CONNECT",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onBack) {
                    Text("← Zurück zur Übersicht")
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = NexusCard)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "ANZEIGE",
                        color = NexusAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    SettingsToggleRow(
                        title = "Verbindungsinformationen",
                        description = "Serverstatus und Verbindungstest anzeigen",
                        checked = showConnectionInfo,
                        onCheckedChange = onShowConnectionInfoChange
                    )

                    SettingsToggleRow(
                        title = "Geräteinformationen",
                        description = "Registrierten Gerätenamen und Geräte-ID anzeigen",
                        checked = showDeviceInfo,
                        onCheckedChange = onShowDeviceInfoChange
                    )

                    SettingsToggleRow(
                        title = "App-Informationen",
                        description = "Systembereich und App-Fußzeile anzeigen",
                        checked = showAppInfo,
                        onCheckedChange = onShowAppInfoChange
                    )
                }
            }
        }

        item {
            SettingsInfoCard(
                title = "SERVERVERBINDUNG",
                content = NexusApiClient.configuredServerUrl()?.let { serverUrl ->
                    "$serverUrl\n\nDie Serveradresse wird beim Erstellen der App festgelegt."
                } ?: "Nicht konfiguriert\n\nOhne Serveradresse kann die App keine Verbindung herstellen."
            )
        }

        item {
            SettingsInfoCard(
                title = "DATEIEN",
                content = "Maximale Uploadgröße: 100 MB\nUnterstützte Formate: JPG, JPEG, PNG, WEBP, PDF, TXT, CSV, MP4, MOV und WEBM"
            )
        }

        item {
            SettingsInfoCard(
                title = "DATENSCHUTZ UND STANDORT",
                content = "Der Standort wird nur nach deiner aktiven Anforderung abgerufen. Vor der Übertragung musst du die Freigabe bestätigen. Es gibt keine Hintergrund-Standortabfrage."
            )
        }

        item {
            SettingsInfoCard(
                title = "SPEICHERUNG",
                content = "Deine Anzeigeeinstellungen werden lokal auf diesem Android-Gerät gespeichert. Der Gerätezugangsschlüssel wird weiterhin getrennt und geschützt verwaltet."
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = description,
                color = NexusMuted,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsInfoCard(
    title: String,
    content: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = title,
                color = NexusAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = content,
                color = NexusMuted,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun Header(onSettingsClick: () -> Unit) {
    Column {
        Text(
            text = "NEXUS",
            color = NexusAccent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp
        )

        Text(
            text = "CONNECT",
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Dein persönliches Geräte-Dashboard",
            color = NexusMuted,
            fontSize = 14.sp
        )

        Button(onClick = onSettingsClick) {
            Text("⚙ Einstellungen")
        }
    }
}

@Composable
private fun ConnectionCard() {
    var checking by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var resultText by remember {
        mutableStateOf("Noch kein Verbindungstest durchgeführt.")
    }
    var serverVersion by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(10.dp),
                    shape = RoundedCornerShape(50),
                    color = if (connected) NexusAccent else Color(0xFFFFB454)
                ) {}

                Spacer(modifier = Modifier.size(10.dp))

                Text(
                    text = if (checking) "VERBINDUNG WIRD GEPRÜFT"
                    else if (connected) "SERVER VERBUNDEN"
                    else "NICHT VERBUNDEN",
                    color = if (connected) NexusAccent else Color(0xFFFFB454),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (connected) "NEXUS CORE erreichbar"
                else "Verbindung zum Server",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = resultText,
                color = NexusMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )

            if (serverVersion.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Server-Version: $serverVersion",
                    color = NexusAccent,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    if (!checking) {
                        checking = true
                        connected = false
                        resultText = "Prüfe die sichere Verbindung zum Server ..."

                        scope.launch {
                            try {
                                val health = withContext(Dispatchers.IO) {
                                    NexusApiClient.checkHealth()
                                }

                                connected = health.status == "online"
                                serverVersion = health.version
                                resultText = health.message

                            } catch (error: Exception) {
                                connected = false
                                serverVersion = ""
                                resultText = "Verbindung fehlgeschlagen: ${
                                    error.localizedMessage ?: "Unbekannter Fehler"
                                }"
                            } finally {
                                checking = false
                            }
                        }
                    }
                },
                enabled = !checking,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text("Verbindung wird geprüft")
                } else {
                    Text("Verbindung testen")
                }
            }
        }
    }
}


@Composable
private fun PairingCard() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var pairingCode by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("Mein Android-Gerät") }
    var pairing by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf(false) }
    var hasSavedToken by remember { mutableStateOf(false) }

    var statusText by remember {
        mutableStateOf("Gespeicherte Registrierung wird geprüft ...")
    }

    fun verifySavedToken() {
        if (checking || pairing) return

        checking = true
        statusText = "Anmeldung beim Server wird geprüft ..."

        scope.launch {
            try {
                val authenticated = withContext(Dispatchers.IO) {
                    val token = TokenStore.load(context)
                        ?: throw IllegalStateException(
                            "Kein gespeicherter Zugang gefunden."
                        )

                    val response = NexusApiClient.authenticate(token)
                    response.optBoolean("authenticated")
                }

                if (!authenticated) {
                    throw IllegalStateException(
                        "Server hat die Anmeldung nicht bestätigt."
                    )
                }

                paired = true
                hasSavedToken = true
                statusText = "Gerät erfolgreich angemeldet. " +
                    "Gespeicherter Zugang wurde bestätigt."

            } catch (error: Exception) {
                paired = false
                statusText = "Anmeldung nicht bestätigt: " +
                    (error.localizedMessage ?: "Unbekannter Fehler") +
                    ". Gespeicherte Zugangsdaten bleiben erhalten."
            } finally {
                checking = false
            }
        }
    }

    LaunchedEffect(Unit) {
        verifySavedToken()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "GERÄT KOPPELN",
                color = NexusAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (paired) "Gerät erfolgreich registriert"
                    else "Dieses Android-Gerät freigeben",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = statusText,
                color = if (paired) NexusAccent else NexusMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )

            if (checking || pairing) {
                Spacer(modifier = Modifier.height(12.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp
                )
            }

            if (paired || hasSavedToken) {
                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = { verifySavedToken() },
                    enabled = !checking && !pairing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Verbindung erneut prüfen")
                }
            }

            if (!paired && !hasSavedToken) {
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(60) },
                    label = { Text("Gerätename") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = pairingCode,
                    onValueChange = { pairingCode = it.take(100) },
                    label = { Text("Einmaliger Pairing-Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        if (!pairing && !checking &&
                            pairingCode.isNotBlank() &&
                            deviceName.isNotBlank()
                        ) {
                            pairing = true
                            statusText = "Gerät wird sicher gekoppelt ..."

                            val submittedCode = pairingCode.trim()
                            val submittedName = deviceName.trim()

                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        val pairedDevice =
                                            NexusApiClient.pairDevice(
                                                submittedCode,
                                                submittedName
                                            )

                                        TokenStore.save(
                                            context,
                                            pairedDevice.token
                                        )

                                        val auth =
                                            NexusApiClient.authenticate(
                                                pairedDevice.token
                                            )

                                        if (!auth.optBoolean("authenticated")) {
                                            throw IllegalStateException(
                                                "Anmeldung konnte nicht bestätigt werden."
                                            )
                                        }

                                        pairedDevice
                                    }

                                    paired = true
                                    hasSavedToken = true
                                    pairingCode = ""
                                    statusText =
                                        "Angemeldet als ${result.deviceName}. " +
                                        "Geräte-ID: ${result.deviceId}. " +
                                        "Zugangsdaten sind verschlüsselt gespeichert."

                                } catch (error: Exception) {
                                    statusText =
                                        "Kopplung fehlgeschlagen: " +
                                        (error.localizedMessage
                                            ?: "Unbekannter Fehler") +
                                        ". Falls der Server den Code bereits verbraucht hat, " +
                                        "bitte nicht denselben Code erneut verwenden."
                                } finally {
                                    pairing = false
                                }
                            }
                        }
                    },
                    enabled = !pairing && !checking &&
                        pairingCode.isNotBlank() &&
                        deviceName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (pairing) "Kopplung läuft ..."
                        else "Gerät jetzt koppeln"
                    )
                }
            }
        }
    }
}


@Composable
private fun FileUploadCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var selectedMime by remember { mutableStateOf("application/octet-stream") }
    var uploading by remember { mutableStateOf(false) }
    var statusText by remember {
        mutableStateOf("Wähle eine Datei aus, die du übertragen möchtest.")
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri

            selectedName = context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "ausgewaehlte_datei"

            selectedMime = context.contentResolver.getType(uri)
                ?: "application/octet-stream"

            statusText = "Datei ausgewählt. Du kannst den Upload starten."
        }
    }


    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mimeType = context.contentResolver.getType(uri)
                ?: "application/octet-stream"

            if (mimeType !in setOf(
                    "image/jpeg",
                    "image/png",
                    "image/webp"
                )
            ) {
                selectedUri = null
                selectedName = ""
                statusText =
                    "Dieses Bildformat wird noch nicht unterstützt. " +
                    "Bitte JPEG, PNG oder WEBP auswählen."
            } else {
                selectedUri = uri
                selectedName = context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "ausgewaehltes_foto"

                selectedMime = mimeType
                statusText =
                    "Foto ausgewählt. Du kannst den Upload starten."
            }
        }
    }


    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mimeType = context.contentResolver.getType(uri)
                ?: "application/octet-stream"

            val extension = when (mimeType) {
                "video/mp4" -> "mp4"
                "video/quicktime" -> "mov"
                "video/webm" -> "webm"
                else -> null
            }

            if (extension == null) {
                selectedUri = null
                selectedName = ""
                statusText =
                    "Nicht unterstütztes Videoformat. " +
                    "Erlaubt sind MP4, MOV und WEBM."
            } else {
                val originalName = context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "ausgewaehltes_video"

                val baseName = originalName.substringBeforeLast(
                    '.',
                    originalName
                ).ifBlank { "video" }

                val normalizedName =
                    if (originalName.substringAfterLast('.', "")
                            .equals(extension, ignoreCase = true)
                    ) originalName else "$baseName.$extension"

                selectedUri = uri
                selectedName = normalizedName
                selectedMime = mimeType
                statusText =
                    "Video ausgewählt. Du kannst den Upload starten."
            }
        }
    }


    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "DATEIEN & FOTOS",
                color = NexusAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Dateiübertragung",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Du wählst jede Datei selbst aus. Maximal 100 MB.",
                color = NexusMuted,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                enabled = !uploading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Foto auswählen")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    videoPicker.launch(
                        arrayOf(
                            "video/mp4",
                            "video/quicktime",
                            "video/webm"
                        )
                    )
                },
                enabled = !uploading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Video auswählen")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    picker.launch(
                        arrayOf(
                            "application/pdf",
                            "text/plain",
                            "text/csv",
                            "image/jpeg",
                            "image/png",
                            "image/webp"
                        )
                    )
                },
                enabled = !uploading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Datei auswählen")
            }

            if (selectedUri != null) {
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Ausgewählt: $selectedName",
                    color = Color.White,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        val filename = selectedName
                        val mimeType = selectedMime

                        uploading = true
                        statusText = "Datei wird übertragen ..."

                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    val token = TokenStore.load(context)
                                        ?: throw IllegalStateException(
                                            "Kein gespeicherter Gerätezugang. Bitte zuerst koppeln."
                                        )

                                    val input = context.contentResolver
                                        .openInputStream(uri)
                                        ?: throw IllegalStateException(
                                            "Datei konnte nicht geöffnet werden."
                                        )

                                    NexusApiClient.uploadFile(
                                        token = token,
                                        filename = filename,
                                        mimeType = mimeType,
                                        inputStream = input
                                    )
                                }

                                val sizeKb = (result.sizeBytes + 1023) / 1024

                                statusText =
                                    "Upload erfolgreich: ${result.filename} " +
                                    "(${sizeKb} KB). Server-Datei-ID: ${result.fileId}"

                                selectedUri = null
                                selectedName = ""
                            } catch (error: Exception) {
                                statusText = "Upload fehlgeschlagen: " +
                                    (error.localizedMessage ?: "Unbekannter Fehler")
                            } finally {
                                uploading = false
                            }
                        }
                    },
                    enabled = !uploading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uploading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.size(10.dp))
                        Text("Upload läuft ...")
                    } else {
                        Text("Ausgewählte Datei hochladen")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = statusText,
                color = NexusMuted,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Erlaubt: PDF, TXT, CSV, JPG, PNG und WEBP",
                color = NexusMuted,
                fontSize = 11.sp
            )
        }
    }
}


@Composable
private fun FileListCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var files by remember {
        mutableStateOf<List<NexusApiClient.RemoteFile>>(emptyList())
    }
    var loading by remember { mutableStateOf(false) }
    var downloadingId by remember { mutableStateOf<Int?>(null) }
    var pendingDownload by remember {
        mutableStateOf<NexusApiClient.RemoteFile?>(null)
    }
    var statusText by remember {
        mutableStateOf("Dateiliste wird geladen.")
    }

    val downloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val selectedFile = pendingDownload

        if (uri != null && selectedFile != null) {
            scope.launch {
                downloadingId = selectedFile.fileId
                statusText = "Download läuft: ${selectedFile.filename}"

                try {
                    val bytes = withContext(Dispatchers.IO) {
                        val token = TokenStore.load(context)
                            ?: throw IllegalStateException(
                                "Bitte zuerst das Gerät koppeln."
                            )

                        val output = context.contentResolver
                            .openOutputStream(uri)
                            ?: throw IllegalStateException(
                                "Speicherziel konnte nicht geöffnet werden."
                            )

                        NexusApiClient.downloadFile(
                            token,
                            selectedFile.fileId,
                            output
                        )
                    }

                    statusText =
                        "Download abgeschlossen: $bytes Bytes"
                } catch (error: Exception) {
                    statusText = error.localizedMessage
                        ?: "Download fehlgeschlagen."
                } finally {
                    downloadingId = null
                    pendingDownload = null
                }
            }
        } else {
            pendingDownload = null
        }
    }

    suspend fun loadFiles() {
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                val token = TokenStore.load(context)
                    ?: throw IllegalStateException(
                        "Bitte zuerst das Gerät koppeln."
                    )
                NexusApiClient.getFiles(token)
            }
            files = result
            statusText = "${result.size} Datei(en) auf dem Server gefunden."
        } catch (error: Exception) {
            statusText = error.localizedMessage
                ?: "Dateiliste konnte nicht geladen werden."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        loadFiles()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "MEINE SERVER-DATEIEN",
                color = NexusAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = { scope.launch { loadFiles() } },
                enabled = !loading && downloadingId == null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (loading) "Lade Dateien ..." else "Dateiliste aktualisieren")
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = statusText,
                color = NexusMuted,
                fontSize = 12.sp
            )

            files.forEach { file ->
                Spacer(modifier = Modifier.height(12.dp))

                Column {
                    Text(
                        text = file.filename,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${file.sizeBytes} Bytes · ${file.contentType}",
                        color = NexusMuted,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Upload: ${file.createdAt}",
                        color = NexusMuted,
                        fontSize = 11.sp
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = {
                            pendingDownload = file
                            downloadLauncher.launch(file.filename)
                        },
                        enabled = downloadingId == null && !loading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (downloadingId == file.fileId)
                                "Download läuft ..."
                            else
                                "Datei herunterladen"
                        )
                    }
                }
            }
        }
    }
}
@Composable
private fun DeviceInfoCard() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(false) }
    var serverDeviceName by remember { mutableStateOf("Noch nicht geladen") }
    var serverDeviceId by remember { mutableStateOf("Noch nicht geladen") }
    var statusText by remember {
        mutableStateOf("Lokale Geräteinformationen sind verfügbar.")
    }

    val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val model = Build.MODEL
    val androidVersion = Build.VERSION.RELEASE
    val sdkVersion = Build.VERSION.SDK_INT.toString()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "GERÄTEINFORMATIONEN",
                color = NexusAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Dieses Android-Gerät",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            DeviceInfoRow("Hersteller", manufacturer)
            DeviceInfoRow("Modell", model)
            DeviceInfoRow("Android-Version", androidVersion)
            DeviceInfoRow("SDK-Version", sdkVersion)

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "NEXUS CORE REGISTRIERUNG",
                color = NexusAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            DeviceInfoRow("Gerätename", serverDeviceName)
            DeviceInfoRow("Geräte-ID", serverDeviceId)

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = statusText,
                color = NexusMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    if (!loading) {
                        loading = true
                        statusText = "Registrierung wird sicher abgerufen ..."

                        scope.launch {
                            try {
                                val device = withContext(Dispatchers.IO) {
                                    val token = TokenStore.load(context)
                                        ?: throw IllegalStateException(
                                            "Kein gespeicherter Gerätezugang gefunden. " +
                                                "Bitte zuerst das Gerät koppeln."
                                        )

                                    NexusApiClient.getRegisteredDevice(token)
                                }

                                serverDeviceName = device.deviceName
                                serverDeviceId = device.deviceId.toString()
                                statusText =
                                    "Geräteinformationen erfolgreich aktualisiert."
                            } catch (error: Exception) {
                                statusText = "Abruf fehlgeschlagen: " +
                                    (error.localizedMessage ?: "Unbekannter Fehler")
                            } finally {
                                loading = false
                            }
                        }
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text("Informationen werden geladen")
                } else {
                    Text("Serverinformationen aktualisieren")
                }
            }
        }
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = NexusMuted,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )

        Text(
            text = value,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = NexusAccent,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun FeatureCard(
    symbol: String,
    title: String,
    description: String,
    status: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = NexusCard
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = symbol,
                fontSize = 25.sp
            )

            Spacer(modifier = Modifier.size(14.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = description,
                    color = NexusMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = status,
                    color = NexusAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun Footer() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "NEXUS CONNECT  •  VERSION 0.1.0",
            color = NexusMuted,
            fontSize = 10.sp,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = "Deine Daten. Deine Freigabe. Deine Kontrolle.",
            color = NexusMuted,
            fontSize = 11.sp
        )
    }
}


@Composable
private fun LocationCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingLocation by remember { mutableStateOf<Location?>(null) }
    var savedLocation by remember {
        mutableStateOf<NexusApiClient.DeviceLocation?>(null)
    }
    var busy by remember { mutableStateOf(false) }
    var showConfirmation by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf("Standort wurde noch nicht abgerufen.")
    }

    fun requestLocation() {
        status = "Einmalige Standortabfrage läuft ..."
        requestSingleDeviceLocation(context) { location, error ->
            if (location != null) {
                pendingLocation = location
                showConfirmation = true
                status = "Standort lokal ermittelt. Noch nicht übertragen."
            } else {
                status = error ?: "Standort konnte nicht ermittelt werden."
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.any { it }
        if (granted) {
            requestLocation()
        } else {
            status = "Standortberechtigung wurde nicht erteilt."
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fine || coarse
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NexusCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("📍 Standort", color = NexusAccent, fontSize = 19.sp,
                fontWeight = FontWeight.Bold)

            Text(
                "Einmalige Standortabfrage deines eigenen Geräts. " +
                    "Eine Übertragung erfolgt erst nach deiner Bestätigung.",
                color = NexusMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            Button(
                onClick = {
                    if (hasLocationPermission()) {
                        requestLocation()
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            )
                        )
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Standort jetzt abrufen")
            }

            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        status = "Gespeicherter Standort wird geladen ..."
                        try {
                            val result = withContext(Dispatchers.IO) {
                                val token = TokenStore.load(context)
                                    ?: throw IllegalStateException(
                                        "Bitte zuerst das Gerät koppeln."
                                    )
                                NexusApiClient.getLocation(token)
                            }
                            savedLocation = result
                            status = "Gespeicherter Standort geladen."
                        } catch (error: Exception) {
                            status = error.localizedMessage
                                ?: "Standort konnte nicht geladen werden."
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Gespeicherten Standort laden")
            }

            savedLocation?.let { location ->
                Text("Auf dem Server gespeichert:",
                    color = NexusAccent, fontWeight = FontWeight.SemiBold)
                Text(
                    "Breitengrad: ${location.latitude}\n" +
                        "Längengrad: ${location.longitude}\n" +
                        "Genauigkeit: ${location.accuracyM} m\n" +
                        "Zeitpunkt: ${location.capturedAt}",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )

                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val deleted = withContext(Dispatchers.IO) {
                                    val token = TokenStore.load(context)
                                        ?: throw IllegalStateException(
                                            "Bitte zuerst das Gerät koppeln."
                                        )
                                    NexusApiClient.deleteLocation(token)
                                }
                                if (deleted) {
                                    savedLocation = null
                                    status = "Gespeicherter Standort gelöscht."
                                } else {
                                    status = "Es war kein Standort gespeichert."
                                }
                            } catch (error: Exception) {
                                status = error.localizedMessage
                                    ?: "Löschen fehlgeschlagen."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Gespeicherten Standort löschen")
                }
            }

            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = NexusAccent
                )
            }

            Text(status, color = NexusAccent, fontSize = 12.sp)
        }
    }

    val location = pendingLocation
    if (showConfirmation && location != null) {

        AlertDialog(
            onDismissRequest = {
                showConfirmation = false
                pendingLocation = null
                status = "Standort wurde nicht übertragen."
            },
            title = { Text("Standort übertragen?") },
            text = {
                Text(
                    "Der ermittelte Standort wird an deinen NEXUS CONNECT " +
                        "Server übertragen.\n\n" +
                        "Breitengrad: ${location.latitude}\n" +
                        "Längengrad: ${location.longitude}\n" +
                        "Genauigkeit: ${location.accuracy} m\n\n" +
                        "Nur nach deiner Bestätigung wird er gespeichert."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmation = false
                        scope.launch {
                            busy = true
                            status = "Standort wird übertragen ..."
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    val token = TokenStore.load(context)
                                        ?: throw IllegalStateException(
                                            "Bitte zuerst das Gerät koppeln."
                                        )

                                    NexusApiClient.submitLocation(
                                        token = token,
                                        latitude = location.latitude,
                                        longitude = location.longitude,
                                        accuracyM = location.accuracy.toDouble(),
                                        capturedAt = Instant.ofEpochMilli(
                                            location.time
                                        ).toString()
                                    )
                                }
                                savedLocation = result
                                pendingLocation = null
                                status = "Standort erfolgreich übertragen."
                            } catch (error: Exception) {
                                status = error.localizedMessage
                                    ?: "Standortübertragung fehlgeschlagen."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) {
                    Text("Jetzt übertragen")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showConfirmation = false
                        pendingLocation = null
                        status = "Standort wurde nicht übertragen."
                    }
                ) {
                    Text("Abbrechen")
                }
            }
        )
    }
}

@Suppress("DEPRECATION")
private fun requestSingleDeviceLocation(
    context: Context,
    onResult: (Location?, String?) -> Unit
) {
    val fineGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val coarseGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    if (!fineGranted && !coarseGranted) {
        onResult(null, "Keine Standortberechtigung vorhanden.")
        return
    }

    try {
        val manager = context.getSystemService(
            Context.LOCATION_SERVICE
        ) as LocationManager

        val provider = when {
            fineGranted && manager.isProviderEnabled(
                LocationManager.GPS_PROVIDER
            ) -> LocationManager.GPS_PROVIDER

            manager.isProviderEnabled(
                LocationManager.NETWORK_PROVIDER
            ) -> LocationManager.NETWORK_PROVIDER

            else -> manager.getBestProvider(
                Criteria().apply {
                    accuracy = if (fineGranted) {
                        Criteria.ACCURACY_FINE
                    } else {
                        Criteria.ACCURACY_COARSE
                    }
                },
                true
            )
        }

        if (provider == null) {
            onResult(null, "Kein geeigneter Standortanbieter verfügbar.")
            return
        }

        manager.requestSingleUpdate(
            provider,
            object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    onResult(location, null)
                }

                override fun onProviderEnabled(provider: String) {}

                override fun onProviderDisabled(provider: String) {
                    onResult(null, "Standortanbieter wurde deaktiviert.")
                }
            },
            Looper.getMainLooper()
        )
    } catch (error: SecurityException) {
        onResult(null, "Standortberechtigung fehlt: ${error.message}")
    } catch (error: Exception) {
        onResult(
            null,
            error.localizedMessage ?: "Standortabfrage fehlgeschlagen."
        )
    }
}
