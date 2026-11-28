package com.oneshinycoin.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.oneshinycoin.app.R
import com.oneshinycoin.app.data.transfer.DatabaseTransferPayload
import com.oneshinycoin.app.data.transfer.TransferMode
import com.oneshinycoin.app.domain.model.*
import com.oneshinycoin.app.ui.components.*
import com.oneshinycoin.app.ui.theme.GlowAmber
import com.oneshinycoin.app.ui.theme.NeonBlue
import com.oneshinycoin.app.ui.theme.NeonCyan
import com.oneshinycoin.app.ui.viewmodel.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun MainFinanceScreen(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedSubTab by viewModel.selectedSubTab.collectAsState()
    val totalBalance by viewModel.totalAllAccountsBalance.collectAsState()
    val currency by viewModel.currency.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val geminiApiKey by viewModel.geminiApiKey.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val pendingReceiptCount by viewModel.pendingReceiptCount.collectAsState()
    val receiptScanState by viewModel.receiptScanState.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()

    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showAddTxDialog by remember { mutableStateOf(false) }
    var quickAddCategoryName by remember { mutableStateOf<String?>(null) }
    var quickAddSubcategoryName by remember { mutableStateOf<String?>(null) }
    var quickAddIsIncome by remember { mutableStateOf(false) }

    var showVoiceDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var sendDataState by remember { mutableStateOf<Pair<TransferMode, DatabaseTransferPayload>?>(null) }
    var showReceiveDialog by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var showReceiptPickerForTx by remember { mutableStateOf<Pair<Boolean, FinanceTransaction?>>(false to null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var activeReceiptTargetTx by remember { mutableStateOf<FinanceTransaction?>(null) }
    var viewingReceiptPhoto by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(4500)
            viewModel.clearStatusBanner()
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.startReceiptAnalysis(context, uri, activeReceiptTargetTx)
        }
    }

    val launchCameraCapture = {
        try {
            val cacheDir = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }
            val photoFile = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "com.oneshinycoin.app.provider", photoFile)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(context, "Не удалось открыть камеру: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "Нужен доступ к камере для фото чека", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.startReceiptAnalysis(context, uri, activeReceiptTargetTx)
        }
    }

    val openReceiptPicker: (FinanceTransaction?) -> Unit = { target ->
        activeReceiptTargetTx = target
        showReceiptPickerForTx = true to target
    }

    Scaffold(
        topBar = {
            FinanceTopHeader(
                totalBalance = totalBalance,
                currency = currency,
                pendingReceiptCount = pendingReceiptCount,
                onOpenSettings = { showSettingsDialog = true },
                onOpenPendingReceipts = { viewModel.setSubTab(FinanceSubTab.OPERATIONS) }
            )
        },
        floatingActionButton = {
            when (selectedSubTab) {
                FinanceSubTab.ACCOUNTS -> {
                    FloatingActionButton(
                        onClick = { showAddAccountDialog = true },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить счет", tint = Color.White)
                    }
                }
                FinanceSubTab.CATEGORIES, FinanceSubTab.OPERATIONS -> {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = { openReceiptPicker(null) },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = "Сканировать чек", modifier = Modifier.size(20.dp))
                        }

                        FloatingActionButton(
                            onClick = { showVoiceDialog = true },
                            shape = CircleShape,
                            containerColor = GlowAmber,
                            contentColor = Color(0xFF090D16)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Голосовой ввод")
                        }

                        FloatingActionButton(
                            onClick = {
                                quickAddCategoryName = null
                                quickAddSubcategoryName = null
                                quickAddIsIncome = false
                                showAddTxDialog = true
                            },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Добавить операцию")
                        }
                    }
                }
                FinanceSubTab.OVERVIEW -> {
                    FloatingActionButton(
                        onClick = { showVoiceDialog = true },
                        shape = CircleShape,
                        containerColor = GlowAmber,
                        contentColor = Color(0xFF090D16)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = "Голосовой ввод")
                    }
                }
            }
        },
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            FinanceTopTabBar(
                selectedTab = selectedSubTab,
                onTabSelected = { viewModel.setSubTab(it) }
            )

            AnimatedVisibility(visible = statusBanner != null) {
                statusBanner?.let { msg ->
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .clickable { viewModel.clearStatusBanner() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = selectedSubTab,
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(animationSpec = tween(220, easing = FastOutSlowInEasing)) { w -> (w * 0.1f * direction).toInt() } +
                        fadeIn(animationSpec = tween(220)))
                        .togetherWith(
                            slideOutHorizontally(animationSpec = tween(180, easing = FastOutSlowInEasing)) { w -> (-w * 0.1f * direction).toInt() } +
                                fadeOut(animationSpec = tween(180))
                        )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .clipToBounds(),
                label = "finance_subtab"
            ) { tab ->
                when (tab) {
                    FinanceSubTab.ACCOUNTS -> FinanceAccountsTab(
                        viewModel = viewModel,
                        currency = currency,
                        onAddAccountClick = { showAddAccountDialog = true }
                    )
                    FinanceSubTab.CATEGORIES -> FinanceCategoriesTab(
                        viewModel = viewModel,
                        currency = currency,
                        onCategoryActionClick = { catName, subName, isInc ->
                            quickAddCategoryName = catName
                            quickAddSubcategoryName = subName
                            quickAddIsIncome = isInc
                            showAddTxDialog = true
                        },
                        onAttachReceiptClick = { tx -> openReceiptPicker(tx) }
                    )
                    FinanceSubTab.OPERATIONS -> FinanceOperationsTab(
                        viewModel = viewModel,
                        currency = currency,
                        onAddTransactionClick = {
                            quickAddCategoryName = null
                            quickAddSubcategoryName = null
                            quickAddIsIncome = false
                            showAddTxDialog = true
                        },
                        onVoiceClick = { showVoiceDialog = true },
                        onAttachReceiptClick = { tx -> openReceiptPicker(tx) },
                        onViewReceiptClick = { path -> viewingReceiptPhoto = path }
                    )
                    FinanceSubTab.OVERVIEW -> FinanceOverviewTab(
                        viewModel = viewModel,
                        currency = currency
                    )
                }
            }
        }
    }

    // --- Диалоги ---

    if (showAddAccountDialog) {
        AddAccountDialog(
            currency = currency,
            onDismiss = { showAddAccountDialog = false },
            onSave = { acc ->
                viewModel.saveAccount(acc)
                showAddAccountDialog = false
            }
        )
    }

    if (showAddTxDialog) {
        AddTransactionDialog(
            accounts = accounts,
            currency = currency,
            onDismiss = { showAddTxDialog = false },
            onSave = { tx ->
                viewModel.saveTransaction(tx)
                showAddTxDialog = false
            },
            initialCategory = quickAddCategoryName,
            initialSubcategory = quickAddSubcategoryName,
            initialIsIncome = quickAddIsIncome
        )
    }

    if (showVoiceDialog) {
        VoiceInputDialog(
            accounts = accounts,
            currency = currency,
            onDismiss = { showVoiceDialog = false },
            onSaveOnly = { parsed, accName ->
                viewModel.saveVoiceTransaction(parsed, accName)
                showVoiceDialog = false
            },
            onSaveAndAttachReceipt = { parsed, accName ->
                val savedTx = viewModel.saveVoiceTransaction(parsed, accName)
                showVoiceDialog = false
                openReceiptPicker(savedTx)
            }
        )
    }

    if (showReceiptPickerForTx.first) {
        ReceiptSourcePickerDialog(
            targetTx = showReceiptPickerForTx.second,
            currency = currency,
            onPickCamera = {
                showReceiptPickerForTx = false to null
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (granted) launchCameraCapture() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            },
            onPickGallery = {
                showReceiptPickerForTx = false to null
                galleryLauncher.launch("image/*")
            },
            onDismiss = { showReceiptPickerForTx = false to null }
        )
    }

    when (val state = receiptScanState) {
        is ReceiptScanState.Analyzing -> ReceiptAnalyzingDialog()
        is ReceiptScanState.ReviewReady -> {
            ReceiptReviewDialog(
                photoPath = state.photoPath,
                analysis = state.result,
                targetTx = state.targetTx,
                accounts = accounts,
                currency = currency,
                onConfirm = { items, storeName, date, accName ->
                    viewModel.confirmReceiptDistribution(
                        confirmedItems = items,
                        photoPath = state.photoPath,
                        storeName = storeName,
                        date = date,
                        accountName = accName,
                        targetTx = state.targetTx
                    )
                },
                onDismiss = { viewModel.dismissReceiptScan() }
            )
        }
        is ReceiptScanState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissReceiptScan() },
                title = { Text("Ошибка анализа чека", fontWeight = FontWeight.Bold) },
                text = { Text(state.message) },
                confirmButton = {
                    Button(onClick = { viewModel.dismissReceiptScan() }) {
                        Text("Понятно")
                    }
                }
            )
        }
        ReceiptScanState.Idle -> {}
    }

    if (showSettingsDialog) {
        SettingsDialog(
            currentCurrency = currency,
            currentThemeMode = themeMode,
            currentGeminiKey = geminiApiKey,
            onCurrencyChange = { viewModel.setCurrency(it) },
            onThemeModeChange = { viewModel.setThemeMode(it) },
            onGeminiKeyChange = { viewModel.setGeminiApiKey(it) },
            onTransferToDevice = {
                showSettingsDialog = false
                coroutineScope.launch {
                    val payload = viewModel.prepareTransferPayload(TransferMode.REPLACE_DEVICE)
                    sendDataState = TransferMode.REPLACE_DEVICE to payload
                }
            },
            onShareWithUser = {
                showSettingsDialog = false
                coroutineScope.launch {
                    val payload = viewModel.prepareTransferPayload(TransferMode.MERGE_USER)
                    sendDataState = TransferMode.MERGE_USER to payload
                }
            },
            onReceiveData = {
                showSettingsDialog = false
                showReceiveDialog = true
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    sendDataState?.let { (mode, payload) ->
        SendDataDialog(
            mode = mode,
            payload = payload,
            onDismiss = { sendDataState = null }
        )
    }

    if (showReceiveDialog) {
        ReceiveDataDialog(
            onConfirmImport = { payload, mode ->
                viewModel.applyImportedPayload(payload, mode)
                showReceiveDialog = false
            },
            onDismiss = { showReceiveDialog = false }
        )
    }

    viewingReceiptPhoto?.let { path ->
        ReceiptPhotoViewerDialog(photoPath = path, onDismiss = { viewingReceiptPhoto = null })
    }
}

@Composable
fun FinanceTopHeader(
    totalBalance: Double,
    currency: AppCurrency,
    pendingReceiptCount: Int,
    onOpenSettings: () -> Unit,
    onOpenPendingReceipts: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = GlowAmber.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, GlowAmber),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.MonetizationOn, contentDescription = null, tint = GlowAmber, modifier = Modifier.size(22.dp))
                    }
                }
                if (pendingReceiptCount > 0) {
                    Surface(
                        onClick = onOpenPendingReceipts,
                        shape = RoundedCornerShape(12.dp),
                        color = GlowAmber.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, GlowAmber.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "📷 $pendingReceiptCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = GlowAmber,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "One Shiny Coin • Все счета",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val balanceColor = if (totalBalance < 0) Color(0xFFEF4444) else if (totalBalance > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                Text(
                    text = formatMoney(totalBalance, currency, showSign = true),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = balanceColor
                )
            }

            IconButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Настройки",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FinanceTopTabBar(
    selectedTab: FinanceSubTab,
    onTabSelected: (FinanceSubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    TabRow(
        selectedTabIndex = selectedTab.ordinal,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary,
        indicator = { tabPositions ->
            LedTabIndicator(
                tabPositions = tabPositions,
                selectedTabIndex = selectedTab.ordinal,
                horizontalPadding = 12.dp,
                primaryColor = NeonBlue,
                glowColor = NeonCyan
            )
        },
        modifier = modifier
    ) {
        FinanceSubTab.entries.forEach { tab ->
            val isSelected = selectedTab == tab
            val icon = when (tab) {
                FinanceSubTab.ACCOUNTS -> Icons.Default.AccountBalanceWallet
                FinanceSubTab.CATEGORIES -> Icons.Default.PieChart
                FinanceSubTab.OPERATIONS -> Icons.AutoMirrored.Filled.ReceiptLong
                FinanceSubTab.OVERVIEW -> Icons.Default.InsertChart
            }
            Tab(
                selected = isSelected,
                onClick = { onTabSelected(tab) },
                text = {
                    Text(
                        text = tab.title,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.title,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
    }
}

// --------------------------------------------------------------------------------------
// Селектор периодов
// --------------------------------------------------------------------------------------

fun getPeriodBadgeAndLabel(
    periodType: FinancePeriodType,
    calendar: Calendar,
    customRangeStart: Long?,
    customRangeEnd: Long?
): Pair<String, String> {
    val locale = Locale("ru")
    return when (periodType) {
        FinancePeriodType.YEAR -> {
            val year = calendar.get(Calendar.YEAR)
            val days = if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) "366" else "365"
            days to "$year ГОД"
        }
        FinancePeriodType.MONTH -> {
            val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH).toString()
            daysInMonth to SimpleDateFormat("LLLL yyyy", locale).format(calendar.time).uppercase(locale)
        }
        FinancePeriodType.WEEK -> {
            val weekStart = (calendar.clone() as Calendar).apply {
                firstDayOfWeek = Calendar.MONDAY
                set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            }
            val weekEnd = (weekStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
            val monthStr = SimpleDateFormat("MMM", locale).format(weekEnd.time).replace(".", "")
            "7" to "${weekStart.get(Calendar.DAY_OF_MONTH)} – ${weekEnd.get(Calendar.DAY_OF_MONTH)} ${monthStr.uppercase(locale)}"
        }
        FinancePeriodType.TODAY -> {
            val today = Calendar.getInstance()
            "1" to "${today.get(Calendar.DAY_OF_MONTH)} ${SimpleDateFormat("MMMM", locale).format(today.time).uppercase(locale)}"
        }
        FinancePeriodType.DAY -> {
            "1" to "${calendar.get(Calendar.DAY_OF_MONTH)} ${SimpleDateFormat("MMMM", locale).format(calendar.time).uppercase(locale)}"
        }
        FinancePeriodType.ALL_TIME -> "∞" to "ВСЕ ВРЕМЯ"
        FinancePeriodType.RANGE -> {
            if (customRangeStart != null && customRangeEnd != null) {
                val fmt = SimpleDateFormat("dd.MM.yy", locale)
                "..." to "${fmt.format(Date(customRangeStart))} – ${fmt.format(Date(customRangeEnd))}"
            } else "..." to "ДИАПАЗОН"
        }
    }
}

@Composable
fun FinancePeriodSelectorBar(
    calendar: Calendar,
    periodType: FinancePeriodType,
    customRangeStart: Long?,
    customRangeEnd: Long?,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onOpenPeriodMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (badgeText, labelText) = remember(calendar, periodType, customRangeStart, customRangeEnd) {
        getPeriodBadgeAndLabel(periodType, calendar, customRangeStart, customRangeEnd)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPreviousPeriod, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.KeyboardDoubleArrowLeft, contentDescription = "Предыдущий период")
        }

        Surface(
            onClick = onOpenPeriodMenu,
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFFEDE9FE),
            border = BorderStroke(1.dp, Color(0xFFC7D2FE).copy(alpha = 0.8f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF0F172A)) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E1B4B)
                )
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Выбрать период", tint = Color(0xFF1E1B4B), modifier = Modifier.size(18.dp))
            }
        }

        IconButton(onClick = onNextPeriod, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.KeyboardDoubleArrowRight, contentDescription = "Следующий период")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancePeriodModalSheet(
    selectedPeriod: FinancePeriodType,
    calendar: Calendar,
    onSelectPeriod: (FinancePeriodType) -> Unit,
    onPickSpecificDay: () -> Unit,
    onPickDateRange: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Период",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = onPickDateRange,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выбрать диапазон дат", fontWeight = FontWeight.SemiBold)
            }
            val pairs = listOf(
                FinancePeriodType.ALL_TIME to FinancePeriodType.DAY,
                FinancePeriodType.WEEK to FinancePeriodType.TODAY,
                FinancePeriodType.YEAR to FinancePeriodType.MONTH
            )
            pairs.forEach { (left, right) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(left, right).forEach { p ->
                        val selected = selectedPeriod == p
                        Surface(
                            onClick = {
                                if (p == FinancePeriodType.DAY) {
                                    onPickSpecificDay()
                                } else {
                                    onSelectPeriod(p)
                                    onDismiss()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) Color(0xFFEDE9FE) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) BorderStroke(1.5.dp, Color(0xFF818CF8)) else null,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = p.title,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color(0xFF1E1B4B) else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DateRangePickerDialog(
    initialStartMs: Long?,
    initialEndMs: Long?,
    onDismiss: () -> Unit,
    onApplyRange: (Long, Long) -> Unit
) {
    val sdf = remember { SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()) }
    var startDateText by remember { mutableStateOf(sdf.format(Date(initialStartMs ?: System.currentTimeMillis()))) }
    var endDateText by remember { mutableStateOf(sdf.format(Date(initialEndMs ?: System.currentTimeMillis()))) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Выбрать диапазон дат", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                DatePickerField(value = startDateText, onValueChange = { startDateText = it }, label = "Начало периода")
                DatePickerField(value = endDateText, onValueChange = { endDateText = it }, label = "Конец периода")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = {
                        val s = runCatching { sdf.parse(startDateText) }.getOrNull()
                        val e = runCatching { sdf.parse(endDateText) }.getOrNull()
                        if (s != null && e != null) {
                            val sCal = Calendar.getInstance().apply {
                                time = s
                                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
                            }
                            val eCal = Calendar.getInstance().apply {
                                time = e
                                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
                            }
                            onApplyRange(sCal.timeInMillis, eCal.timeInMillis)
                        }
                        onDismiss()
                    }) { Text("Применить") }
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------------
// ВКЛАДКА 1: СЧЕТА
// --------------------------------------------------------------------------------------

@Composable
fun FinanceAccountsTab(
    viewModel: FinanceViewModel,
    currency: AppCurrency,
    onAddAccountClick: () -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()
    val balances by viewModel.accountBalances.collectAsState()
    val totalBalance by viewModel.totalAllAccountsBalance.collectAsState()
    var editingAccount by remember { mutableStateOf<FinanceAccount?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Счета", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = NeonBlue)
            val bColor = if (totalBalance < 0) Color(0xFFEF4444) else if (totalBalance > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
            Text(formatMoney(totalBalance, currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = bColor)
        }

        accounts.forEach { account ->
            val bal = balances[account.accountId] ?: account.initialBalance
            AccountItemCard(account = account, balance = bal, currency = currency, onClick = { editingAccount = account })
        }

        OutlinedButton(
            onClick = onAddAccountClick,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Добавить карту или счет", fontWeight = FontWeight.SemiBold)
        }
    }

    editingAccount?.let { acc ->
        EditAccountDialog(
            account = acc,
            currency = currency,
            onDismiss = { editingAccount = null },
            onSave = { updated ->
                viewModel.saveAccount(updated)
                editingAccount = null
            },
            onDelete = {
                viewModel.deleteAccount(acc.accountId)
                editingAccount = null
            }
        )
    }
}

@Composable
fun AccountItemCard(
    account: FinanceAccount,
    balance: Double,
    currency: AppCurrency,
    onClick: () -> Unit
) {
    val isCard = account.type == AccountType.CARD
    val iconBg = if (isCard) Color(0xFF5B6CE1) else Color(0xFF10B981)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = iconBg, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isCard) Icons.Default.CreditCard else Icons.Default.AccountBalanceWallet,
                            contentDescription = account.name,
                            tint = Color.White
                        )
                    }
                }
                Column {
                    Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Начальный баланс: ${formatMoney(account.initialBalance, currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val bColor = if (balance < 0) Color(0xFFEF4444) else if (balance > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
            Text(formatMoney(balance, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = bColor)
        }
    }
}

// --------------------------------------------------------------------------------------
// ВКЛАДКА 2: КАТЕГОРИИ (Кольцевая диаграмма-донат + пузырьки вокруг)
// --------------------------------------------------------------------------------------

@Composable
fun FinanceCategoriesTab(
    viewModel: FinanceViewModel,
    currency: AppCurrency,
    onCategoryActionClick: (catName: String, subName: String?, isIncome: Boolean) -> Unit,
    onAttachReceiptClick: (FinanceTransaction) -> Unit
) {
    val selectedCalendar by viewModel.selectedCalendar.collectAsState()
    val selectedPeriod by viewModel.selectedPeriodType.collectAsState()
    val customRangeStart by viewModel.customRangeStart.collectAsState()
    val customRangeEnd by viewModel.customRangeEnd.collectAsState()
    val isIncomeMode by viewModel.isIncomeCategoryMode.collectAsState()
    val expenseSummaries by viewModel.expenseCategoriesSummary.collectAsState()
    val incomeSummaries by viewModel.incomeCategoriesSummary.collectAsState()
    val periodExpense by viewModel.periodTotalExpense.collectAsState()
    val periodIncome by viewModel.periodTotalIncome.collectAsState()

    var activeDetailSummary by remember { mutableStateOf<CategorySummary?>(null) }
    var showPeriodModalSheet by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val openSpecificDayPicker = {
        android.app.DatePickerDialog(
            context,
            R.style.Theme_OneShinyCoin_DatePicker,
            { _, year, month, day -> viewModel.selectDate(year, month, day) },
            selectedCalendar.get(Calendar.YEAR),
            selectedCalendar.get(Calendar.MONTH),
            selectedCalendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 140.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FinancePeriodSelectorBar(
            calendar = selectedCalendar,
            periodType = selectedPeriod,
            customRangeStart = customRangeStart,
            customRangeEnd = customRangeEnd,
            onPreviousPeriod = { viewModel.previousPeriod() },
            onNextPeriod = { viewModel.nextPeriod() },
            onOpenPeriodMenu = { showPeriodModalSheet = true }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val summaries = if (isIncomeMode) incomeSummaries else expenseSummaries

        CategoriesAroundDonutLayout(
            summaries = summaries,
            isIncomeMode = isIncomeMode,
            expenseTotal = periodExpense,
            incomeTotal = periodIncome,
            currency = currency,
            onClickCenter = { viewModel.toggleCategoryMode() },
            onCategoryClick = { activeDetailSummary = it }
        )
    }

    if (showPeriodModalSheet) {
        FinancePeriodModalSheet(
            selectedPeriod = selectedPeriod,
            calendar = selectedCalendar,
            onSelectPeriod = { viewModel.setPeriodType(it) },
            onPickSpecificDay = {
                showPeriodModalSheet = false
                openSpecificDayPicker()
            },
            onPickDateRange = {
                showPeriodModalSheet = false
                showDateRangeDialog = true
            },
            onDismiss = { showPeriodModalSheet = false }
        )
    }

    if (showDateRangeDialog) {
        DateRangePickerDialog(
            initialStartMs = customRangeStart,
            initialEndMs = customRangeEnd,
            onDismiss = { showDateRangeDialog = false },
            onApplyRange = { s, e -> viewModel.selectCustomRange(s, e) }
        )
    }

    activeDetailSummary?.let { summary ->
        CategoryDetailDialog(
            summary = summary,
            isIncome = isIncomeMode,
            currency = currency,
            onDismiss = { activeDetailSummary = null },
            onQuickAdd = { subName ->
                val cat = summary.definition.name
                val inc = isIncomeMode
                activeDetailSummary = null
                onCategoryActionClick(cat, subName, inc)
            },
            onAttachReceipt = { tx ->
                activeDetailSummary = null
                onAttachReceiptClick(tx)
            }
        )
    }
}

@Composable
fun CategoriesAroundDonutLayout(
    summaries: List<CategorySummary>,
    isIncomeMode: Boolean,
    expenseTotal: Double,
    incomeTotal: Double,
    currency: AppCurrency,
    onClickCenter: () -> Unit,
    onCategoryClick: (CategorySummary) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Ряд 1: 4 категории сверху
        val topItems = summaries.take(4)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            topItems.forEach { item ->
                CategoryBubbleItem(summary = item, currency = currency, onClick = { onCategoryClick(item) }, modifier = Modifier.weight(1f))
            }
            repeat((4 - topItems.size).coerceAtLeast(0)) { Spacer(modifier = Modifier.weight(1f)) }
        }

        // Ряд 2: 2 слева | Донат в центре | 2 справа
        val leftItems = summaries.drop(4).take(2)
        val rightItems = summaries.drop(6).take(2)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                leftItems.getOrNull(0)?.let { CategoryBubbleItem(it, currency, onClick = { onCategoryClick(it) }) } ?: Spacer(Modifier.size(52.dp))
                leftItems.getOrNull(1)?.let { CategoryBubbleItem(it, currency, onClick = { onCategoryClick(it) }) } ?: Spacer(Modifier.size(52.dp))
            }

            DonutCenterSelector(
                isIncomeMode = isIncomeMode,
                expenseTotal = expenseTotal,
                incomeTotal = incomeTotal,
                summaries = summaries,
                currency = currency,
                onClickCenter = onClickCenter,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                rightItems.getOrNull(0)?.let { CategoryBubbleItem(it, currency, onClick = { onCategoryClick(it) }) } ?: Spacer(Modifier.size(52.dp))
                rightItems.getOrNull(1)?.let { CategoryBubbleItem(it, currency, onClick = { onCategoryClick(it) }) } ?: Spacer(Modifier.size(52.dp))
            }
        }

        // Ряд 3: Оставшиеся категории снизу
        val remainingItems = summaries.drop(8)
        if (remainingItems.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                remainingItems.forEach { item ->
                    CategoryBubbleItem(summary = item, currency = currency, onClick = { onCategoryClick(item) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun DonutCenterSelector(
    isIncomeMode: Boolean,
    expenseTotal: Double,
    incomeTotal: Double,
    summaries: List<CategorySummary>,
    currency: AppCurrency,
    onClickCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val modeTitle = if (isIncomeMode) "Доходы" else "Расходы"
    val displayAmount = if (isIncomeMode) incomeTotal else expenseTotal
    val altAmount = if (isIncomeMode) expenseTotal else incomeTotal
    val activeCategories = remember(summaries, displayAmount) { summaries.filter { it.totalAmount > 0 } }

    Box(
        modifier = modifier
            .size(188.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClickCenter() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(188.dp)) {
            val strokeWidth = 13.dp.toPx()
            val halfStroke = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(halfStroke, halfStroke)

            if (activeCategories.isEmpty() || displayAmount <= 0.0) {
                drawArc(
                    color = Color(0xFF334155),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )
            } else if (activeCategories.size == 1) {
                drawArc(
                    color = parseHexColor(activeCategories.first().definition.colorHex),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )
            } else {
                val gap = 5f
                val available = 360f - activeCategories.size * gap
                var angle = -90f
                activeCategories.forEach { cat ->
                    val sweep = ((cat.totalAmount / displayAmount) * available).toFloat()
                    drawArc(
                        color = parseHexColor(cat.definition.colorHex),
                        startAngle = angle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    angle += sweep + gap
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(14.dp)) {
            Text(modeTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = formatMoney(displayAmount, currency),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = if (isIncomeMode) Color(0xFF10B981) else Color(0xFFE11D48)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = formatMoney(altAmount, currency),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isIncomeMode) Color(0xFFE11D48) else Color(0xFF10B981)
            )
            Text(
                text = "нажмите для смены",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun CategoryBubbleItem(
    summary: CategorySummary,
    currency: AppCurrency,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val def = summary.definition
    val icon = getCategoryIcon(def.name, def.iconName)
    val color = parseHexColor(def.colorHex)
    val hasAmount = summary.totalAmount > 0
    val pendingCount = summary.transactions.count { it.needsReceiptSplit }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Text(
            text = def.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box {
            Surface(
                shape = CircleShape,
                color = if (hasAmount) color else color.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, color.copy(alpha = if (hasAmount) 0.9f else 0.4f)),
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = def.name,
                        tint = if (hasAmount) Color.White else color,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }
            if (pendingCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = GlowAmber,
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.TopEnd)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$pendingCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF090D16)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = formatMoney(summary.totalAmount, currency),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (hasAmount) FontWeight.Bold else FontWeight.Normal,
            color = if (hasAmount) color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1
        )
    }
}

// --------------------------------------------------------------------------------------
// ВКЛАДКА 3: ОПЕРАЦИИ
// --------------------------------------------------------------------------------------

@Composable
fun FinanceOperationsTab(
    viewModel: FinanceViewModel,
    currency: AppCurrency,
    onAddTransactionClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onAttachReceiptClick: (FinanceTransaction) -> Unit,
    onViewReceiptClick: (String) -> Unit
) {
    val selectedCalendar by viewModel.selectedCalendar.collectAsState()
    val selectedPeriod by viewModel.selectedPeriodType.collectAsState()
    val customRangeStart by viewModel.customRangeStart.collectAsState()
    val customRangeEnd by viewModel.customRangeEnd.collectAsState()
    val periodTransactions by viewModel.periodTransactions.collectAsState()
    val startBalance by viewModel.monthStartBalance.collectAsState()
    val endBalance by viewModel.monthEndBalance.collectAsState()

    var onlyPendingReceipt by remember { mutableStateOf(false) }
    var showPeriodModalSheet by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }

    val pendingCount = periodTransactions.count { it.needsReceiptSplit }
    val displayedTransactions = if (onlyPendingReceipt) {
        periodTransactions.filter { it.needsReceiptSplit }
    } else {
        periodTransactions
    }

    val context = LocalContext.current
    val openSpecificDayPicker = {
        android.app.DatePickerDialog(
            context,
            R.style.Theme_OneShinyCoin_DatePicker,
            { _, year, month, day -> viewModel.selectDate(year, month, day) },
            selectedCalendar.get(Calendar.YEAR),
            selectedCalendar.get(Calendar.MONTH),
            selectedCalendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FinancePeriodSelectorBar(
            calendar = selectedCalendar,
            periodType = selectedPeriod,
            customRangeStart = customRangeStart,
            customRangeEnd = customRangeEnd,
            onPreviousPeriod = { viewModel.previousPeriod() },
            onNextPeriod = { viewModel.nextPeriod() },
            onOpenPeriodMenu = { showPeriodModalSheet = true }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Начальный баланс", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatMoney(startBalance, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Конечный баланс", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatMoney(endBalance, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (pendingCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !onlyPendingReceipt,
                    onClick = { onlyPendingReceipt = false },
                    label = { Text("Все (${periodTransactions.size})") }
                )
                FilterChip(
                    selected = onlyPendingReceipt,
                    onClick = { onlyPendingReceipt = true },
                    label = { Text("📷 Ждут чек ($pendingCount)") }
                )
            }
        }

        if (displayedTransactions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = "Операций за выбранный период пока нет.\nНажмите 🎤 и скажите «АТБ 200 грн»!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onVoiceClick,
                            colors = ButtonDefaults.buttonColors(containerColor = GlowAmber, contentColor = Color(0xFF090D16)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Голосом", fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(onClick = onAddTransactionClick, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Вручную")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedTransactions, key = { it.txId }) { tx ->
                    TransactionItemRow(
                        tx = tx,
                        currency = currency,
                        onAttachReceipt = { onAttachReceiptClick(tx) },
                        onViewReceipt = { onViewReceiptClick(tx.receiptPhotoPath) },
                        onDelete = { viewModel.deleteTransaction(tx.txId) }
                    )
                }
            }
        }
    }

    if (showPeriodModalSheet) {
        FinancePeriodModalSheet(
            selectedPeriod = selectedPeriod,
            calendar = selectedCalendar,
            onSelectPeriod = { viewModel.setPeriodType(it) },
            onPickSpecificDay = {
                showPeriodModalSheet = false
                openSpecificDayPicker()
            },
            onPickDateRange = {
                showPeriodModalSheet = false
                showDateRangeDialog = true
            },
            onDismiss = { showPeriodModalSheet = false }
        )
    }

    if (showDateRangeDialog) {
        DateRangePickerDialog(
            initialStartMs = customRangeStart,
            initialEndMs = customRangeEnd,
            onDismiss = { showDateRangeDialog = false },
            onApplyRange = { s, e -> viewModel.selectCustomRange(s, e) }
        )
    }
}

@Composable
fun TransactionItemRow(
    tx: FinanceTransaction,
    currency: AppCurrency,
    onAttachReceipt: () -> Unit,
    onViewReceipt: () -> Unit,
    onDelete: () -> Unit
) {
    val isIncome = tx.type == TransactionType.INCOME
    val amountColor = if (isIncome) Color(0xFF10B981) else Color(0xFFEF4444)
    val sign = if (isIncome) "+" else "-"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (tx.needsReceiptSplit) 1.5.dp else 1.dp,
            color = if (tx.needsReceiptSplit) GlowAmber.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isIncome) Color(0xFF10B981).copy(alpha = 0.15f) else NeonBlue.copy(alpha = 0.15f),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = getCategoryIcon(tx.categoryName, ""),
                                contentDescription = null,
                                tint = if (isIncome) Color(0xFF10B981) else NeonBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(tx.categoryName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text(
                                    text = tx.accountName,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                            if (tx.source == "VOICE") {
                                Text("🎤", style = MaterialTheme.typography.labelSmall)
                            } else if (tx.source == "RECEIPT") {
                                Text("🧾", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        val subText = listOf(tx.description, tx.subcategory)
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(" • ")
                        if (subText.isNotBlank()) {
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(tx.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$sign${formatMoney(tx.amount, currency)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = amountColor
                    )
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Кнопка прикрепления чека (особенно заметная для записей в "Другие" / ожидает чек)
            if (tx.needsReceiptSplit || (tx.receiptPhotoPath.isBlank() && tx.categoryName == FinanceConstants.CATEGORY_OTHER_EXPENSE)) {
                OutlinedButton(
                    onClick = onAttachReceipt,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, GlowAmber),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = GlowAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Прикрепить чек и распределить по категориям", style = MaterialTheme.typography.labelMedium, color = GlowAmber, fontWeight = FontWeight.Bold)
                }
            } else if (tx.receiptPhotoPath.isNotBlank() && File(tx.receiptPhotoPath).exists()) {
                TextButton(
                    onClick = onViewReceipt,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Посмотреть фото чека", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------------
// ВКЛАДКА 4: ОБЗОР
// --------------------------------------------------------------------------------------

@Composable
fun FinanceOverviewTab(
    viewModel: FinanceViewModel,
    currency: AppCurrency
) {
    val selectedCalendar by viewModel.selectedCalendar.collectAsState()
    val selectedPeriod by viewModel.selectedPeriodType.collectAsState()
    val customRangeStart by viewModel.customRangeStart.collectAsState()
    val customRangeEnd by viewModel.customRangeEnd.collectAsState()
    val periodExpense by viewModel.periodTotalExpense.collectAsState()
    val periodIncome by viewModel.periodTotalIncome.collectAsState()
    val periodNet = periodIncome - periodExpense
    val periodTxs by viewModel.periodTransactions.collectAsState()
    val expenseSummaries by viewModel.expenseCategoriesSummary.collectAsState()
    val incomeSummaries by viewModel.incomeCategoriesSummary.collectAsState()
    val dailyExpenses by viewModel.dailyExpenses.collectAsState()
    val dailyIncomes by viewModel.dailyIncomes.collectAsState()

    var showExpenses by remember { mutableStateOf(true) }
    var showPeriodModalSheet by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val openSpecificDayPicker = {
        android.app.DatePickerDialog(
            context,
            R.style.Theme_OneShinyCoin_DatePicker,
            { _, year, month, day -> viewModel.selectDate(year, month, day) },
            selectedCalendar.get(Calendar.YEAR),
            selectedCalendar.get(Calendar.MONTH),
            selectedCalendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        FinancePeriodSelectorBar(
            calendar = selectedCalendar,
            periodType = selectedPeriod,
            customRangeStart = customRangeStart,
            customRangeEnd = customRangeEnd,
            onPreviousPeriod = { viewModel.previousPeriod() },
            onNextPeriod = { viewModel.nextPeriod() },
            onOpenPeriodMenu = { showPeriodModalSheet = true }
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("Баланс за период", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = formatMoney(periodNet, currency, showSign = true),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (periodNet >= 0) Color(0xFF10B981) else Color(0xFFEF4444)
            )
            Text("Операций: ${periodTxs.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { showExpenses = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (showExpenses) Color(0xFFEC4899) else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (showExpenses) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Расходы", style = MaterialTheme.typography.labelMedium)
                    Text(formatMoney(periodExpense, currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = { showExpenses = false },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (!showExpenses) Color(0xFF10B981) else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (!showExpenses) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Доходы", style = MaterialTheme.typography.labelMedium)
                    Text(formatMoney(periodIncome, currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                MonthlyActivityChart(
                    data = if (showExpenses) dailyExpenses else dailyIncomes,
                    barColor = if (showExpenses) Color(0xFFEC4899) else Color(0xFF10B981),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(125.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("1", "8", "15", "22", "30").forEach {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        val activeTotal = if (showExpenses) periodExpense else periodIncome
        val maxDays = selectedCalendar.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OverviewStatCard("День (сред.)", formatMoney(activeTotal / maxDays, currency), Modifier.weight(1f))
            OverviewStatCard("Неделя (сред.)", formatMoney(activeTotal / 4.0, currency), Modifier.weight(1f))
            OverviewStatCard("Период", formatMoney(activeTotal, currency), Modifier.weight(1f))
        }

        val activeSummaries = (if (showExpenses) expenseSummaries else incomeSummaries)
            .filter { it.totalAmount > 0 }
            .sortedByDescending { it.totalAmount }

        if (activeSummaries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (showExpenses) "Структура расходов" else "Структура доходов",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                activeSummaries.forEach { CategoryProgressBarRow(summary = it, currency = currency) }
            }
        }
    }

    if (showPeriodModalSheet) {
        FinancePeriodModalSheet(
            selectedPeriod = selectedPeriod,
            calendar = selectedCalendar,
            onSelectPeriod = { viewModel.setPeriodType(it) },
            onPickSpecificDay = {
                showPeriodModalSheet = false
                openSpecificDayPicker()
            },
            onPickDateRange = {
                showPeriodModalSheet = false
                showDateRangeDialog = true
            },
            onDismiss = { showPeriodModalSheet = false }
        )
    }

    if (showDateRangeDialog) {
        DateRangePickerDialog(
            initialStartMs = customRangeStart,
            initialEndMs = customRangeEnd,
            onDismiss = { showDateRangeDialog = false },
            onApplyRange = { s, e -> viewModel.selectCustomRange(s, e) }
        )
    }
}

@Composable
fun MonthlyActivityChart(
    data: Map<Int, Double>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val maxVal = (data.values.maxOrNull() ?: 0.0).coerceAtLeast(10.0)
    Canvas(modifier = modifier) {
        val barWidth = (size.width / 34f).coerceAtLeast(4f)
        for (i in 0..3) {
            val y = size.height * (i / 3f)
            drawLine(Color.LightGray.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        data.forEach { (day, amount) ->
            if (amount > 0) {
                val barH = ((amount / maxVal).toFloat() * (size.height - 8f)).coerceAtLeast(4f)
                val x = (day - 1) * (size.width / 31f)
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
    }
}

@Composable
fun OverviewStatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
fun CategoryProgressBarRow(summary: CategorySummary, currency: AppCurrency) {
    val def = summary.definition
    val color = parseHexColor(def.colorHex)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(shape = CircleShape, color = color.copy(alpha = 0.15f), modifier = Modifier.size(38.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(getCategoryIcon(def.name, def.iconName), contentDescription = def.name, tint = color, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(def.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(formatMoney(summary.totalAmount, currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { (summary.percentage / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = color,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(String.format(Locale.US, "%.1f%%", summary.percentage), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// --------------------------------------------------------------------------------------
// ДИАЛОГИ: Детали категории, Добавление операции, Добавление/редактирование счёта
// --------------------------------------------------------------------------------------

@Composable
fun CategoryDetailDialog(
    summary: CategorySummary,
    isIncome: Boolean,
    currency: AppCurrency,
    onDismiss: () -> Unit,
    onQuickAdd: (subcategoryName: String?) -> Unit,
    onAttachReceipt: (FinanceTransaction) -> Unit
) {
    val def = summary.definition
    val color = parseHexColor(def.colorHex)
    val pendingTxs = summary.transactions.filter { it.needsReceiptSplit || (def.name == FinanceConstants.CATEGORY_OTHER_EXPENSE && it.receiptPhotoPath.isBlank()) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = CircleShape, color = color.copy(alpha = 0.15f), modifier = Modifier.size(46.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(getCategoryIcon(def.name, def.iconName), contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(def.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Итого за период: ${formatMoney(summary.totalAmount, currency)}", style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                // Если в категории (особенно «Другие») есть записи без чека — даем прикрепить чек прямо отсюда!
                if (pendingTxs.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "Записи, к которым можно прикрепить чек:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = GlowAmber
                    )
                    pendingTxs.forEach { tx ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = GlowAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, GlowAmber.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tx.description.ifBlank { tx.categoryName }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                    Text("${formatMoney(tx.amount, currency)} • ${tx.date}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = { onAttachReceipt(tx) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = GlowAmber, contentColor = Color(0xFF090D16)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Чек", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text("Подкатегории:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                def.subcategories.forEach { sub ->
                    val subAmount = summary.subcategoryAmounts[sub] ?: 0.0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onQuickAdd(sub) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
                            Text(sub, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = formatMoney(subAmount, currency),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (subAmount > 0) FontWeight.Bold else FontWeight.Normal,
                                color = if (subAmount > 0) color else MaterialTheme.colorScheme.outline
                            )
                            Icon(Icons.Default.AddCircleOutline, contentDescription = "Записать", tint = color, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Button(
                    onClick = { onQuickAdd(null) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = color),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isIncome) "Записать доход" else "Записать расход", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionDialog(
    accounts: List<FinanceAccount>,
    currency: AppCurrency,
    onDismiss: () -> Unit,
    onSave: (FinanceTransaction) -> Unit,
    initialCategory: String? = null,
    initialSubcategory: String? = null,
    initialIsIncome: Boolean = false
) {
    var isIncome by remember { mutableStateOf(initialIsIncome) }
    var selectedAccountName by remember { mutableStateOf(accounts.firstOrNull { it.isDefault }?.name ?: accounts.firstOrNull()?.name ?: "Карта") }
    val availableCategories = if (isIncome) FinanceConstants.DEFAULT_INCOME_CATEGORIES else FinanceConstants.DEFAULT_EXPENSE_CATEGORIES
    var selectedCategoryDef by remember { mutableStateOf(availableCategories.find { it.name == initialCategory } ?: availableCategories.first()) }
    var selectedSubcategory by remember { mutableStateOf(initialSubcategory ?: selectedCategoryDef.subcategories.firstOrNull().orEmpty()) }
    var amountStr by remember { mutableStateOf("") }
    var dateStr by remember { mutableStateOf(SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())) }
    var notes by remember { mutableStateOf("") }

    var accountDropdownOpen by remember { mutableStateOf(false) }
    var categoryDropdownOpen by remember { mutableStateOf(false) }
    var subcategoryDropdownOpen by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Новая операция", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            isIncome = false
                            selectedCategoryDef = FinanceConstants.DEFAULT_EXPENSE_CATEGORIES.first()
                            selectedSubcategory = selectedCategoryDef.subcategories.firstOrNull().orEmpty()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isIncome) Color(0xFFEC4899) else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (!isIncome) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) { Text("Расход", fontWeight = FontWeight.Bold) }

                    Button(
                        onClick = {
                            isIncome = true
                            selectedCategoryDef = FinanceConstants.DEFAULT_INCOME_CATEGORIES.first()
                            selectedSubcategory = selectedCategoryDef.subcategories.firstOrNull().orEmpty()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isIncome) Color(0xFF10B981) else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isIncome) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) { Text("Доход", fontWeight = FontWeight.Bold) }
                }

                ExposedDropdownMenuBox(expanded = accountDropdownOpen, onExpandedChange = { accountDropdownOpen = !accountDropdownOpen }) {
                    OutlinedTextField(
                        value = selectedAccountName, onValueChange = {}, readOnly = true,
                        label = { Text("Счет") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountDropdownOpen) },
                        shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = accountDropdownOpen, onDismissRequest = { accountDropdownOpen = false }) {
                        accounts.forEach { acc ->
                            DropdownMenuItem(text = { Text(acc.name) }, onClick = { selectedAccountName = acc.name; accountDropdownOpen = false })
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = categoryDropdownOpen, onExpandedChange = { categoryDropdownOpen = !categoryDropdownOpen }) {
                    OutlinedTextField(
                        value = selectedCategoryDef.name, onValueChange = {}, readOnly = true,
                        label = { Text("Категория") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryDropdownOpen) },
                        shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = categoryDropdownOpen, onDismissRequest = { categoryDropdownOpen = false }) {
                        availableCategories.forEach { def ->
                            DropdownMenuItem(
                                text = { Text(def.name) },
                                onClick = {
                                    selectedCategoryDef = def
                                    selectedSubcategory = def.subcategories.firstOrNull().orEmpty()
                                    categoryDropdownOpen = false
                                }
                            )
                        }
                    }
                }

                if (selectedCategoryDef.subcategories.isNotEmpty()) {
                    ExposedDropdownMenuBox(expanded = subcategoryDropdownOpen, onExpandedChange = { subcategoryDropdownOpen = !subcategoryDropdownOpen }) {
                        OutlinedTextField(
                            value = selectedSubcategory, onValueChange = {}, readOnly = true,
                            label = { Text("Подкатегория") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = subcategoryDropdownOpen) },
                            shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(expanded = subcategoryDropdownOpen, onDismissRequest = { subcategoryDropdownOpen = false }) {
                            selectedCategoryDef.subcategories.forEach { sub ->
                                DropdownMenuItem(text = { Text(sub) }, onClick = { selectedSubcategory = sub; subcategoryDropdownOpen = false })
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Сумма (${currency.symbol}) *") },
                    placeholder = { Text("Например, 250") },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                DatePickerField(value = dateStr, onValueChange = { dateStr = it }, label = "Дата операции")

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Описание / магазин") },
                    singleLine = true,
                    shape = AppTextFieldShape,
                    colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amt = amountStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                            if (amt > 0) {
                                onSave(
                                    FinanceTransaction(
                                        date = dateStr,
                                        type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE,
                                        categoryName = selectedCategoryDef.name,
                                        subcategory = selectedSubcategory,
                                        accountName = selectedAccountName,
                                        amount = amt,
                                        currency = currency.code,
                                        description = notes.trim(),
                                        source = "MANUAL",
                                        needsReceiptSplit = !isIncome && selectedCategoryDef.name == FinanceConstants.CATEGORY_OTHER_EXPENSE
                                    )
                                )
                            }
                        },
                        enabled = (amountStr.replace(',', '.').toDoubleOrNull() ?: 0.0) > 0,
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Сохранить", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun AddAccountDialog(
    currency: AppCurrency,
    onDismiss: () -> Unit,
    onSave: (FinanceAccount) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(AccountType.CARD) }
    var initialBalanceStr by remember { mutableStateOf("0") }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Новый счет или карта", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedType == AccountType.CARD, onClick = { selectedType = AccountType.CARD }, label = { Text("Карта") })
                    FilterChip(selected = selectedType == AccountType.CASH, onClick = { selectedType = AccountType.CASH }, label = { Text("Наличные") })
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Название *") }, placeholder = { Text("Напр. Монобанк") },
                    singleLine = true, shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = initialBalanceStr, onValueChange = { initialBalanceStr = it },
                    label = { Text("Начальный баланс (${currency.symbol})") },
                    singleLine = true, shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSave(
                                    FinanceAccount(
                                        name = name.trim(),
                                        type = selectedType,
                                        initialBalance = initialBalanceStr.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                        colorHex = if (selectedType == AccountType.CARD) "#5B6CE1" else "#10B981"
                                    )
                                )
                            }
                        },
                        enabled = name.isNotBlank()
                    ) { Text("Создать") }
                }
            }
        }
    }
}

@Composable
fun EditAccountDialog(
    account: FinanceAccount,
    currency: AppCurrency,
    onDismiss: () -> Unit,
    onSave: (FinanceAccount) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(account.name) }
    var initialBalanceStr by remember { mutableStateOf(String.format(Locale.US, "%.0f", account.initialBalance)) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Настройки счета", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true, shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = initialBalanceStr, onValueChange = { initialBalanceStr = it },
                    label = { Text("Начальный баланс (${currency.symbol})") },
                    singleLine = true, shape = AppTextFieldShape, colors = whiteTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    if (!account.isDefault) {
                        TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFEF4444))) {
                            Text("Удалить")
                        }
                    } else Spacer(Modifier.width(8.dp))
                    Row {
                        TextButton(onClick = onDismiss) { Text("Отмена") }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = {
                            onSave(account.copy(name = name.trim().ifBlank { account.name }, initialBalance = initialBalanceStr.replace(',', '.').toDoubleOrNull() ?: 0.0))
                        }) { Text("Сохранить") }
                    }
                }
            }
        }
    }
}
