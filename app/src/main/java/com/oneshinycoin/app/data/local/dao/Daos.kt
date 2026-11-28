package com.oneshinycoin.app.data.local.dao

import androidx.room.*
import com.oneshinycoin.app.data.local.entities.FinanceAccountEntity
import com.oneshinycoin.app.data.local.entities.FinanceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    @Query("SELECT * FROM finances ORDER BY updatedAt DESC")
    fun getAllTransactions(): Flow<List<FinanceEntity>>

    @Query("SELECT * FROM finances ORDER BY updatedAt DESC")
    suspend fun getAllTransactionsList(): List<FinanceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: FinanceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(txList: List<FinanceEntity>)

    @Update
    suspend fun updateTransaction(tx: FinanceEntity)

    @Query("DELETE FROM finances WHERE txId = :txId")
    suspend fun deleteById(txId: String)

    @Query("DELETE FROM finances")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceTransactionWithSplit(originalTxId: String, newTransactions: List<FinanceEntity>) {
        deleteById(originalTxId)
        insertAll(newTransactions)
    }

    @Transaction
    suspend fun replaceAllTransactions(newTransactions: List<FinanceEntity>) {
        deleteAll()
        insertAll(newTransactions)
    }
}

@Dao
interface FinanceAccountDao {
    @Query("SELECT * FROM finance_accounts ORDER BY isDefault DESC, name ASC")
    fun getAllAccounts(): Flow<List<FinanceAccountEntity>>

    @Query("SELECT * FROM finance_accounts")
    suspend fun getAllAccountsList(): List<FinanceAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: FinanceAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<FinanceAccountEntity>)

    @Update
    suspend fun updateAccount(account: FinanceAccountEntity)

    @Query("DELETE FROM finance_accounts WHERE accountId = :accountId")
    suspend fun deleteById(accountId: String)

    @Query("DELETE FROM finance_accounts")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAllAccounts(newAccounts: List<FinanceAccountEntity>) {
        deleteAll()
        insertAll(newAccounts)
    }
}
