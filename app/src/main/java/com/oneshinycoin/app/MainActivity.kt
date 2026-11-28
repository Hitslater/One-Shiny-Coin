package com.oneshinycoin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.oneshinycoin.app.ui.screens.MainFinanceScreen
import com.oneshinycoin.app.ui.theme.OneShinyCoinTheme
import com.oneshinycoin.app.ui.viewmodel.FinanceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as OneShinyCoinApp
        val financeViewModel: FinanceViewModel by viewModels { app.viewModelFactory }

        setContent {
            val themeMode by financeViewModel.themeMode.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> systemDark
            }

            OneShinyCoinTheme(darkTheme = isDark) {
                MainFinanceScreen(viewModel = financeViewModel)
            }
        }
    }
}
