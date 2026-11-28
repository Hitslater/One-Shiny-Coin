package com.oneshinycoin.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.oneshinycoin.app.data.receipt.ReceiptAnalyzer
import com.oneshinycoin.app.domain.model.*
import com.oneshinycoin.app.domain.parser.ParsedVoiceCommand
import com.oneshinycoin.app.domain.parser.VoiceExpenseParser
import com.oneshinycoin.app.ui.components.*
import com.oneshinycoin.app.ui.theme.GlowAmber
import com.oneshinycoin.app.ui.theme.NeonBlue
import com.oneshinycoin.app.ui.theme.NeonCyan
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Диалог голосового ввода операции.
 * Поддерживает микрофон (Android RecognizerIntent) и ручную правку фразы.
 * Пример: "АТБ 200 грн" -> попадает в категорию "Другие" (ожидает чек).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceInputDialog(
    accounts: List<FinanceAccount>,
    currency: AppCurrency,
    onDismiss: () -> Unit,
    onSaveOnly: (ParsedVoiceCommand, String) -> Unit,
    onSaveAndAttachReceipt: (ParsedVoiceCommand, String) -> Unit
) {
    var spokenText by remember { mutableStateOf("") }
    var voiceError by remember { mutableStateOf<String?>(null) }

    val defaultAccount = remember(accounts) {
        accounts.firstOrNull { it.isDefault }?.name ?: accounts.firstOrNull()?.name ?: "Карта"
    }
    var selectedAccount by remember { mutableStateOf(defaultAccount) }
    var accountDropdownOpen by remember { mutableStateOf(false) }

    val parsed = remember(spokenText) {
        if (spokenText.isNotBlank()) VoiceExpenseParser.parse(spokenText) else null
    }

    // Если голосом указали счет ("наличными" / "карта"), подставляем его автоматически
    LaunchedEffect(parsed?.accountHint) {
        parsed?.accountHint?.let { hint ->
            val match = accounts.firstOrNull { it.name.equals(hint, ignoreCase = true) }
            if (match != null) selectedAccount = match.name
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val recognized = matches?.firstOrNull().orEmpty()
            if (recognized.isNotBlank()) {
                spokenText = recognized
                voiceError = null
            }
        }
    }

    val launchVoiceRecognizer = {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите, например: «АТБ 200 грн»")
            }
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            voiceError = "Голосовой ввод недоступен на этом устройстве. Введите фразу текстом."
        }
    }

    // Автоматически запускаем прослушивание при открытии диалога
    LaunchedEffect(Unit) {
        launchVoiceRecognizer()
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = GlowAmber)
                        Text(
                            text = "Голосовая запись",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                // Большая кнопка микрофона
                Surface(
                    onClick = launchVoiceRecognizer,
                    shape = RoundedCornerShape(16.dp),
                    color = GlowAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, GlowAmber.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = GlowAmber,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Mic, contentDescription = "Говорить", tint = Color(0xFF090D16))
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Нажмите и скажите фразу",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Например: «АТБ 200 грн» или «Такси 120»",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (voiceError != null) {
                    Text(
                        text = voiceError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFEF4444)
                    )
                }

                OutlinedTextField(
                    value = spokenText,
                    onValueChange = { spokenText = it },
                    label = { Text("Распознанная фраза") },
                    placeholder = { Text("АТБ 200 грн") },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                // Выбор счёта
                ExposedDropdownMenuBox(
                    expanded = accountDropdownOpen,
                    onExpandedChange = { accountDropdownOpen = !accountDropdownOpen },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedAccount,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Счет") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountDropdownOpen) },
                        shape = AppTextFieldShape,
                        colors = whiteTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = accountDropdownOpen,
                        onDismissRequest = { accountDropdownOpen = false }
                    ) {
                        accounts.forEach { acc ->
                            DropdownMenuItem(
                                text = { Text(acc.name) },
                                onClick = {
                                    selectedAccount = acc.name
                                    accountDropdownOpen = false
                                }
                            )
                        }
                    }
                }

                // Карточка предпросмотра результата парсинга
                if (parsed != null) {
                    val isIncome = parsed.type == TransactionType.INCOME
                    val accent = if (isIncome) Color(0xFF10B981) else if (parsed.needsReceiptSplit) GlowAmber else NeonBlue
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = parsed.description,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (parsed.amount > 0) {
                                        (if (isIncome) "+" else "-") + formatMoney(parsed.amount, currency)
                                    } else "Сумма не найдена",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (parsed.amount <= 0) Color(0xFFEF4444) else if (isIncome) Color(0xFF10B981) else Color(0xFFE11D48)
                                )
                            }
                            Text(
                                text = "Категория: ${parsed.categoryName}" +
                                    if (parsed.subcategory.isNotBlank()) " • ${parsed.subcategory}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (parsed.needsReceiptSplit) {
                                Text(
                                    text = "Попадёт в «Другие» — вы сможете прикрепить чек сейчас или позже, чтобы распределить по категориям.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GlowAmber
                                )
                            }
                        }
                    }
                }

                val canSave = parsed != null && parsed.amount > 0.0

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { parsed?.let { onSaveOnly(it, selectedAccount) } },
                        enabled = canSave,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Сохранить запись", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { parsed?.let { onSaveAndAttachReceipt(it, selectedAccount) } },
                        enabled = canSave,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Сохранить и прикрепить чек")
                    }
                }
            }
        }
    }
}

/**
 * Выбор источника фото чека: Камера или Галерея
 */
@Composable
fun ReceiptSourcePickerDialog(
    targetTx: FinanceTransaction?,
    currency: AppCurrency,
    onPickCamera: () -> Unit,
    onPickGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (targetTx != null) "Прикрепить чек к записи" else "Сканировать чек",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (targetTx != null) {
                    Text(
                        text = "«${targetTx.description.ifBlank { targetTx.categoryName }}» на ${formatMoney(targetTx.amount, currency)} — приложение разберёт чек и предложит распределение по категориям.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Сфотографируйте чек или выберите фото из галереи. Приложение распознает позиции и покажет распределение на проверку.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = onPickCamera,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Сфотографировать чек", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onPickGallery,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Выбрать из галереи", fontWeight = FontWeight.SemiBold)
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Отмена")
                }
            }
        }
    }
}

@Composable
fun ReceiptAnalyzingDialog() {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(color = NeonCyan)
                Text(
                    text = "Анализируем чек...",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Распознаём позиции, суммы и подбираем категории",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Диалог проверки и подтверждения распределения чека по категориям и подкатегориям.
 * Пользователь видит сообщение-вопрос «Всё ли правильно распределено?», может изменить
 * категорию/подкатегорию/сумму любой позиции, добавить или удалить позицию и подтвердить.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptReviewDialog(
    photoPath: String,
    analysis: ReceiptAnalysisResult,
    targetTx: FinanceTransaction?,
    accounts: List<FinanceAccount>,
    currency: AppCurrency,
    onConfirm: (items: List<ParsedReceiptItem>, storeName: String, date: String, accountName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val editableItems = remember(analysis) {
        mutableStateListOf<ParsedReceiptItem>().apply { addAll(analysis.items) }
    }
    var storeName by remember { mutableStateOf(analysis.storeName.ifBlank { targetTx?.description.orEmpty() }) }
    var dateStr by remember {
        mutableStateOf(
            analysis.detectedDate.ifBlank {
                targetTx?.date?.ifBlank { null }
                    ?: SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
            }
        )
    }
    var selectedAccount by remember {
        mutableStateOf(
            targetTx?.accountName?.ifBlank { null }
                ?: accounts.firstOrNull { it.isDefault }?.name
                ?: accounts.firstOrNull()?.name
                ?: "Карта"
        )
    }
    var showFullPhoto by remember { mutableStateOf(false) }

    val itemsTotal = editableItems.sumOf { if (it.type == TransactionType.EXPENSE) it.amount else -it.amount }
    val originalAmount = targetTx?.amount ?: 0.0
    val remainder = if (targetTx != null) (originalAmount - editableItems.sumOf { it.amount }) else 0.0

    // Группировка по категориям для краткой сводки
    val groupedByCategory = editableItems
        .groupBy { it.categoryName }
        .mapValues { entry -> entry.value.sumOf { it.amount } }
        .entries
        .sortedByDescending { it.value }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 12.dp, vertical = 16.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Шапка
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Проверьте распределение",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Правильно ли приложение распределило чек по категориям?",
                            style = MaterialTheme.typography.bodySmall,
                            color = NeonCyan
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Прокручиваемое тело
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Бейдж движка + превью фото чека
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (photoPath.isNotBlank() && File(photoPath).exists()) {
                            AsyncImage(
                                model = File(photoPath),
                                contentDescription = "Фото чека",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showFullPhoto = true }
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (analysis.usedGeminiAi) Color(0xFF10B981).copy(alpha = 0.16f) else NeonBlue.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (analysis.usedGeminiAi) "✨ Gemini AI Vision" else "🇺🇦 Офлайн OCR (Кириллица)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (analysis.usedGeminiAi) Color(0xFF10B981) else NeonBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (analysis.note.isNotBlank()) {
                                Text(
                                    text = analysis.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Сверка с исходной голосовой записью (например "АТБ 200 грн")
                    if (targetTx != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GlowAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, GlowAmber.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Исходная запись: «${targetTx.description}» — ${formatMoney(originalAmount, currency)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Сумма позиций в чеке: ${formatMoney(editableItems.sumOf { it.amount }, currency)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (remainder > 1.0) {
                                    OutlinedButton(
                                        onClick = {
                                            editableItems.add(
                                                ParsedReceiptItem(
                                                    title = "Остаток по чеку",
                                                    amount = kotlin.math.round(remainder * 100.0) / 100.0,
                                                    categoryName = FinanceConstants.CATEGORY_OTHER_EXPENSE,
                                                    subcategory = "прочее"
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Добавить остаток (${formatMoney(remainder, currency)}) в «Другие»",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Магазин и дата
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = storeName,
                            onValueChange = { storeName = it },
                            label = { Text("Магазин") },
                            singleLine = true,
                            shape = AppTextFieldShape,
                            colors = whiteTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        DatePickerField(
                            value = dateStr,
                            onValueChange = { dateStr = it },
                            label = "Дата",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Сводка распределения по категориям
                    if (groupedByCategory.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Итоговое распределение (${editableItems.size} поз.):",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                groupedByCategory.forEach { (cat, sum) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cat, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            formatMoney(sum, currency),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Список редактируемых позиций чека
                    editableItems.forEachIndexed { index, item ->
                        ReceiptEditableItemCard(
                            item = item,
                            currency = currency,
                            onUpdate = { updated -> editableItems[index] = updated },
                            onDelete = { editableItems.removeAt(index) }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            editableItems.add(
                                ParsedReceiptItem(
                                    title = "Новая позиция",
                                    amount = 0.0,
                                    categoryName = "Продукты",
                                    subcategory = "супермаркет"
                                )
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Добавить позицию вручную")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Нижние кнопки подтверждения
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.4f)
                    ) {
                        Text("Отмена")
                    }
                    Button(
                        onClick = {
                            onConfirm(editableItems.toList(), storeName.trim(), dateStr, selectedAccount)
                        },
                        enabled = editableItems.any { it.amount > 0.0 },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier.weight(0.6f)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Всё верно (${formatMoney(kotlin.math.abs(itemsTotal), currency)})",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showFullPhoto && photoPath.isNotBlank()) {
        ReceiptPhotoViewerDialog(photoPath = photoPath, onDismiss = { showFullPhoto = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceiptEditableItemCard(
    item: ParsedReceiptItem,
    currency: AppCurrency,
    onUpdate: (ParsedReceiptItem) -> Unit,
    onDelete: () -> Unit
) {
    val isIncome = item.type == TransactionType.INCOME
    val categories = if (isIncome) FinanceConstants.DEFAULT_INCOME_CATEGORIES else FinanceConstants.DEFAULT_EXPENSE_CATEGORIES
    val currentDef = categories.find { it.name.equals(item.categoryName, ignoreCase = true) } ?: categories.last()

    var amountText by remember(item.id) {
        mutableStateOf(if (item.amount > 0) String.format(Locale.US, "%.2f", item.amount).removeSuffix(".00") else "")
    }
    var catMenuOpen by remember { mutableStateOf(false) }
    var subMenuOpen by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = item.title,
                    onValueChange = { onUpdate(item.copy(title = it)) },
                    label = { Text("Товар / услуга") },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { newVal ->
                        amountText = newVal
                        val parsed = newVal.replace(',', '.').toDoubleOrNull() ?: 0.0
                        onUpdate(item.copy(amount = parsed))
                    },
                    label = { Text(currency.symbol) },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.weight(0.75f)
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить", tint = Color(0xFFEF4444))
                }
            }

            // Переключатель Расход/Доход + Категория + Подкатегория
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !isIncome,
                    onClick = {
                        val def = FinanceConstants.DEFAULT_EXPENSE_CATEGORIES.first()
                        onUpdate(
                            item.copy(
                                type = TransactionType.EXPENSE,
                                categoryName = def.name,
                                subcategory = def.subcategories.firstOrNull().orEmpty()
                            )
                        )
                    },
                    label = { Text("Расход", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = isIncome,
                    onClick = {
                        val def = FinanceConstants.DEFAULT_INCOME_CATEGORIES.first()
                        onUpdate(
                            item.copy(
                                type = TransactionType.INCOME,
                                categoryName = def.name,
                                subcategory = def.subcategories.firstOrNull().orEmpty()
                            )
                        )
                    },
                    label = { Text("Доход", style = MaterialTheme.typography.labelSmall) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = catMenuOpen,
                    onExpandedChange = { catMenuOpen = !catMenuOpen },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = currentDef.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Категория") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catMenuOpen) },
                        singleLine = true,
                        shape = AppTextFieldShape,
                        colors = whiteTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = catMenuOpen,
                        onDismissRequest = { catMenuOpen = false }
                    ) {
                        categories.forEach { def ->
                            DropdownMenuItem(
                                text = { Text(def.name) },
                                onClick = {
                                    onUpdate(
                                        item.copy(
                                            categoryName = def.name,
                                            subcategory = def.subcategories.firstOrNull().orEmpty()
                                        )
                                    )
                                    catMenuOpen = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = subMenuOpen,
                    onExpandedChange = { subMenuOpen = !subMenuOpen },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = item.subcategory.ifBlank { currentDef.subcategories.firstOrNull().orEmpty() },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Подкатегория") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = subMenuOpen) },
                        singleLine = true,
                        shape = AppTextFieldShape,
                        colors = whiteTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = subMenuOpen,
                        onDismissRequest = { subMenuOpen = false }
                    ) {
                        currentDef.subcategories.forEach { sub ->
                            DropdownMenuItem(
                                text = { Text(sub) },
                                onClick = {
                                    onUpdate(item.copy(subcategory = sub))
                                    subMenuOpen = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReceiptPhotoViewerDialog(
    photoPath: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f))
        ) {
            AsyncImage(
                model = File(photoPath),
                contentDescription = "Фото чека",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = Color.White)
            }
        }
    }
}

@Composable
fun SettingsDialog(
    currentCurrency: AppCurrency,
    currentThemeMode: String,
    currentGeminiKey: String,
    onCurrencyChange: (AppCurrency) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onGeminiKeyChange: (String) -> Unit,
    onTransferToDevice: () -> Unit,
    onShareWithUser: () -> Unit,
    onReceiveData: () -> Unit,
    onDismiss: () -> Unit
) {
    var apiKeyDraft by remember { mutableStateOf(currentGeminiKey) }
    var keyTestStatus by remember { mutableStateOf<String?>(null) }
    var isTestingKey by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Настройки",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                // Валюта
                Text("Основная валюта", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppCurrency.entries.forEach { cur ->
                        val selected = cur == currentCurrency
                        FilterChip(
                            selected = selected,
                            onClick = { onCurrencyChange(cur) },
                            label = { Text(cur.code, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                }

                // Тема
                Text("Оформление", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("DARK" to "Тёмная", "LIGHT" to "Светлая", "SYSTEM" to "Система").forEach { (code, title) ->
                        val selected = currentThemeMode == code
                        FilterChip(
                            selected = selected,
                            onClick = { onThemeModeChange(code) },
                            label = { Text(title) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Опциональный Gemini API ключ
                Text(
                    text = "ИИ-анализ чеков (Gemini API — опционально)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Без ключа чеки разбираются офлайн на устройстве (ML Kit OCR). Если указать бесплатный ключ Gemini API, нейросеть максимально точно разберёт любые украинские/русские чеки и сокращения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = {
                        apiKeyDraft = it
                        keyTestStatus = null
                    },
                    label = { Text("Gemini / Vertex API Key") },
                    placeholder = { Text("AIza... или AQ....") },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (apiKeyDraft.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            isTestingKey = true
                            keyTestStatus = null
                            scope.launch {
                                val res = ReceiptAnalyzer.testGeminiApiKey(apiKeyDraft)
                                keyTestStatus = res.fold(
                                    onSuccess = { "✅ $it" },
                                    onFailure = { "❌ ${it.message}" }
                                )
                                isTestingKey = false
                            }
                        },
                        enabled = !isTestingKey,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isTestingKey) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Проверяем ключ...")
                        } else {
                            Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Проверить API ключ")
                        }
                    }
                }

                if (keyTestStatus != null) {
                    Text(
                        text = keyTestStatus!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (keyTestStatus!!.startsWith("✅")) Color(0xFF10B981) else Color(0xFFEF4444)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Передача и объединение данных по Wi-Fi / QR / файлу
                Text(
                    text = "Передача и объединение данных",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                OutlinedButton(
                    onClick = {
                        onGeminiKeyChange(apiKeyDraft)
                        onTransferToDevice()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Передать базу на другое устройство", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        onGeminiKeyChange(apiKeyDraft)
                        onShareWithUser()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Передать данные другому пользователю", fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = {
                        onGeminiKeyChange(apiKeyDraft)
                        onReceiveData()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Принять данные (QR / Wi-Fi / файл)", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        onGeminiKeyChange(apiKeyDraft)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сохранить настройки", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
