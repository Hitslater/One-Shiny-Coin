package com.oneshinycoin.app.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.oneshinycoin.app.domain.model.*

@Entity(
    tableName = "finances",
    indices = [
        Index(value = ["date"], name = "index_finances_date"),
        Index(value = ["categoryName"], name = "index_finances_category")
    ]
)
data class FinanceEntity(
    @PrimaryKey val txId: String,
    val date: String,
    val type: String,
    val categoryName: String,
    val subcategory: String = "",
    val accountName: String = "Карта",
    val amount: Double,
    val currency: String = "UAH",
    val description: String = "",
    val source: String = "MANUAL",
    val receiptPhotoPath: String = "",
    val needsReceiptSplit: Boolean = false,
    val updatedAt: Long
) {
    fun toDomain(): FinanceTransaction = FinanceTransaction(
        txId = txId,
        date = date,
        type = TransactionType.fromString(type),
        categoryName = categoryName.ifBlank { FinanceConstants.CATEGORY_OTHER_EXPENSE },
        subcategory = subcategory,
        accountName = accountName.ifBlank { "Карта" },
        amount = amount,
        currency = currency.ifBlank { "UAH" },
        description = description,
        source = source.ifBlank { "MANUAL" },
        receiptPhotoPath = receiptPhotoPath,
        needsReceiptSplit = needsReceiptSplit,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(tx: FinanceTransaction): FinanceEntity = FinanceEntity(
            txId = tx.txId,
            date = tx.date,
            type = tx.type.name,
            categoryName = tx.categoryName,
            subcategory = tx.subcategory,
            accountName = tx.accountName,
            amount = tx.amount,
            currency = tx.currency,
            description = tx.description,
            source = tx.source,
            receiptPhotoPath = tx.receiptPhotoPath,
            needsReceiptSplit = tx.needsReceiptSplit,
            updatedAt = tx.updatedAt
        )
    }
}

@Entity(tableName = "finance_accounts")
data class FinanceAccountEntity(
    @PrimaryKey val accountId: String,
    val name: String,
    val type: String,
    val initialBalance: Double = 0.0,
    val isDefault: Boolean = false,
    val colorHex: String = "#5B6CE1",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): FinanceAccount = FinanceAccount(
        accountId = accountId,
        name = name,
        type = AccountType.fromString(type),
        initialBalance = initialBalance,
        isDefault = isDefault,
        colorHex = colorHex
    )

    companion object {
        fun fromDomain(account: FinanceAccount): FinanceAccountEntity = FinanceAccountEntity(
            accountId = account.accountId,
            name = account.name,
            type = account.type.name,
            initialBalance = account.initialBalance,
            isDefault = account.isDefault,
            colorHex = account.colorHex,
            updatedAt = System.currentTimeMillis()
        )
    }
}
