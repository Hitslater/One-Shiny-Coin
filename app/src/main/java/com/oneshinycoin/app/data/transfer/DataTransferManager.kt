package com.oneshinycoin.app.data.transfer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.oneshinycoin.app.domain.model.FinanceAccount
import com.oneshinycoin.app.domain.model.FinanceTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.SocketException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

enum class TransferMode(val title: String, val shortDescription: String) {
    REPLACE_DEVICE(
        title = "Перенос на другое устройство",
        shortDescription = "Полностью заменит базу на принимающем телефоне (счета, операции и валюта)."
    ),
    MERGE_USER(
        title = "Объединение с другим пользователем",
        shortDescription = "Добавит ваши операции и счета в базу получателя, объединив их без дубликатов."
    );

    companion object {
        fun fromString(value: String?): TransferMode =
            entries.find { it.name.equals(value, ignoreCase = true) } ?: MERGE_USER
    }
}

data class DatabaseTransferPayload(
    val version: Int = 1,
    val appName: String = "One Shiny Coin",
    val mode: String = TransferMode.MERGE_USER.name,
    val exportedAt: Long = System.currentTimeMillis(),
    val currencyCode: String = "UAH",
    val accounts: List<FinanceAccount> = emptyList(),
    val transactions: List<FinanceTransaction> = emptyList()
)

data class ImportResultStats(
    val mode: TransferMode,
    val accountsAdded: Int,
    val transactionsAdded: Int,
    val transactionsSkippedOrMerged: Int
)

/**
 * Локальный Wi-Fi HTTP-сервер на телефоне-отправителе.
 * Работает внутри домашней/локальной Wi-Fi сети без внешних серверов.
 */
class LocalTransferServer(
    private val jsonPayload: String,
    val mode: TransferMode
) {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)

    val token: String = UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
    var localIp: String = ""
        private set
    var port: Int = 0
        private set

    private val _downloadCount = MutableStateFlow(0)
    val downloadCount: StateFlow<Int> = _downloadCount.asStateFlow()

    val exportUrl: String
        get() = if (localIp.isNotBlank() && port > 0) "http://$localIp:$port/export?token=$token" else ""

    val qrContent: String
        get() = if (exportUrl.isNotBlank()) {
            "osc://transfer?url=${URLEncoder.encode(exportUrl, "UTF-8")}&mode=${mode.name}"
        } else ""

    fun start(): Boolean {
        if (running.get()) return true
        val ip = findLocalWifiIpAddress() ?: return false
        return try {
            val socket = ServerSocket(0)
            serverSocket = socket
            localIp = ip
            port = socket.localPort
            running.set(true)

            thread(start = true, isDaemon = true, name = "OSC-TransferServer") {
                val payloadBytes = jsonPayload.toByteArray(Charsets.UTF_8)
                while (running.get()) {
                    try {
                        val client = socket.accept()
                        client.soTimeout = 10000
                        thread(start = true, isDaemon = true) {
                            try {
                                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                                val requestLine = reader.readLine().orEmpty()
                                val out = client.getOutputStream()

                                if (requestLine.contains("GET /export") && requestLine.contains("token=$token")) {
                                    val headers = buildString {
                                        append("HTTP/1.1 200 OK\r\n")
                                        append("Content-Type: application/json; charset=UTF-8\r\n")
                                        append("Content-Length: ${payloadBytes.size}\r\n")
                                        append("Connection: close\r\n\r\n")
                                    }
                                    out.write(headers.toByteArray(Charsets.UTF_8))
                                    out.write(payloadBytes)
                                    out.flush()
                                    _downloadCount.value = _downloadCount.value + 1
                                } else {
                                    val body = "Forbidden".toByteArray(Charsets.UTF_8)
                                    val headers = "HTTP/1.1 403 Forbidden\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                    out.write(headers.toByteArray(Charsets.UTF_8))
                                    out.write(body)
                                    out.flush()
                                }
                            } catch (_: Exception) {
                            } finally {
                                runCatching { client.close() }
                            }
                        }
                    } catch (_: SocketException) {
                        break
                    } catch (_: Exception) {
                    }
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            stop()
            false
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    companion object {
        fun findLocalWifiIpAddress(): String? {
            return try {
                val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
                // Приоритет — wlan / Wi-Fi интерфейсы
                val sorted = interfaces.sortedByDescending { iface ->
                    val name = iface.name.lowercase()
                    when {
                        name.startsWith("wlan") -> 3
                        name.startsWith("ap") || name.startsWith("swlan") -> 2
                        else -> 1
                    }
                }
                for (iface in sorted) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in Collections.list(iface.inetAddresses)) {
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            val host = addr.hostAddress ?: continue
                            if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                                return host
                            }
                        }
                    }
                }
                null
            } catch (_: Exception) {
                null
            }
        }
    }
}

object QrCodeGenerator {
    fun generate(content: String, sizePx: Int = 640): Bitmap? {
        if (content.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

object DataTransferHelper {
    private val gson = Gson()

    fun toJson(payload: DatabaseTransferPayload): String = gson.toJson(payload)

    fun parseJson(json: String): Result<DatabaseTransferPayload> = runCatching {
        val payload = gson.fromJson(json, DatabaseTransferPayload::class.java)
            ?: throw IllegalArgumentException("Пустой файл данных")
        if (payload.appName.isBlank() && payload.accounts.isEmpty() && payload.transactions.isEmpty()) {
            throw IllegalArgumentException("Неверный формат файла One Shiny Coin")
        }
        payload
    }

    /**
     * Парсит QR-строку ("osc://transfer?url=...&mode=...") или прямой Wi-Fi URL ("http://192.168...")
     * и скачивает JSON с телефона-отправителя.
     */
    suspend fun downloadFromQrOrUrl(rawInput: String): Result<Pair<DatabaseTransferPayload, TransferMode>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = rawInput.trim()
                var targetUrl = trimmed
                var modeOverride: TransferMode? = null

                if (trimmed.startsWith("osc://transfer", ignoreCase = true)) {
                    val uri = Uri.parse(trimmed)
                    val encodedUrl = uri.getQueryParameter("url")
                        ?: throw IllegalArgumentException("В QR-коде отсутствует адрес передачи")
                    targetUrl = URLDecoder.decode(encodedUrl, "UTF-8")
                    uri.getQueryParameter("mode")?.let { modeOverride = TransferMode.fromString(it) }
                }

                if (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://")) {
                    throw IllegalArgumentException("Неверный адрес: $targetUrl")
                }

                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 15000
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("Устройство отклонило запрос (код $code). Проверьте, что экран передачи открыт.")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()

                val payload = parseJson(body).getOrThrow()
                val finalMode = modeOverride ?: TransferMode.fromString(payload.mode)
                payload to finalMode
            }
        }

    suspend fun createShareJsonFileIntent(context: Context, payload: DatabaseTransferPayload): Result<Intent> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "transfer").apply { if (!exists()) mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val prefix = if (payload.mode == TransferMode.REPLACE_DEVICE.name) "OneShinyCoin_device" else "OneShinyCoin_share"
                val file = File(dir, "${prefix}_$stamp.json")
                file.writeText(toJson(payload), Charsets.UTF_8)

                val uri = FileProvider.getUriForFile(context, "com.oneshinycoin.app.provider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Данные One Shiny Coin")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Intent.createChooser(shareIntent, "Отправить данные One Shiny Coin")
            }
        }

    suspend fun readPayloadFromFileUri(context: Context, uri: Uri): Result<Pair<DatabaseTransferPayload, TransferMode>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalArgumentException("Не удалось прочитать файл")
                val payload = parseJson(text).getOrThrow()
                payload to TransferMode.fromString(payload.mode)
            }
        }
}
