package com.oneshinycoin.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.oneshinycoin.app.data.receipt.ReceiptAnalyzer
import com.oneshinycoin.app.data.repository.AppPreferencesRepository
import com.oneshinycoin.app.data.repository.FinanceRepository
import com.oneshinycoin.app.data.transfer.DatabaseTransferPayload
import com.oneshinycoin.app.data.transfer.TransferMode
import com.oneshinycoin.app.domain.model.*
import com.oneshinycoin.app.domain.parser.ParsedVoiceCommand
import com.oneshinycoin.app.domain.parser.VoiceExpenseParser
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

enum class FinanceSubTab(val title: String) {
    ACCOUNTS("Счета"),
    CATEGORIES("Категории"),
    OPERATIONS("Операции"),
    OVERVIEW("Обзор")
}

enum class FinancePeriodType(val title: String) {
    YEAR("Год"),
    MONTH("Месяц"),
    WEEK("Неделя"),
    DAY("День"),
    TODAY("Сегодня"),
    ALL_TIME("Все время"),
    RANGE("Диапазон")
}

data class CategorySummary(
    val definition: FinanceCategoryDefinition,
    val totalAmount: Double,
    val percentage: Float,
    val subcategoryAmounts: Map<String, Double>,
    val transactions: List<FinanceTransaction> = emptyList()
)

sealed class ReceiptScanState {
    object Idle : ReceiptScanState()
    data class Analyzing(val photoPath: String, val targetTx: FinanceTransaction?) : ReceiptScanState()
    data class ReviewReady(
        val photoPath: String,
        val result: ReceiptAnalysisResult,
        val targetTx: FinanceTransaction?
    ) : ReceiptScanState()
    data class Error(val message: String) : ReceiptScanState()
}

class FinanceViewModel(
    private val repository: FinanceRepository,
    private val prefs: AppPreferencesRepository
) : ViewModel() {

    val currency: StateFlow<AppCurrency> = prefs.currency
    val themeMode: StateFlow<String> = prefs.themeMode
    val geminiApiKey: StateFlow<String> = prefs.geminiApiKey

    val accounts: StateFlow<List<FinanceAccount>> = repository.getAllAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<FinanceTransaction>> = repository.getAllTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedSubTab = MutableStateFlow(FinanceSubTab.CATEGORIES)
    val selectedSubTab: StateFlow<FinanceSubTab> = _selectedSubTab.asStateFlow()

    private val _selectedPeriodType = MutableStateFlow(FinancePeriodType.MONTH)
    val selectedPeriodType: StateFlow<FinancePeriodType> = _selectedPeriodType.asStateFlow()

    private val _selectedCalendar = MutableStateFlow(Calendar.getInstance())
    val selectedCalendar: StateFlow<Calendar> = _selectedCalendar.asStateFlow()

    private val _customRangeStart = MutableStateFlow<Long?>(null)
    val customRangeStart: StateFlow<Long?> = _customRangeStart.asStateFlow()

    private val _customRangeEnd = MutableStateFlow<Long?>(null)
    val customRangeEnd: StateFlow<Long?> = _customRangeEnd.asStateFlow()

    private val _isIncomeCategoryMode = MutableStateFlow(false)
    val isIncomeCategoryMode: StateFlow<Boolean> = _isIncomeCategoryMode.asStateFlow()

    private val _receiptScanState = MutableStateFlow<ReceiptScanState>(ReceiptScanState.Idle)
    val receiptScanState: StateFlow<ReceiptScanState> = _receiptScanState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultAccounts()
        }
    }

    fun setCurrency(newCurrency: AppCurrency) = prefs.setCurrency(newCurrency)
    fun setThemeMode(mode: String) = prefs.setThemeMode(mode)
    fun setGeminiApiKey(key: String) = prefs.setGeminiApiKey(key)

    fun setSubTab(tab: FinanceSubTab) {
        _selectedSubTab.value = tab
    }

    fun toggleCategoryMode() {
        _isIncomeCategoryMode.value = !_isIncomeCategoryMode.value
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun setPeriodType(type: FinancePeriodType) {
        _selectedPeriodType.value = type
        if (type == FinancePeriodType.TODAY) {
            _selectedCalendar.value = Calendar.getInstance()
        }
    }

    fun selectDate(year: Int, month: Int, day: Int) {
        val cal = (_selectedCalendar.value.clone() as Calendar).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
        }
        _selectedCalendar.value = cal
        _selectedPeriodType.value = FinancePeriodType.DAY
    }

    fun selectCustomRange(startMs: Long, endMs: Long) {
        _customRangeStart.value = startMs
        _customRangeEnd.value = endMs
        _selectedPeriodType.value = FinancePeriodType.RANGE
    }

    fun previousPeriod() {
        val cal = (_selectedCalendar.value.clone() as Calendar)
        when (_selectedPeriodType.value) {
            FinancePeriodType.YEAR -> cal.add(Calendar.YEAR, -1)
            FinancePeriodType.MONTH -> cal.add(Calendar.MONTH, -1)
            FinancePeriodType.WEEK -> cal.add(Calendar.WEEK_OF_YEAR, -1)
            FinancePeriodType.DAY, FinancePeriodType.TODAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                _selectedPeriodType.value = FinancePeriodType.DAY
            }
            FinancePeriodType.ALL_TIME, FinancePeriodType.RANGE -> {}
        }
        _selectedCalendar.value = cal
    }

    fun nextPeriod() {
        val cal = (_selectedCalendar.value.clone() as Calendar)
        when (_selectedPeriodType.value) {
            FinancePeriodType.YEAR -> cal.add(Calendar.YEAR, 1)
            FinancePeriodType.MONTH -> cal.add(Calendar.MONTH, 1)
            FinancePeriodType.WEEK -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            FinancePeriodType.DAY, FinancePeriodType.TODAY -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                _selectedPeriodType.value = FinancePeriodType.DAY
            }
            FinancePeriodType.ALL_TIME, FinancePeriodType.RANGE -> {}
        }
        _selectedCalendar.value = cal
    }

    private fun parseDate(dateStr: String): Calendar? {
        if (dateStr.isBlank()) return null
        val formats = listOf("dd.MM.yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "d.M.yyyy")
        for (fmt in formats) {
            try {
                val d = SimpleDateFormat(fmt, Locale.getDefault()).parse(dateStr)
                if (d != null) {
                    return Calendar.getInstance().apply { time = d }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    val accountBalances: StateFlow<Map<String, Double>> = combine(accounts, transactions) { accList, txList ->
        val balances = mutableMapOf<String, Double>()
        for (acc in accList) {
            var b = acc.initialBalance
            for (tx in txList.filter { it.accountName.equals(acc.name, ignoreCase = true) }) {
                if (tx.type == TransactionType.INCOME) b += tx.amount else b -= tx.amount
            }
            balances[acc.accountId] = b
        }
        balances
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val totalAllAccountsBalance: StateFlow<Double> = accountBalances.map { it.values.sum() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val pendingReceiptCount: StateFlow<Int> = transactions.map { list ->
        list.count { it.needsReceiptSplit }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val periodTransactions: StateFlow<List<FinanceTransaction>> = combine(
        transactions,
        selectedCalendar,
        selectedPeriodType,
        customRangeStart,
        customRangeEnd
    ) { txList, cal, periodType, rangeStart, rangeEnd ->
        val targetYear = cal.get(Calendar.YEAR)
        val targetMonth = cal.get(Calendar.MONTH)
        val targetDay = cal.get(Calendar.DAY_OF_MONTH)

        val weekStartCal = (cal.clone() as Calendar).apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val weekEndCal = (weekStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 7) }
        val todayCal = Calendar.getInstance()

        txList.filter { tx ->
            val txCal = parseDate(tx.date) ?: return@filter periodType == FinancePeriodType.ALL_TIME
            when (periodType) {
                FinancePeriodType.ALL_TIME -> true
                FinancePeriodType.YEAR -> txCal.get(Calendar.YEAR) == targetYear
                FinancePeriodType.MONTH -> txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
                FinancePeriodType.WEEK -> !txCal.before(weekStartCal) && txCal.before(weekEndCal)
                FinancePeriodType.TODAY ->
                    txCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
                        txCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR)
                FinancePeriodType.DAY ->
                    txCal.get(Calendar.YEAR) == targetYear &&
                        txCal.get(Calendar.MONTH) == targetMonth &&
                        txCal.get(Calendar.DAY_OF_MONTH) == targetDay
                FinancePeriodType.RANGE -> {
                    val txTime = txCal.timeInMillis
                    txTime in (rangeStart ?: Long.MIN_VALUE)..(rangeEnd ?: Long.MAX_VALUE)
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val periodTotalExpense: StateFlow<Double> = periodTransactions.map { list ->
        list.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val periodTotalIncome: StateFlow<Double> = periodTransactions.map { list ->
        list.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val monthStartBalance: StateFlow<Double> = combine(accounts, transactions, selectedCalendar) { accList, txList, cal ->
        val startCal = (cal.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val initialSum = accList.sumOf { it.initialBalance }
        var priorNet = 0.0
        for (tx in txList) {
            val txCal = parseDate(tx.date)
            if (txCal != null && txCal.before(startCal)) {
                if (tx.type == TransactionType.INCOME) priorNet += tx.amount else priorNet -= tx.amount
            }
        }
        initialSum + priorNet
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val monthEndBalance: StateFlow<Double> = combine(monthStartBalance, periodTotalIncome, periodTotalExpense) { start, inc, exp ->
        start + inc - exp
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val expenseCategoriesSummary: StateFlow<List<CategorySummary>> = combine(periodTransactions, periodTotalExpense) { txList, totalExp ->
        val expTxs = txList.filter { it.type == TransactionType.EXPENSE }
        FinanceConstants.DEFAULT_EXPENSE_CATEGORIES.map { def ->
            val matched = expTxs.filter { it.categoryName.equals(def.name, ignoreCase = true) }
            val catTotal = matched.sumOf { it.amount }
            val pct = if (totalExp > 0) ((catTotal / totalExp) * 100f).toFloat() else 0f
            val subMap = mutableMapOf<String, Double>()
            for (sub in def.subcategories) {
                subMap[sub] = matched.filter { it.subcategory.equals(sub, ignoreCase = true) }.sumOf { it.amount }
            }
            CategorySummary(
                definition = def,
                totalAmount = catTotal,
                percentage = pct,
                subcategoryAmounts = subMap,
                transactions = matched
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incomeCategoriesSummary: StateFlow<List<CategorySummary>> = combine(periodTransactions, periodTotalIncome) { txList, totalInc ->
        val incTxs = txList.filter { it.type == TransactionType.INCOME }
        FinanceConstants.DEFAULT_INCOME_CATEGORIES.map { def ->
            val matched = incTxs.filter { it.categoryName.equals(def.name, ignoreCase = true) }
            val catTotal = matched.sumOf { it.amount }
            val pct = if (totalInc > 0) ((catTotal / totalInc) * 100f).toFloat() else 0f
            val subMap = mutableMapOf<String, Double>()
            for (sub in def.subcategories) {
                subMap[sub] = matched.filter { it.subcategory.equals(sub, ignoreCase = true) }.sumOf { it.amount }
            }
            CategorySummary(
                definition = def,
                totalAmount = catTotal,
                percentage = pct,
                subcategoryAmounts = subMap,
                transactions = matched
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dailyExpenses: StateFlow<Map<Int, Double>> = combine(periodTransactions, selectedCalendar) { txList, cal ->
        val map = mutableMapOf<Int, Double>()
        for (d in 1..cal.getActualMaximum(Calendar.DAY_OF_MONTH)) map[d] = 0.0
        for (tx in txList.filter { it.type == TransactionType.EXPENSE }) {
            parseDate(tx.date)?.let { c ->
                val day = c.get(Calendar.DAY_OF_MONTH)
                map[day] = (map[day] ?: 0.0) + tx.amount
            }
        }
        map
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val dailyIncomes: StateFlow<Map<Int, Double>> = combine(periodTransactions, selectedCalendar) { txList, cal ->
        val map = mutableMapOf<Int, Double>()
        for (d in 1..cal.getActualMaximum(Calendar.DAY_OF_MONTH)) map[d] = 0.0
        for (tx in txList.filter { it.type == TransactionType.INCOME }) {
            parseDate(tx.date)?.let { c ->
                val day = c.get(Calendar.DAY_OF_MONTH)
                map[day] = (map[day] ?: 0.0) + tx.amount
            }
        }
        map
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // --- Accounts & Transactions ---

    fun saveAccount(account: FinanceAccount) {
        viewModelScope.launch { repository.saveAccount(account) }
    }

    fun deleteAccount(accountId: String) {
        viewModelScope.launch { repository.deleteAccount(accountId) }
    }

    fun saveTransaction(tx: FinanceTransaction) {
        viewModelScope.launch { repository.saveTransaction(tx) }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch { repository.deleteTransaction(txId) }
    }

    // --- Voice Input ---

    fun parseVoiceText(spokenText: String): ParsedVoiceCommand = VoiceExpenseParser.parse(spokenText)

    fun saveVoiceTransaction(
        parsed: ParsedVoiceCommand,
        accountName: String,
        date: String = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
    ): FinanceTransaction {
        val tx = FinanceTransaction(
            date = date,
            type = parsed.type,
            categoryName = parsed.categoryName,
            subcategory = parsed.subcategory,
            accountName = accountName,
            amount = parsed.amount,
            currency = currency.value.code,
            description = parsed.description,
            source = "VOICE",
            needsReceiptSplit = parsed.needsReceiptSplit
        )
        viewModelScope.launch {
            repository.saveTransaction(tx)
            _statusBanner.value = if (tx.needsReceiptSplit) {
                "Записано «${tx.description}» (${String.format(Locale.US, "%.0f", tx.amount)} ${currency.value.symbol}) в «Другие». Прикрепите чек для распределения!"
            } else {
                "Записано голосом: ${tx.categoryName} (${String.format(Locale.US, "%.0f", tx.amount)} ${currency.value.symbol})"
            }
        }
        return tx
    }

    // --- Receipt Photo Analysis & Confirmation ---

    fun startReceiptAnalysis(context: Context, imageUri: Uri, targetTx: FinanceTransaction? = null) {
        viewModelScope.launch {
            val savedPath = ReceiptAnalyzer.saveReceiptImageToInternalStorage(context, imageUri)
            if (savedPath == null) {
                _receiptScanState.value = ReceiptScanState.Error("Не удалось сохранить фото чека.")
                return@launch
            }
            _receiptScanState.value = ReceiptScanState.Analyzing(savedPath, targetTx)
            try {
                val result = ReceiptAnalyzer.analyzeReceipt(
                    context = context,
                    imageFilePath = savedPath,
                    geminiApiKey = geminiApiKey.value,
                    fallbackAmount = targetTx?.amount ?: 0.0,
                    fallbackTitle = targetTx?.description.orEmpty()
                )
                _receiptScanState.value = ReceiptScanState.ReviewReady(
                    photoPath = savedPath,
                    result = result,
                    targetTx = targetTx
                )
            } catch (e: Exception) {
                _receiptScanState.value = ReceiptScanState.Error("Ошибка анализа чека: ${e.message ?: "неизвестная ошибка"}")
            }
        }
    }

    fun dismissReceiptScan() {
        _receiptScanState.value = ReceiptScanState.Idle
    }

    /**
     * Подтверждение пользователем распределения позиций чека по категориям и подкатегориям.
     * Если чек был прикреплен к существующей записи (например "АТБ 200 грн" в "Других"),
     * исходная запись заменяется на распределенные транзакции.
     */
    fun confirmReceiptDistribution(
        confirmedItems: List<ParsedReceiptItem>,
        photoPath: String,
        storeName: String,
        date: String,
        accountName: String,
        targetTx: FinanceTransaction?
    ) {
        val validItems = confirmedItems.filter { it.amount > 0.0 }
        if (validItems.isEmpty()) {
            _receiptScanState.value = ReceiptScanState.Idle
            return
        }

        val finalDate = date.ifBlank {
            targetTx?.date?.ifBlank { null }
                ?: SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
        }
        val finalAccount = accountName.ifBlank {
            targetTx?.accountName?.ifBlank { null }
                ?: accounts.value.firstOrNull { it.isDefault }?.name
                ?: "Карта"
        }
        val now = System.currentTimeMillis()
        val newTxs = validItems.mapIndexed { idx, item ->
            val descPrefix = if (storeName.isNotBlank() && !item.title.contains(storeName, ignoreCase = true)) {
                "$storeName: ${item.title}"
            } else {
                item.title
            }
            FinanceTransaction(
                date = finalDate,
                type = item.type,
                categoryName = item.categoryName,
                subcategory = item.subcategory,
                accountName = finalAccount,
                amount = item.amount,
                currency = currency.value.code,
                description = descPrefix,
                source = "RECEIPT",
                receiptPhotoPath = photoPath,
                needsReceiptSplit = false,
                updatedAt = now + idx
            )
        }

        viewModelScope.launch {
            if (targetTx != null) {
                repository.replaceTransactionWithSplit(targetTx.txId, newTxs)
                _statusBanner.value = "Чек разобран: «${targetTx.description}» распределено на ${newTxs.size} поз."
            } else {
                repository.saveTransactions(newTxs)
                _statusBanner.value = "Чек сохранен: добавлено ${newTxs.size} поз. по категориям."
            }
            _receiptScanState.value = ReceiptScanState.Idle
        }
    }

    // --- Перенос базы на другое устройство и объединение с другим пользователем ---

    suspend fun prepareTransferPayload(mode: TransferMode): DatabaseTransferPayload {
        return repository.buildTransferPayload(currency.value.code, mode)
    }

    fun applyImportedPayload(payload: DatabaseTransferPayload, mode: TransferMode) {
        viewModelScope.launch {
            val stats = if (mode == TransferMode.REPLACE_DEVICE) {
                if (payload.currencyCode.isNotBlank()) {
                    prefs.setCurrency(AppCurrency.fromCode(payload.currencyCode))
                }
                repository.applyReplaceImport(payload)
            } else {
                repository.applyMergeImport(payload)
            }
            _statusBanner.value = if (stats.mode == TransferMode.REPLACE_DEVICE) {
                "База перенесена: ${stats.accountsAdded} счетов, ${stats.transactionsAdded} операций."
            } else {
                "Базы объединены: +${stats.transactionsAdded} новых операций" +
                    if (stats.accountsAdded > 0) ", +${stats.accountsAdded} счетов" else ""
            }
        }
    }
}

class FinanceViewModelFactory(
    private val repository: FinanceRepository,
    private val prefs: AppPreferencesRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FinanceViewModel::class.java)) {
            return FinanceViewModel(repository, prefs) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
