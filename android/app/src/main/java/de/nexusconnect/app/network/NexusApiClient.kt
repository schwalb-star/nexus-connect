package de.nexusconnect.app.network

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import de.nexusconnect.app.BuildConfig
import java.io.InputStream

data class ServerHealth(
    val status: String,
    val service: String,
    val version: String,
    val message: String
)

object NexusApiClient {

    private val BASE_URL = BuildConfig.NEXUS_BASE_URL.trimEnd('/')

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000

    fun configuredServerUrl(): String? =
        BASE_URL.takeIf { it.isNotBlank() }

    private fun endpoint(path: String): URL {
        check(BASE_URL.startsWith("https://", ignoreCase = true)) {
            "Keine HTTPS-Serveradresse konfiguriert. Bitte nexusBaseUrl beim Build angeben."
        }
        return URL(BASE_URL + path)
    }

    fun checkHealth(): ServerHealth {
        val url = endpoint("/health")
        val connection =
            url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            val responseCode = connection.responseCode

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Server antwortete mit HTTP $responseCode"
                )
            }

            val response = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            val json = JSONObject(response)

            return ServerHealth(
                status = json.getString("status"),
                service = json.getString("service"),
                version = json.getString("version"),
                message = json.getString("message")
            )

        } finally {
            connection.disconnect()
        }
    }

    data class PairResult(
        val deviceId: Int,
        val deviceName: String,
        val token: String
    )

    fun pairDevice(code: String, deviceName: String): PairResult {
        require(code.isNotBlank() && code.length <= 100)
        require(deviceName.isNotBlank() && deviceName.length <= 60)

        val connection = endpoint("/pair")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8"
            )
            connection.setRequestProperty("Accept", "application/json")

            val payload = JSONObject().apply {
                put("code", code)
                put("device_name", deviceName)
            }.toString()

            connection.outputStream.use {
                it.write(payload.toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Geräte-Kopplung fehlgeschlagen (HTTP $responseCode)"
                )
            }

            val json = JSONObject(response)

            return PairResult(
                deviceId = json.getInt("device_id"),
                deviceName = json.getString("device_name"),
                token = json.getString("token")
            )
        } finally {
            connection.disconnect()
        }
    }

    fun authenticate(token: String): JSONObject {
        require(token.isNotBlank() && token.length <= 200)

        val connection = endpoint("/auth/me")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty(
                "Authorization", "Bearer $token"
            )

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Geräte-Authentifizierung fehlgeschlagen (HTTP $responseCode)"
                )
            }

            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }


    data class RegisteredDevice(
        val deviceId: Int,
        val deviceName: String
    )

    fun getRegisteredDevice(token: String): RegisteredDevice {
        require(token.isNotBlank() && token.length <= 200)

        val connection = endpoint("/devices/me")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty(
                "Authorization", "Bearer $token"
            )

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Geräteinformationen konnten nicht geladen werden (HTTP $responseCode)"
                )
            }

            val device = JSONObject(response).getJSONObject("device")

            return RegisteredDevice(
                deviceId = device.getInt("device_id"),
                deviceName = device.getString("device_name")
            )
        } finally {
            connection.disconnect()
        }
    }



    data class UploadResult(
        val fileId: Int,
        val filename: String,
        val sizeBytes: Long,
        val message: String
    )

    fun uploadFile(
        token: String,
        filename: String,
        mimeType: String,
        inputStream: InputStream
    ): UploadResult {
        require(token.isNotBlank() && token.length <= 200)
        require(filename.isNotBlank() && filename.length <= 180)

        val boundary = "NexusBoundary" +
            java.util.UUID.randomUUID().toString().replace("-", "")

        val safeFilename = filename
            .replace("\r", "")
            .replace("\n", "")
            .replace("\"", "'")
            .replace("\\", "_")

        val safeMimeType = mimeType
            .takeIf {
                it.matches(
                    Regex("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+")
                )
            } ?: "application/octet-stream"

        val connection = endpoint("/files/upload")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = 600_000
            connection.doOutput = true
            connection.setChunkedStreamingMode(64 * 1024)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty(
                "Content-Type",
                "multipart/form-data; boundary=$boundary"
            )
            connection.setRequestProperty("Accept", "application/json")

            val header = (
                "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"$safeFilename\"\r\n" +
                "Content-Type: $safeMimeType\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

            var totalBytes = 0L

            connection.outputStream.use { output ->
                output.write(header)

                inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)

                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break

                        totalBytes += count
                        require(totalBytes <= 100L * 1024 * 1024) {
                            "Datei ist größer als 100 MB."
                        }

                        output.write(buffer, 0, count)
                    }
                }

                require(totalBytes > 0) {
                    "Leere Dateien können nicht hochgeladen werden."
                }

                output.write(
                    "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
                )
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Datei-Upload fehlgeschlagen (HTTP $responseCode)"
                )
            }

            val json = JSONObject(response)

            return UploadResult(
                fileId = json.getInt("file_id"),
                filename = json.getString("filename"),
                sizeBytes = json.getLong("size_bytes"),
                message = json.getString("message")
            )
        } finally {
            connection.disconnect()
        }
    }



    data class RemoteFile(
        val fileId: Int,
        val filename: String,
        val contentType: String,
        val sizeBytes: Long,
        val createdAt: String
    )

    fun getFiles(token: String): List<RemoteFile> {
        require(token.isNotBlank() && token.length <= 200)

        val connection = endpoint("/files")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty(
                "Authorization", "Bearer $token"
            )

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Dateiliste konnte nicht geladen werden (HTTP $code)"
                )
            }

            val array = JSONObject(response).getJSONArray("files")

            return (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                RemoteFile(
                    fileId = item.getInt("file_id"),
                    filename = item.getString("filename"),
                    contentType = item.getString("content_type"),
                    sizeBytes = item.getLong("size_bytes"),
                    createdAt = item.getString("created_at")
                )
            }
        } finally {
            connection.disconnect()
        }
    }



    fun downloadFile(
        token: String,
        fileId: Int,
        outputStream: java.io.OutputStream
    ): Long {
        require(token.isNotBlank() && token.length <= 200)
        require(fileId > 0)

        val connection = endpoint("/files/$fileId/download")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = 60000
            connection.setRequestProperty(
                "Accept", "application/octet-stream"
            )
            connection.setRequestProperty(
                "Authorization", "Bearer $token"
            )

            val code = connection.responseCode

            if (code != HttpURLConnection.HTTP_OK) {
                val message = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                throw IllegalStateException(
                    "Download fehlgeschlagen (HTTP $code)" +
                        if (message.isNotBlank()) ": $message" else ""
                )
            }

            var totalBytes = 0L

            connection.inputStream.use { input ->
                outputStream.use { output ->
                    val buffer = ByteArray(64 * 1024)

                    while (true) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        output.write(buffer, 0, count)
                        totalBytes += count
                    }

                    output.flush()
                }
            }

            return totalBytes
        } finally {
            connection.disconnect()
        }
    }



    data class DeviceLocation(
        val latitude: Double,
        val longitude: Double,
        val accuracyM: Double,
        val capturedAt: String
    )

    fun submitLocation(
        token: String,
        latitude: Double,
        longitude: Double,
        accuracyM: Double,
        capturedAt: String
    ): DeviceLocation {
        require(token.isNotBlank() && token.length <= 200)
        require(latitude in -90.0..90.0)
        require(longitude in -180.0..180.0)
        require(accuracyM >= 0.0 && accuracyM <= 100000.0)
        require(capturedAt.isNotBlank() && capturedAt.length <= 50)

        val connection = endpoint("/location")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty(
                "Content-Type", "application/json; charset=utf-8"
            )
            connection.setRequestProperty("Accept", "application/json")

            val payload = JSONObject().apply {
                put("latitude", latitude)
                put("longitude", longitude)
                put("accuracy_m", accuracyM)
                put("captured_at", capturedAt)
            }.toString()

            connection.outputStream.use {
                it.write(payload.toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Standortübertragung fehlgeschlagen (HTTP $code)"
                )
            }

            val json = JSONObject(response)

            return DeviceLocation(
                latitude = json.getDouble("latitude"),
                longitude = json.getDouble("longitude"),
                accuracyM = json.getDouble("accuracy_m"),
                capturedAt = json.getString("captured_at")
            )
        } finally {
            connection.disconnect()
        }
    }

    fun getLocation(token: String): DeviceLocation {
        require(token.isNotBlank() && token.length <= 200)

        val connection = endpoint("/location")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                        "Für dieses Gerät ist noch kein Standort gespeichert."
                    } else {
                        "Standort konnte nicht geladen werden (HTTP $code)"
                    }
                )
            }

            val json = JSONObject(response)

            return DeviceLocation(
                latitude = json.getDouble("latitude"),
                longitude = json.getDouble("longitude"),
                accuracyM = json.getDouble("accuracy_m"),
                capturedAt = json.getString("captured_at")
            )
        } finally {
            connection.disconnect()
        }
    }

    fun deleteLocation(token: String): Boolean {
        require(token.isNotBlank() && token.length <= 200)

        val connection = endpoint("/location")
            .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "DELETE"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }.orEmpty()

            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException(
                    "Standort konnte nicht gelöscht werden (HTTP $code)"
                )
            }

            return JSONObject(response).optBoolean("deleted")
        } finally {
            connection.disconnect()
        }
    }

}
