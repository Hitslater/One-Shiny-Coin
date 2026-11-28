package com.oneshinycoin.app.data.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import com.oneshinycoin.app.domain.model.*
import com.oneshinycoin.app.domain.parser.CategoryClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Гибридный анализатор фото чеков:
 * 1) Если задан Gemini API Key -> отправляет сжатое фото в Gemini 2.5 Flash Vision
 *    и получает точный список позиций с категориями и подкатегориями.
 * 2) Иначе (или при отсутствии сети / ошибке API) -> работает полностью офлайн через
 *    Google ML Kit OCR + строковый парсер позиций + локальный CategoryClassifier.
 */
object ReceiptAnalyzer {

    /**
     * Копирует фото чека в изолированное хранилище приложения context.filesDir/receipts/
     * и возвращает абсолютный путь к сохраненному JPEG-файлу.
     */
    suspend fun saveReceiptImageToInternalStorage(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val receiptsDir = File(context.filesDir, "receipts")
                if (!receiptsDir.exists()) receiptsDir.mkdirs()

                val bitmap = decodeScaledBitmap(context, sourceUri, maxDimension = 1600)
                    ?: return@withContext null

                val destFile = File(receiptsDir, "receipt_${System.currentTimeMillis()}.jpg")
                destFile.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                bitmap.recycle()
                destFile.absolutePath
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

    suspend fun analyzeReceipt(
        context: Context,
        imageFilePath: String,
        geminiApiKey: String,
        fallbackAmount: Double = 0.0,
        fallbackTitle: String = ""
    ): ReceiptAnalysisResult = withContext(Dispatchers.IO) {
        val bitmap = BitmapFactory.decodeFile(imageFilePath)
            ?: return@withContext ReceiptAnalysisResult(
                totalAmount = fallbackAmount,
                items = if (fallbackAmount > 0) listOf(
                    ParsedReceiptItem(
                        title = fallbackTitle.ifBlank { "Покупка по чеку" },
                        amount = fallbackAmount,
                        categoryName = FinanceConstants.CATEGORY_OTHER_EXPENSE,
                        subcategory = "прочее"
                    )
                ) else emptyList(),
                note = "Не удалось открыть изображение чека."
            )

        try {
            // 1. Если задан Gemini API ключ (AIza... или Vertex Express AQ....) — пробуем ИИ-разбор фото
            var aiErrorMessage: String? = null
            if (geminiApiKey.isNotBlank()) {
                val aiAttempt = runCatching {
                    analyzeWithGeminiVision(bitmap, geminiApiKey.trim())
                }
                val aiResult = aiAttempt.getOrNull()
                if (aiResult != null && aiResult.items.isNotEmpty()) {
                    return@withContext aiResult
                }
                aiErrorMessage = aiAttempt.exceptionOrNull()?.message
            }

            // 2. Офлайн украинский OCR: ML Kit находит точные строки и цены,
            // а Tesseract (только ukr) распознаёт кириллицу в каждой вырезанной строке без фона!
            val ocrLines = recognizeUkrainianReceiptLines(context, bitmap)
            val rawText = ocrLines.joinToString("\n")
            val parsed = parseReceiptLinesOffline(
                lines = ocrLines,
                rawText = rawText,
                fallbackAmount = fallbackAmount,
                fallbackTitle = fallbackTitle
            )
            val engineLabel = "Украинский OCR (Tesseract UKR + ML Kit)"
            if (geminiApiKey.isNotBlank()) {
                val reason = if (!aiErrorMessage.isNullOrBlank()) " ($aiErrorMessage)" else ""
                parsed.copy(
                    note = "ИИ-ключ не ответил$reason — выполнен офлайн-разбор ($engineLabel)."
                )
            } else {
                parsed.copy(
                    note = if (parsed.items.isNotEmpty()) {
                        "Офлайн-разбор чека ($engineLabel). Проверьте категории и суммы."
                    } else parsed.note
                )
            }
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Быстрая проверка работоспособности Gemini API ключа из Настроек.
     * Сначала пробует Google AI Studio (generativelanguage.googleapis.com — подходит для AIza... и новых AQ.... ключей),
     * и только при 401/403 для AQ. пробует Vertex AI Express (aiplatform.googleapis.com).
     */
    suspend fun testGeminiApiKey(rawKey: String): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = rawKey.trim()
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Ключ пустой"))
        runCatching {
            val endpoints = buildList {
                add("Google AI Studio" to "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
                if (apiKey.startsWith("AQ.")) {
                    add("Vertex AI Express" to "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent")
                }
            }
            val bodyJson = Gson().toJson(
                mapOf(
                    "contents" to listOf(
                        mapOf("role" to "user", "parts" to listOf(mapOf("text" to "Ответь одним словом: OK")))
                    )
                )
            )
            var lastError = "Неизвестная ошибка"
            for ((label, endpoint) in endpoints) {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code in 200..299) {
                    conn.inputStream.close()
                    conn.disconnect()
                    return@runCatching "Ключ работает! ($label • gemini-2.5-flash)"
                } else {
                    val err = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                    conn.disconnect()
                    lastError = "HTTP $code ($label): ${err.take(140).replace("\n", " ")}"
                }
            }
            throw IllegalStateException(lastError)
        }
    }

    private fun ensureTessDataCopied(context: Context): File {
        val baseDir = File(context.filesDir, "tesseract")
        val tessDir = File(baseDir, "tessdata")
        if (!tessDir.exists()) tessDir.mkdirs()

        val outFile = File(tessDir, "ukr.traineddata")
        if (!outFile.exists() || outFile.length() == 0L) {
            context.assets.open("tessdata/ukr.traineddata").use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return baseDir
    }

    /**
     * Мягкий перевод в оттенки серого (без агрессивного клиппинга),
     * чтобы не терять тонкие штрихи украинских букв на термобумаге.
     */
    private fun toGrayscale(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint()
        val gray = ColorMatrix().apply { setSaturation(0f) }
        paint.colorFilter = ColorMatrixColorFilter(gray)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private data class DetectedRow(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val mlKitText: String
    )

    /**
     * Гибридный офлайн-конвейер для УКРАИНСКИХ чеков:
     * 1. ML Kit находит точные координаты всех горизонтальных строк и безошибочно читает цифры/цены.
     * 2. Каждая найденная строка вырезается из фото (убирается фон стола!) и подаётся
     *    в Tesseract 4 (только модель `ukr`, режим PSM_SINGLE_LINE) для точного чтения украинской кириллицы.
     * 3. Если ML Kit нашёл цену в конце строки — цена гарантированно сохраняется из ML Kit,
     *    а украинское название товара берётся из Tesseract `ukr`.
     */
    private suspend fun recognizeUkrainianReceiptLines(context: Context, bitmap: Bitmap): List<String> {
        val mlRows = detectRowsWithMlKit(bitmap)
        if (mlRows.isEmpty()) return emptyList()

        val dataDir = runCatching { ensureTessDataCopied(context) }.getOrNull()
            ?: return mlRows.map { it.mlKitText }

        val grayBitmap = toGrayscale(bitmap)
        val tess = TessBaseAPI()
        val priceAtEndRegex = Regex("""(\d{1,5}[.,]\d{2})\s*[A-Za-zА-Яа-яІіЇїЄє]?\s*$""")

        return try {
            if (!tess.init(dataDir.absolutePath, "ukr")) {
                return mlRows.map { it.mlKitText }
            }
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE

            val result = mutableListOf<String>()
            val padX = 10
            val padY = 6

            for (row in mlRows) {
                val mlText = row.mlKitText.trim()
                val mlPriceMatch = priceAtEndRegex.find(mlText)
                val mlLeftBeforePrice = if (mlPriceMatch != null) {
                    mlText.substring(0, mlPriceMatch.range.first).trim()
                } else mlText

                // Если строка состоит почти только из цифр/цены (например "34.60 A" или "0.820 X 32.99 = 27.05 A"),
                // ML Kit уже прочитал её идеально — экономим время и не искажаем цифры
                val letterCount = mlLeftBeforePrice.count { it.isLetter() }
                if (letterCount <= 2) {
                    result.add(mlText)
                    continue
                }

                val cropLeft = (row.left - padX).coerceIn(0, grayBitmap.width - 1)
                val cropTop = (row.top - padY).coerceIn(0, grayBitmap.height - 1)
                val cropRight = (row.right + padX).coerceIn(cropLeft + 1, grayBitmap.width)
                val cropBottom = (row.bottom + padY).coerceIn(cropTop + 1, grayBitmap.height)
                val cropW = cropRight - cropLeft
                val cropH = cropBottom - cropTop

                if (cropW < 10 || cropH < 8) {
                    result.add(mlText)
                    continue
                }

                val rowBmp = Bitmap.createBitmap(grayBitmap, cropLeft, cropTop, cropW, cropH)
                val ukrText = try {
                    tess.setImage(rowBmp)
                    tess.utF8Text.orEmpty().replace("\n", " ").replace(Regex("\\s+"), " ").trim()
                } finally {
                    rowBmp.recycle()
                }

                if (ukrText.isBlank()) {
                    result.add(mlText)
                } else if (mlPriceMatch != null) {
                    // Сохраняем точную цену от ML Kit, а название товара слева берём от украинского Tesseract!
                    val mlPriceStr = mlPriceMatch.value.trim()
                    val ukrPriceMatch = priceAtEndRegex.find(ukrText)
                    val ukrLeft = if (ukrPriceMatch != null) {
                        ukrText.substring(0, ukrPriceMatch.range.first).trim()
                    } else ukrText
                    val combined = if (ukrLeft.isNotBlank()) "$ukrLeft $mlPriceStr" else mlText
                    result.add(combined)
                } else {
                    result.add(ukrText)
                }
            }
            result
        } catch (e: Exception) {
            e.printStackTrace()
            mlRows.map { it.mlKitText }
        } finally {
            runCatching { tess.recycle() }
            grayBitmap.recycle()
        }
    }

    private suspend fun detectRowsWithMlKit(bitmap: Bitmap): List<DetectedRow> =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val rawLines = visionText.textBlocks.flatMap { it.lines }
                    val sorted = rawLines.sortedBy { it.boundingBox?.top ?: 0 }

                    data class BoxLine(val left: Int, val top: Int, val right: Int, val bottom: Int, val text: String)

                    val mergedRows = mutableListOf<MutableList<BoxLine>>()
                    val rowCenters = mutableListOf<Int>()

                    for (line in sorted) {
                        val box = line.boundingBox ?: continue
                        val centerY = (box.top + box.bottom) / 2
                        val height = (box.height()).coerceAtLeast(16)
                        val tolerance = (height * 0.55f).toInt().coerceAtLeast(12)

                        val existingIdx = rowCenters.indexOfFirst { kotlin.math.abs(it - centerY) <= tolerance }
                        val bl = BoxLine(box.left, box.top, box.right, box.bottom, line.text)
                        if (existingIdx >= 0) {
                            mergedRows[existingIdx].add(bl)
                        } else {
                            rowCenters.add(centerY)
                            mergedRows.add(mutableListOf(bl))
                        }
                    }

                    val rows = mergedRows.map { group ->
                        val ordered = group.sortedBy { it.left }
                        DetectedRow(
                            left = ordered.minOf { it.left },
                            top = ordered.minOf { it.top },
                            right = ordered.maxOf { it.right },
                            bottom = ordered.maxOf { it.bottom },
                            mlKitText = ordered.joinToString(" ") { it.text }.trim()
                        )
                    }.filter { it.mlKitText.isNotBlank() }

                    recognizer.close()
                    if (cont.isActive) cont.resume(rows)
                }
                .addOnFailureListener { e ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

    /**
     * Локальный разбор строк чека (включая 2-строчный формат АТБ / Сільпо / Фора):
     * - Находит название магазина и дату
     * - Поддерживает как однострочные ("Банан 1гат 0.724 X 21.99 = 15.92 A"),
     *   так и двухстрочные позиции:
     *     Строка 1: "Масло 200 г Ферма Селянське со"
     *     Строка 2: "34.60 A" (или "0.820 X 32.99 = 27.05 A")
     * - Останавливается на строке "Сума / Итого / Всього", чтобы ПДВ, ГРОШІ и Решта не попадали в товары.
     */
    internal fun parseReceiptLinesOffline(
        lines: List<String>,
        rawText: String,
        fallbackAmount: Double,
        fallbackTitle: String
    ): ReceiptAnalysisResult {
        val storeName = detectStoreName(lines)
        val detectedDate = detectDate(rawText)
        val totalRegex = Regex("""(?iu)(^|\s)(итого|всього|разом|сума|сумма|до сплати|к оплате|total|cyma|bcboro|pa3om)(\s|:|$)""")
        val footerStopRegex = Regex("""(?iu)(пдв|ндс|vat|гроші|готівк|наличн|безгот|решта|сдача|документ вериф|службовий чек)""")
        val headerNoiseRegex = Regex(
            """(?iu)(гаряча лінія|горячая линия|e-mail|email|тов |ооо |магазин |вул\.|ул\.|прим\.|каса |касса |касир|кассир|копія чек|чек|фіск|фиск|рро|пн |зн |фн |інн|инн|термінал|терминал|картк|mastercard|visa|знижк|скидк|дякуємо|спасибо|телефон|www\.|http|@)"""
        )
        val separatorRegex = Regex("""^[=\-_.*#]{4,}$""")
        // Цена в конце строки: 34.60 или 34,60 (с опциональной заглавной буквой ставки ПДВ: A/B/А/Б/В/М).
        // Вес, объём и проценты ("400 г", "0.50 л", "0.820 кг", "20.00%") НЕ считаются ценой!
        val unitValueAtEndRegex = Regex("""(?iu)\d+(?:[.,]\d+)?\s*(?:%|г|гр|кг|мг|л|мл|шт|см|мм|гат\.?)\s*$""")
        val priceAtEndRegex = Regex("""(?<!\d)(\d{1,5}[.,]\d{2})(?:\s+[AБBАБВМ])?\s*$""")
        // Строка расчёта веса/количества + цена: "0.820 X 32.99 = 27.05 A" или просто "34.60 A"
        val calcPrefixRegex = Regex("""(?iu)^\s*\d+(?:[.,]\d+)?\s*[xXхХ*]\s*\d+(?:[.,]\d+)?\s*=?\s*""")

        var detectedTotal = 0.0
        val parsedItems = mutableListOf<ParsedReceiptItem>()
        var pendingItemTitle: String? = null
        var reachedFooter = false

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.length < 2) continue

            val endsWithUnit = unitValueAtEndRegex.containsMatchIn(trimmed)
            val priceMatch = if (!endsWithUnit) priceAtEndRegex.find(trimmed) else null
            val price = priceMatch?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

            if (totalRegex.containsMatchIn(trimmed)) {
                if (price != null && price > 0) {
                    detectedTotal = maxOf(detectedTotal, price)
                }
                reachedFooter = true
                pendingItemTitle = null
                continue
            }

            if (reachedFooter || footerStopRegex.containsMatchIn(trimmed)) {
                if (footerStopRegex.containsMatchIn(trimmed)) reachedFooter = true
                pendingItemTitle = null
                continue
            }

            if (separatorRegex.matches(trimmed) || headerNoiseRegex.containsMatchIn(trimmed)) {
                pendingItemTitle = null
                continue
            }

            // Пропускаем телефоны вроде (0619)-44-89-10 и чисто цифровые штрихкоды
            if (Regex("""^\(?\d{3,4}\)?[-\s]?\d{2,3}[-\s]?\d{2}[-\s]?\d{2}$""").matches(trimmed)) {
                continue
            }

            if (price != null && price > 0.0 && price < 100000.0) {
                var leftPart = trimmed.substring(0, priceMatch.range.first).trim()
                leftPart = leftPart
                    .replace(calcPrefixRegex, "")
                    .replace(Regex("""\d+(?:[.,]\d+)?\s*[xXхХ*]\s*\d+(?:[.,]\d+)?\s*=?\s*$"""), "")
                    .replace(Regex("""^\d+\s*[.)]\s*"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()

                val resolvedTitle = when {
                    leftPart.length >= 2 && leftPart.any { it.isLetter() } -> {
                        pendingItemTitle = null
                        leftPart
                    }
                    !pendingItemTitle.isNullOrBlank() -> {
                        val t = pendingItemTitle!!
                        pendingItemTitle = null
                        t
                    }
                    else -> ""
                }

                if (resolvedTitle.isNotBlank()) {
                    val match = CategoryClassifier.classify(resolvedTitle)
                    parsedItems.add(
                        ParsedReceiptItem(
                            title = resolvedTitle.replaceFirstChar { it.uppercase() },
                            amount = price,
                            type = match.type,
                            categoryName = match.categoryName,
                            subcategory = match.subcategory
                        )
                    )
                }
            } else if (trimmed.length >= 3 && trimmed.any { it.isLetter() }) {
                // Строка без цены в конце — запоминаем как название товара для следующей строки с ценой (формат АТБ)
                pendingItemTitle = trimmed
            }
        }

        val itemsSum = parsedItems.sumOf { it.amount }
        val finalTotal = when {
            detectedTotal > 0.0 -> detectedTotal
            itemsSum > 0.0 -> itemsSum
            fallbackAmount > 0.0 -> fallbackAmount
            else -> 0.0
        }

        val finalItems = if (parsedItems.isEmpty() && finalTotal > 0.0) {
            val hintTitle = storeName.ifBlank { fallbackTitle.ifBlank { "Покупка по чеку" } }
            val match = CategoryClassifier.classify(rawText.ifBlank { hintTitle })
            listOf(
                ParsedReceiptItem(
                    title = hintTitle,
                    amount = finalTotal,
                    type = match.type,
                    categoryName = match.categoryName,
                    subcategory = match.subcategory
                )
            )
        } else {
            parsedItems
        }

        val note = if (parsedItems.isEmpty()) {
            "Офлайн OCR распознал общую сумму, но не смог разделить строки. Вы можете разбить суммы вручную или указать Gemini API-ключ в Настройках."
        } else {
            "Локальный офлайн-разбор чека (ML Kit OCR). Проверьте категории и суммы перед сохранением."
        }

        return ReceiptAnalysisResult(
            storeName = storeName,
            detectedDate = detectedDate,
            totalAmount = finalTotal,
            items = finalItems,
            rawText = rawText,
            usedGeminiAi = false,
            note = note
        )
    }

    /**
     * ИИ-анализ фото чека через Gemini 2.5 Flash Vision.
     * Автоматически поддерживает оба формата ключей:
     * - AQ.... (Vertex AI Express Mode -> aiplatform.googleapis.com)
     * - AIza... (Google AI Studio -> generativelanguage.googleapis.com)
     */
    private fun analyzeWithGeminiVision(bitmap: Bitmap, apiKey: String): ReceiptAnalysisResult {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
        val base64Image = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val expenseCats = FinanceConstants.DEFAULT_EXPENSE_CATEGORIES.joinToString("\n") {
            "- ${it.name}: ${it.subcategories.joinToString(", ")}"
        }
        val incomeCats = FinanceConstants.DEFAULT_INCOME_CATEGORIES.joinToString("\n") {
            "- ${it.name}: ${it.subcategories.joinToString(", ")}"
        }

        val prompt = """
            Ты финансовый ассистент. Проанализируй фото чека (украинский, русский или английский язык, например АТБ, Сільпо, Фора, Новус).
            Внимание: в украинских чеках (АТБ и др.) название товара часто находится на одной строке, а его итоговая цена (напр. "34.60 A" или "0.820 X 32.99 = 27.05 A") — на следующей строке ниже. Обязательно извлеки ВСЕ товарные позиции, чтобы их сумма точно совпадала со строкой "Сума / Итого / Всього".
            НИКОГДА не путай вес, объём, количество, размеры или жирность товара (например "400 г", "200 г", "185 г", "1 л", "0.820 кг", "40х60", "2.6%") с ценой/суммой!
            НЕ включай в items строки ПДВ/НДС, ГРОШІ/Оплата и Решта/Сдача!
            Для каждой позиции подбери наиболее точную категорию и подкатегорию строго из списков ниже.
            Если на чеке возврат средств или пополнение — укажи type = "INCOME", иначе "EXPENSE".

            Категории расходов (EXPENSE):
            $expenseCats

            Категории доходов (INCOME):
            $incomeCats

            Верни ТОЛЬКО валидный JSON без markdown-обертки:
            {
              "storeName": "АТБ",
              "date": "25.01.2017",
              "totalAmount": 174.02,
              "items": [
                {
                  "title": "Мандарини Пакистан",
                  "amount": 27.05,
                  "type": "EXPENSE",
                  "categoryName": "Продукты",
                  "subcategory": "овощи и фрукты"
                }
              ]
            }
        """.trimIndent()

        val endpoints = buildList {
            add("Google AI Studio" to "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
            if (apiKey.startsWith("AQ.")) {
                add("Vertex AI Express" to "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent")
            }
        }

        val requestBody = mapOf(
            "contents" to listOf(
                mapOf(
                    "role" to "user",
                    "parts" to listOf(
                        mapOf("text" to prompt),
                        mapOf(
                            "inlineData" to mapOf(
                                "mimeType" to "image/jpeg",
                                "data" to base64Image
                            )
                        )
                    )
                )
            ),
            "generationConfig" to mapOf(
                "temperature" to 0.1,
                "responseMimeType" to "application/json"
            )
        )
        val payloadBytes = Gson().toJson(requestBody).toByteArray(Charsets.UTF_8)

        var responseText: String? = null
        var usedProviderLabel = "Google AI Studio"
        var lastError = "Неизвестная ошибка"

        for ((label, endpoint) in endpoints) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 35000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            conn.outputStream.use { os -> os.write(payloadBytes) }
            val code = conn.responseCode
            if (code in 200..299) {
                responseText = conn.inputStream.bufferedReader().use { it.readText() }
                usedProviderLabel = label
                conn.disconnect()
                break
            } else {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                conn.disconnect()
                lastError = "HTTP $code: ${errBody.take(120).replace("\n", " ")}"
            }
        }

        val finalResponseText = responseText ?: throw IllegalStateException(lastError)

        val root = JsonParser.parseString(finalResponseText).asJsonObject
        val textContent = root.getAsJsonArray("candidates")
            ?.firstOrNull()?.asJsonObject
            ?.getAsJsonObject("content")
            ?.getAsJsonArray("parts")
            ?.firstOrNull()?.asJsonObject
            ?.get("text")?.asString
            ?: throw IllegalStateException("Пустой ответ от Gemini")

        val cleanJson = textContent
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val parsedJson = JsonParser.parseString(cleanJson).asJsonObject
        val storeName = parsedJson.get("storeName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val date = parsedJson.get("date")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val total = parsedJson.get("totalAmount")?.takeIf { !it.isJsonNull }?.asDouble ?: 0.0

        val validExpenseNames = FinanceConstants.DEFAULT_EXPENSE_CATEGORIES.map { it.name }.toSet()
        val validIncomeNames = FinanceConstants.DEFAULT_INCOME_CATEGORIES.map { it.name }.toSet()

        val items = mutableListOf<ParsedReceiptItem>()
        val itemsArray = parsedJson.getAsJsonArray("items")
        if (itemsArray != null) {
            for (el in itemsArray) {
                val obj = el.asJsonObject
                val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty().trim()
                val amount = obj.get("amount")?.takeIf { !it.isJsonNull }?.asDouble ?: 0.0
                if (title.isBlank() || amount <= 0.0) continue

                val typeStr = obj.get("type")?.takeIf { !it.isJsonNull }?.asString ?: "EXPENSE"
                val type = TransactionType.fromString(typeStr)
                var catName = obj.get("categoryName")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val subName = obj.get("subcategory")?.takeIf { !it.isJsonNull }?.asString.orEmpty()

                if (type == TransactionType.EXPENSE && catName !in validExpenseNames) {
                    catName = FinanceConstants.CATEGORY_OTHER_EXPENSE
                } else if (type == TransactionType.INCOME && catName !in validIncomeNames) {
                    catName = "Другие доходы"
                }

                items.add(
                    ParsedReceiptItem(
                        title = title,
                        amount = amount,
                        type = type,
                        categoryName = catName,
                        subcategory = subName
                    )
                )
            }
        }

        return ReceiptAnalysisResult(
            storeName = storeName,
            detectedDate = date,
            totalAmount = if (total > 0) total else items.sumOf { it.amount },
            items = items,
            rawText = cleanJson,
            usedGeminiAi = true,
            note = "Чек распознан с помощью Gemini AI ($usedProviderLabel). Проверьте распределение и подтвердите."
        )
    }

    private fun detectStoreName(lines: List<String>): String {
        val knownStores = listOf(
            "АТБ" to listOf("атб", "atb"),
            "Сільпо" to listOf("сільпо", "сильпо", "silpo"),
            "Фора" to listOf("фора", "fora"),
            "NOVUS" to listOf("novus", "новус"),
            "VARUS" to listOf("varus", "варус"),
            "Ашан" to listOf("ашан", "auchan"),
            "Аврора" to listOf("аврора", "avrora"),
            "EVA" to listOf("eva", "ева"),
            "Епіцентр" to listOf("епіцентр", "эпицентр", "epicentr"),
            "OKKO" to listOf("okko", "окко"),
            "WOG" to listOf("wog", "вог"),
            "Аптека" to listOf("аптека", "apteka", "анц", "подорожник")
        )
        val topText = lines.take(6).joinToString(" ").lowercase()
        for ((display, keys) in knownStores) {
            if (keys.any { topText.contains(it) }) return display
        }
        return lines.firstOrNull { it.length in 3..30 && it.any { c -> c.isLetter() } }.orEmpty()
    }

    private fun detectDate(rawText: String): String {
        val regex = Regex("""(?<!\d)(\d{2})[./-](\d{2})[./-](\d{2,4})(?!\d)""")
        for (m in regex.findAll(rawText)) {
            val day = m.groupValues[1].toIntOrNull() ?: continue
            val month = m.groupValues[2].toIntOrNull() ?: continue
            val yearRaw = m.groupValues[3]
            if (day in 1..31 && month in 1..12) {
                val year = if (yearRaw.length == 2) "20$yearRaw" else yearRaw
                val yearInt = year.toIntOrNull() ?: continue
                if (yearInt in 2000..2100) {
                    return String.format(Locale.US, "%02d.%02d.%04d", day, month, yearInt)
                }
            }
        }
        return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxSide / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val scale = if (maxOf(raw.width, raw.height) > maxDimension) {
            maxDimension.toFloat() / maxOf(raw.width, raw.height).toFloat()
        } else 1f

        return if (scale < 1f) {
            val matrix = Matrix().apply { postScale(scale, scale) }
            val scaled = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (scaled != raw) raw.recycle()
            scaled
        } else {
            raw
        }
    }
}
