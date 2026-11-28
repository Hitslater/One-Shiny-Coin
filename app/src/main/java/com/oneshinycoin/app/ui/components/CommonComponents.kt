package com.oneshinycoin.app.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.oneshinycoin.app.R
import com.oneshinycoin.app.domain.model.AppCurrency
import com.oneshinycoin.app.ui.theme.NeonBlue
import com.oneshinycoin.app.ui.theme.NeonCyan
import java.text.SimpleDateFormat
import java.util.*

val AppTextFieldShape = RoundedCornerShape(14.dp)

@Composable
fun whiteTextFieldColors(): TextFieldColors {
    val surface = MaterialTheme.colorScheme.surface
    val isDark = isSystemInDarkTheme() || (surface.red * 0.299f + surface.green * 0.587f + surface.blue * 0.114f) < 0.5f
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White,
        unfocusedContainerColor = Color(0xFFF8FAFC),
        disabledContainerColor = Color(0xFFF1F5F9),
        errorContainerColor = Color(0xFFFFF1F2),
        focusedBorderColor = if (isDark) NeonBlue else MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = Color(0xFF64748B),
        focusedLabelColor = if (isDark) NeonBlue else MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = Color(0xFF64748B),
        focusedTextColor = Color(0xFF0F172A),
        unfocusedTextColor = Color(0xFF0F172A),
        disabledTextColor = Color(0xFF0F172A),
        focusedPlaceholderColor = Color(0xFF64748B),
        unfocusedPlaceholderColor = Color(0xFF64748B),
        cursorColor = if (isDark) NeonBlue else MaterialTheme.colorScheme.primary
    )
}

@Composable
fun LedTabIndicator(
    tabPositions: List<TabPosition>,
    selectedTabIndex: Int,
    horizontalPadding: Dp = 14.dp,
    primaryColor: Color = NeonBlue,
    glowColor: Color = NeonCyan
) {
    if (selectedTabIndex !in tabPositions.indices) return
    Box(
        modifier = Modifier
            .tabIndicatorOffset(tabPositions[selectedTabIndex])
            .padding(horizontal = horizontalPadding)
            .height(3.dp)
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(primaryColor, glowColor, primaryColor)
                )
            )
    )
}

@Composable
fun DatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val openPicker = {
        val cal = Calendar.getInstance()
        try {
            val parsed = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).parse(value)
            if (parsed != null) cal.time = parsed
        } catch (_: Exception) {}

        DatePickerDialog(
            context,
            R.style.Theme_OneShinyCoin_DatePicker,
            { _, year, month, dayOfMonth ->
                val formatted = String.format(Locale.US, "%02d.%02d.%04d", dayOfMonth, month + 1, year)
                onValueChange(formatted)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = "Выбрать дату",
                    tint = Color(0xFF475569)
                )
            },
            singleLine = true,
            shape = AppTextFieldShape,
            colors = whiteTextFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { openPicker() }
        )
    }
}

fun formatMoney(amount: Double, currency: AppCurrency, showSign: Boolean = false): String {
    val sign = if (showSign && amount > 0) "+" else ""
    val formattedNum = if (amount % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", amount)
    } else {
        String.format(Locale.US, "%.2f", amount)
    }
    return "$sign$formattedNum ${currency.symbol}"
}

fun parseHexColor(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Color(0xFF5B6CE1)
    }
}

fun getCategoryIcon(name: String, iconKey: String = ""): ImageVector {
    val key = (iconKey.ifBlank { name }).lowercase()
    return when {
        // Расходы
        key.contains("продукт") || key == "groceries" -> Icons.Default.ShoppingCart
        key.contains("коммунал") || key == "utilities" -> Icons.Default.Bolt
        key.contains("транспорт") || key == "transport" -> Icons.Default.DirectionsCar
        key.contains("дом") || key == "home" -> Icons.Default.Home
        key.contains("здоров") || key == "health" -> Icons.Default.MedicalServices
        key.contains("кафе") || key == "cafe" -> Icons.Default.Restaurant
        key.contains("одежд") || key == "clothes" -> Icons.Default.Checkroom
        key.contains("связ") || key == "phone" -> Icons.Default.Smartphone
        key.contains("досуг") || key == "leisure" -> Icons.Default.SportsEsports
        key.contains("другие") && !key.contains("доход") || key == "other" -> Icons.Default.Category

        // Доходы
        key.contains("зарплат") || key == "salary" -> Icons.Default.Payments
        key.contains("подработ") || key == "freelance" -> Icons.Default.Work
        key.contains("бизнес") || key == "business" -> Icons.Default.Store
        key.contains("кэшбэк") || key == "cashback" -> Icons.Default.Replay
        key.contains("подарк") || key == "gift" -> Icons.Default.CardGiftcard
        key.contains("доход") || key == "savings" -> Icons.Default.Savings
        else -> Icons.Default.AttachMoney
    }
}
