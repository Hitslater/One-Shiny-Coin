package com.oneshinycoin.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.oneshinycoin.app.data.local.dao.FinanceAccountDao
import com.oneshinycoin.app.data.local.dao.FinanceDao
import com.oneshinycoin.app.data.local.entities.FinanceAccountEntity
import com.oneshinycoin.app.data.local.entities.FinanceEntity

@Database(
    entities = [
        FinanceEntity::class,
        FinanceAccountEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CoinDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao
    abstract fun financeAccountDao(): FinanceAccountDao

    companion object {
        @Volatile
        private var INSTANCE: CoinDatabase? = null

        fun getInstance(context: Context): CoinDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CoinDatabase::class.java,
                    "one_shiny_coin.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
