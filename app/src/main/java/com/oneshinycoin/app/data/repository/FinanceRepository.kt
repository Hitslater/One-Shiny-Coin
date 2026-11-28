package com.oneshinycoin.app.data.repository

import android.content.Context
import com.oneshinycoin.app.data.local.dao.FinanceAccountDao
import com.oneshinycoin.app.data.local.dao.FinanceDao
import com.oneshinycoin.app.data.local.entities.FinanceAccountEntity
import com.oneshinycoin.app.data.local.entities.FinanceEntity
import com.oneshinycoin.app.data.transfer.DatabaseTransferPayload
import com.oneshinycoin.app.data.transfer.ImportResultStats
import com.oneshinycoin.app.data.transfer.TransferMode
import com.oneshinycoin.app.domain.model.AccountType
import com.oneshinycoin.app.domain.model.AppCurrency
import com.oneshinycoin.app.domain.model.FinanceAccount
import com.oneshinycoin.app.domain.model.FinanceTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.io.File

class FinanceRepository(
    private val financeDao: FinanceDao,
    private val accountDao: FinanceAccountDao
) {
    fun getAllTransactions(): Flow<List<FinanceTransaction>> =
        financeDao.getAllTransactions().map { list -> list.map { it.toDomain() } }

    fun getAllAccounts(): Flow<List<FinanceAccount>> =
        accountDao.getAllAccounts().map { list -> list.map { it.toDomain() } }

    suspend fun ensureDefaultAccounts() {
        val existing = accountDao.getAllAccountsList()
        if (existing.isEmpty()) {
            val defaults = listOf(
                FinanceAccount(
                    accountId = "default_card",
                    name = "Карта",
                    type = AccountType.CARD,
                    initialBalance = 0.0,
                    isDefault = true,
                    colorHex = "#5B6CE1"
                ),
                FinanceAccount(
                    accountId = "default_cash",
                    name = "Наличные",
                    type = AccountType.CASH,
                    initialBalance = 0.0,
                    isDefault = false,
                    colorHex = "#10B981"
                )
            )
            accountDao.insertAll(defaults.map { FinanceAccountEntity.fromDomain(it) })
        }
    }

    suspend fun saveAccount(account: FinanceAccount) {
        accountDao.insertAccount(FinanceAccountEntity.fromDomain(account))
    }

    suspend fun deleteAccount(accountId: String) {
        accountDao.deleteById(accountId)
    }

    suspend fun saveTransaction(tx: FinanceTransaction) {
        financeDao.insertTransaction(FinanceEntity.fromDomain(tx))
    }

    suspend fun saveTransactions(txList: List<FinanceTransaction>) {
        financeDao.insertAll(txList.map { FinanceEntity.fromDomain(it) })
    }

    suspend fun deleteTransaction(txId: String) {
        financeDao.deleteById(txId)
    }

    suspend fun replaceTransactionWithSplit(originalTxId: String, newTransactions: List<FinanceTransaction>) {
        financeDao.replaceTransactionWithSplit(
            originalTxId = originalTxId,
            newTransactions = newTransactions.map { FinanceEntity.fromDomain(it) }
        )
    }

    // --- Экспорт / Перенос / Объединение баз ---

    suspend fun buildTransferPayload(currencyCode: String, mode: TransferMode): DatabaseTransferPayload {
        val accounts = accountDao.getAllAccountsList().map { it.toDomain() }
        val transactions = financeDao.getAllTransactionsList().map { it.toDomain() }
        return DatabaseTransferPayload(
            version = 1,
            appName = "One Shiny Coin",
            mode = mode.name,
            exportedAt = System.currentTimeMillis(),
            currencyCode = currencyCode,
            accounts = accounts,
            transactions = transactions
        )
    }

    /**
     * Полный перенос базы с другого устройства: заменяет счета и операции.
     */
    suspend fun applyReplaceImport(payload: DatabaseTransferPayload): ImportResultStats {
        val sanitizedTxs = payload.transactions.map { tx ->
            val validPhoto = if (tx.receiptPhotoPath.isNotBlank() && File(tx.receiptPhotoPath).exists()) {
                tx.receiptPhotoPath
            } else ""
            tx.copy(receiptPhotoPath = validPhoto)
        }
        val accountsToSave = if (payload.accounts.isNotEmpty()) {
            payload.accounts
        } else {
            accountDao.getAllAccountsList().map { it.toDomain() }
        }

        accountDao.replaceAllAccounts(accountsToSave.map { FinanceAccountEntity.fromDomain(it) })
        financeDao.replaceAllTransactions(sanitizedTxs.map { FinanceEntity.fromDomain(it) })
        ensureDefaultAccounts()

        return ImportResultStats(
            mode = TransferMode.REPLACE_DEVICE,
            accountsAdded = accountsToSave.size,
            transactionsAdded = sanitizedTxs.size,
            transactionsSkippedOrMerged = 0
        )
    }

    /**
     * Объединение данных с другим пользователем:
     * - Сохраняет все текущие счета и операции.
     * - Добавляет счета отправителя, которых нет по названию.
     * - Добавляет новые операции отправителя; при совпадении txId оставляет более свежую без дубликатов.
     */
    suspend fun applyMergeImport(payload: DatabaseTransferPayload): ImportResultStats {
        val localAccounts = accountDao.getAllAccountsList().map { it.toDomain() }
        val localAccountNames = localAccounts.map { it.name.trim().lowercase() }.toMutableSet()

        val newAccounts = mutableListOf<FinanceAccount>()
        for (incoming in payload.accounts) {
            val key = incoming.name.trim().lowercase()
            if (key.isNotBlank() && key !in localAccountNames) {
                newAccounts.add(incoming.copy(isDefault = false))
                localAccountNames.add(key)
            }
        }
        if (newAccounts.isNotEmpty()) {
            accountDao.insertAll(newAccounts.map { FinanceAccountEntity.fromDomain(it) })
        }

        val localTxById = financeDao.getAllTransactionsList()
            .associateBy { it.txId }

        val toInsert = mutableListOf<FinanceEntity>()
        var addedCount = 0
        var mergedOrSkippedCount = 0

        for (incoming in payload.transactions) {
            val validPhoto = if (incoming.receiptPhotoPath.isNotBlank() && File(incoming.receiptPhotoPath).exists()) {
                incoming.receiptPhotoPath
            } else ""
            val cleanIncoming = incoming.copy(receiptPhotoPath = validPhoto)
            val existing = localTxById[cleanIncoming.txId]
            if (existing == null) {
                toInsert.add(FinanceEntity.fromDomain(cleanIncoming))
                addedCount++
            } else if (cleanIncoming.updatedAt > existing.updatedAt) {
                toInsert.add(FinanceEntity.fromDomain(cleanIncoming))
                mergedOrSkippedCount++
            } else {
                mergedOrSkippedCount++
            }
        }

        if (toInsert.isNotEmpty()) {
            financeDao.insertAll(toInsert)
        }

        return ImportResultStats(
            mode = TransferMode.MERGE_USER,
            accountsAdded = newAccounts.size,
            transactionsAdded = addedCount,
            transactionsSkippedOrMerged = mergedOrSkippedCount
        )
    }
}

class AppPreferencesRepository(context: Context) {
    private val prefs = context.getSharedPreferences("one_shiny_coin_prefs", Context.MODE_PRIVATE)

    private val _currency = MutableStateFlow(AppCurrency.fromCode(prefs.getString(KEY_CURRENCY, "UAH")))
    val currency: StateFlow<AppCurrency> = _currency.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getString(KEY_THEME, "DARK") ?: "DARK")
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _geminiApiKey = MutableStateFlow(prefs.getString(KEY_GEMINI_API_KEY, "") ?: "")
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    fun setCurrency(currency: AppCurrency) {
        prefs.edit().putString(KEY_CURRENCY, currency.code).apply()
        _currency.value = currency
    }

    fun setThemeMode(mode: String) {
        prefs.edit().putString(KEY_THEME, mode).apply()
        _themeMode.value = mode
    }

    fun setGeminiApiKey(apiKey: String) {
        val clean = apiKey.trim()
        prefs.edit().putString(KEY_GEMINI_API_KEY, clean).apply()
        _geminiApiKey.value = clean
    }

    companion object {
        private const val KEY_CURRENCY = "currency_code"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
    }
}
