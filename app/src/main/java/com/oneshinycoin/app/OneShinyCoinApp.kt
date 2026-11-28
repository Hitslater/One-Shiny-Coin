package com.oneshinycoin.app

import android.app.Application
import com.oneshinycoin.app.data.local.CoinDatabase
import com.oneshinycoin.app.data.repository.AppPreferencesRepository
import com.oneshinycoin.app.data.repository.FinanceRepository
import com.oneshinycoin.app.ui.viewmodel.FinanceViewModelFactory

class OneShinyCoinApp : Application() {
    val database by lazy { CoinDatabase.getInstance(this) }
    val financeRepository by lazy { FinanceRepository(database.financeDao(), database.financeAccountDao()) }
    val preferencesRepository by lazy { AppPreferencesRepository(this) }
    val viewModelFactory by lazy { FinanceViewModelFactory(financeRepository, preferencesRepository) }
}
