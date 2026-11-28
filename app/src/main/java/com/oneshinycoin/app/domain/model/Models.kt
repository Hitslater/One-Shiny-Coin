package com.oneshinycoin.app.domain.model

import java.util.UUID

enum class TransactionType(val displayName: String) {
    INCOME("Доход"),
    EXPENSE("Расход");

    companion object {
        fun fromString(value: String?): TransactionType = entries.find {
            it.name.equals(value, ignoreCase = true) || it.displayName.equals(value, ignoreCase = true)
        } ?: EXPENSE
    }
}

enum class AccountType(val displayName: String) {
    CARD("Карта"),
    CASH("Наличные");

    companion object {
        fun fromString(value: String?): AccountType =
            if (value.equals("CASH", ignoreCase = true) || value.equals("Наличные", ignoreCase = true)) CASH else CARD
    }
}

enum class AppCurrency(val code: String, val symbol: String, val title: String) {
    UAH("UAH", "грн", "Украинская гривна (UAH)"),
    USD("USD", "$", "Доллар США (USD)"),
    EUR("EUR", "€", "Евро (EUR)"),
    PLN("PLN", "zł", "Польский злотый (PLN)");

    companion object {
        fun fromCode(code: String?): AppCurrency =
            entries.find { it.code.equals(code, ignoreCase = true) } ?: UAH
    }
}

data class FinanceAccount(
    val accountId: String = UUID.randomUUID().toString(),
    val name: String = "Карта",
    val type: AccountType = AccountType.CARD,
    val initialBalance: Double = 0.0,
    val isDefault: Boolean = false,
    val colorHex: String = "#5B6CE1"
)

data class FinanceCategoryDefinition(
    val name: String,
    val subcategories: List<String>,
    val iconName: String,
    val colorHex: String
)

object FinanceConstants {
    const val CATEGORY_OTHER_EXPENSE = "Другие"
    const val SUBCATEGORY_PENDING_RECEIPT = "ожидает чек"

    val DEFAULT_EXPENSE_CATEGORIES = listOf(
        FinanceCategoryDefinition(
            name = "Продукты",
            subcategories = listOf(
                "молочные продукты",
                "мясо и рыба",
                "овощи и фрукты",
                "хлеб и выпечка",
                "бакалея и крупы",
                "напитки",
                "сладости и снеки",
                "заморозка",
                "супермаркет"
            ),
            iconName = "groceries",
            colorHex = "#38BDF8"
        ),
        FinanceCategoryDefinition(
            name = "Коммуналка",
            subcategories = listOf(
                "электричество",
                "вода",
                "газ",
                "отопление",
                "интернет и ТВ",
                "квартплата / ОСББ",
                "вывоз мусора"
            ),
            iconName = "utilities",
            colorHex = "#94A3B8"
        ),
        FinanceCategoryDefinition(
            name = "Транспорт",
            subcategories = listOf(
                "топливо / АЗС",
                "общественный транспорт",
                "такси",
                "парковка",
                "ремонт и ТО авто",
                "страховка"
            ),
            iconName = "transport",
            colorHex = "#A78BFA"
        ),
        FinanceCategoryDefinition(
            name = "Дом и быт",
            subcategories = listOf(
                "бытовая химия",
                "товары для дома",
                "гигиена и уход",
                "ремонт и стройматериалы",
                "техника и электроника",
                "мебель"
            ),
            iconName = "home",
            colorHex = "#F472B6"
        ),
        FinanceCategoryDefinition(
            name = "Здоровье",
            subcategories = listOf(
                "аптека и лекарства",
                "витамины",
                "врач / клиника",
                "анализы",
                "стоматология"
            ),
            iconName = "health",
            colorHex = "#818CF8"
        ),
        FinanceCategoryDefinition(
            name = "Кафе и еда",
            subcategories = listOf(
                "кофе и перекусы",
                "кафе и рестораны",
                "доставка еды",
                "фастфуд",
                "обеды"
            ),
            iconName = "cafe",
            colorHex = "#FB923C"
        ),
        FinanceCategoryDefinition(
            name = "Одежда",
            subcategories = listOf(
                "одежда",
                "обувь",
                "аксессуары",
                "химчистка и ремонт"
            ),
            iconName = "clothes",
            colorHex = "#EC4899"
        ),
        FinanceCategoryDefinition(
            name = "Связь",
            subcategories = listOf(
                "мобильная связь",
                "подписки и сервисы",
                "приложения",
                "облачные хранилища"
            ),
            iconName = "phone",
            colorHex = "#FBBF24"
        ),
        FinanceCategoryDefinition(
            name = "Досуг",
            subcategories = listOf(
                "кино и развлечения",
                "спорт и фитнес",
                "хобби",
                "подарки",
                "путешествия"
            ),
            iconName = "leisure",
            colorHex = "#34D399"
        ),
        FinanceCategoryDefinition(
            name = CATEGORY_OTHER_EXPENSE,
            subcategories = listOf(
                SUBCATEGORY_PENDING_RECEIPT,
                "покупки в магазине",
                "переводы",
                "прочее"
            ),
            iconName = "other",
            colorHex = "#64748B"
        )
    )

    val DEFAULT_INCOME_CATEGORIES = listOf(
        FinanceCategoryDefinition(
            name = "Зарплата",
            subcategories = listOf("основная зарплата", "аванс", "премия"),
            iconName = "salary",
            colorHex = "#10B981"
        ),
        FinanceCategoryDefinition(
            name = "Подработка",
            subcategories = listOf("фриланс", "заказы", "услуги"),
            iconName = "freelance",
            colorHex = "#38BDF8"
        ),
        FinanceCategoryDefinition(
            name = "Бизнес",
            subcategories = listOf("продажи", "выручка", "дивиденды"),
            iconName = "business",
            colorHex = "#A78BFA"
        ),
        FinanceCategoryDefinition(
            name = "Кэшбэк",
            subcategories = listOf("кэшбэк банка", "возврат товара", "компенсация"),
            iconName = "cashback",
            colorHex = "#FBBF24"
        ),
        FinanceCategoryDefinition(
            name = "Подарки",
            subcategories = listOf("подарок", "перевод от близких", "помощь"),
            iconName = "gift",
            colorHex = "#F472B6"
        ),
        FinanceCategoryDefinition(
            name = "Другие доходы",
            subcategories = listOf("проценты по вкладу", "продажа вещей", "прочие поступления"),
            iconName = "savings",
            colorHex = "#60A5FA"
        )
    )
}

data class FinanceTransaction(
    val txId: String = UUID.randomUUID().toString(),
    val date: String = "",
    val type: TransactionType = TransactionType.EXPENSE,
    val categoryName: String = FinanceConstants.CATEGORY_OTHER_EXPENSE,
    val subcategory: String = "",
    val accountName: String = "Карта",
    val amount: Double = 0.0,
    val currency: String = "UAH",
    val description: String = "",
    val source: String = "MANUAL", // "MANUAL", "VOICE", "RECEIPT"
    val receiptPhotoPath: String = "",
    val needsReceiptSplit: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Распознанная позиция из чека, предлагаемая пользователю для проверки и подтверждения
 */
data class ParsedReceiptItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val amount: Double,
    val type: TransactionType = TransactionType.EXPENSE,
    val categoryName: String = FinanceConstants.CATEGORY_OTHER_EXPENSE,
    val subcategory: String = "прочее"
)

data class ReceiptAnalysisResult(
    val storeName: String = "",
    val detectedDate: String = "",
    val totalAmount: Double = 0.0,
    val items: List<ParsedReceiptItem> = emptyList(),
    val rawText: String = "",
    val usedGeminiAi: Boolean = false,
    val note: String = ""
)
