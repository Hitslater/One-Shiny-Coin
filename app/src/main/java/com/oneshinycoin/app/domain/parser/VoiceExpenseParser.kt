package com.oneshinycoin.app.domain.parser

import com.oneshinycoin.app.domain.model.FinanceConstants
import com.oneshinycoin.app.domain.model.TransactionType

data class ParsedVoiceCommand(
    val rawText: String,
    val description: String,
    val amount: Double,
    val type: TransactionType,
    val categoryName: String,
    val subcategory: String,
    val accountHint: String?, // "Карта" или "Наличные"
    val needsReceiptSplit: Boolean
)

/**
 * Парсер голосовых команд.
 *
 * Примеры:
 * - "АТБ 200 грн" -> 200.0, описание "АТБ", категория "Другие" (ожидает чек)
 * - "АТБ 55 гривен 58 копеек" -> 55.58, описание "АТБ", категория "Другие" (ожидает чек)
 * - "Хлеб 28 грн 5 коп" -> 28.05, категория "Продукты" / "хлеб и выпечка"
 * - "Коммуналка свет 850 грн наличными" -> 850.0, категория "Коммуналка" / "электричество", счет "Наличные"
 * - "Зарплата 25000" -> 25000.0, Доход / "Зарплата"
 */
object VoiceExpenseParser {

    // Магазины/супермаркеты, в которых чек обычно смешанный -> сразу направляем в "Другие" (ожидает чек)
    private val multiCategoryStores = listOf(
        "атб", "atb", "сильпо", "сільпо", "silpo", "фора", "fora", "новус", "novus",
        "варус", "varus", "ашан", "auchan", "метро", "metro", "аврора", "avrora",
        "ева", "eva", "prostor", "простор", "розетка", "rozetka", "эпицентр", "епіцентр",
        "таврия", "таврія", "класс", "клас", "рост", "велыка кишеня", "велика кишеня",
        "рукавичка", "копейка", "копійка", "магазин", "супермаркет", "маркет", "рынок", "ринок"
    )

    private val incomeMarkers = listOf(
        "доход", "дохід", "приход", "прихід", "зарплат", "аванс", "преми", "премі",
        "получил", "отримав", "пришло", "прийшло", "плюс ", "+ ", "возврат", "повернен",
        "кешбек", "кэшбэк", "подарили", "подарували"
    )

    private val currencyTokens = listOf(
        "гривен", "гривень", "гривны", "гривні", "гривна", "гривня", "грн", "uah",
        "копеек", "копейки", "копейка", "копійок", "копійки", "копійка", "коп",
        "долларов", "доллара", "доллар", "доларів", "долара", "долар", "usd", "$",
        "центов", "цента", "цент", "центів",
        "евро", "євро", "eur", "€",
        "злотых", "злотих", "злотый", "злотий", "pln", "грошей", "грош",
        "рублей", "рубля", "рубль", "руб"
    )

    private val cardMarkers = listOf("карта", "картой", "карткою", "с карты", "з картки", "на карту", "на картку", "безнал")
    private val cashMarkers = listOf("наличные", "наличными", "наличкой", "наличка", "готівка", "готівкою", "кэш", "кеш")

    // Шаблон составной суммы: "55 гривен 58 копеек", "1 250 грн 5 коп", "10 долларов 25 центов"
    private val compoundMoneyRegex = Regex(
        """(?iu)(\d{1,3}(?:\s\d{3})+|\d+)\s*(?:гривен|гривень|гривны|гривні|гривна|гривня|грн\.?|uah|долларов|доллара|доллар|доларів|долара|долар|usd|евро|євро|eur|злотых|злотих|злотый|злотий|pln|рублей|рубля|рубль|руб\.?)\s+(?:и\s+|і\s+)?(\d{1,2})\s*(?:копеек|копейки|копейка|копійок|копійки|копійка|коп\.?|центов|цента|цент|центів|грошей|грош)?(?![\d])"""
    )

    // Шаблон "55 с половиной гривен"
    private val halfMoneyRegex = Regex(
        """(?iu)(\d+)\s+(?:с\s+половиной|з\s+половиною)"""
    )

    fun parse(spokenText: String): ParsedVoiceCommand {
        val raw = spokenText.trim()
        val lower = raw.lowercase()

        // 1. Определяем сумму (сначала составную с копейками/центами, затем дробную/целую)
        val amount = extractAmount(lower)

        // 2. Определяем тип (доход или расход)
        val isIncome = incomeMarkers.any { lower.contains(it) } || raw.startsWith("+")
        val type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE

        // 3. Определяем подсказку счёта
        val accountHint = when {
            cashMarkers.any { lower.contains(it) } -> "Наличные"
            cardMarkers.any { lower.contains(it) } -> "Карта"
            else -> null
        }

        // 4. Очищаем описание от суммы, валюты, копеек и служебных слов
        var cleanDesc = raw
        cleanDesc = cleanDesc.replace(compoundMoneyRegex, " ")
        cleanDesc = cleanDesc.replace(halfMoneyRegex, " ")
        cleanDesc = cleanDesc.replace(Regex("""\d{1,3}(?:\s\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""), " ")
        for (token in currencyTokens + cardMarkers + cashMarkers) {
            cleanDesc = cleanDesc.replace(Regex("""(?iu)(?<!\p{L})${Regex.escape(token)}(?!\p{L})"""), " ")
        }
        cleanDesc = cleanDesc
            .replace(Regex("""(?iu)(?<!\p{L})(потратил|потратила|купил|купила|заплатил|заплатила|расход|витрата|доход|дохід|приход|прихід|плюс|на|в|за|по|и|і)(?!\p{L})"""), " ")
            .replace(Regex("""[+\-.,]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        val finalDesc = cleanDesc.ifBlank { raw }

        // 5. Классификация:
        // Если это супермаркет/магазин (напр. "АТБ 200 грн") -> отправляем в "Другие" / "ожидает чек"
        val isMultiCategoryStore = !isIncome && multiCategoryStores.any { lower.contains(it) }
        if (isMultiCategoryStore) {
            return ParsedVoiceCommand(
                rawText = raw,
                description = finalDesc,
                amount = amount,
                type = TransactionType.EXPENSE,
                categoryName = FinanceConstants.CATEGORY_OTHER_EXPENSE,
                subcategory = FinanceConstants.SUBCATEGORY_PENDING_RECEIPT,
                accountHint = accountHint,
                needsReceiptSplit = true
            )
        }

        val classified = CategoryClassifier.classify(finalDesc, forceIncome = isIncome)
        val isOtherExpense = !isIncome && classified.categoryName == FinanceConstants.CATEGORY_OTHER_EXPENSE

        return ParsedVoiceCommand(
            rawText = raw,
            description = finalDesc,
            amount = amount,
            type = type,
            categoryName = classified.categoryName,
            subcategory = if (isOtherExpense) FinanceConstants.SUBCATEGORY_PENDING_RECEIPT else classified.subcategory,
            accountHint = accountHint,
            needsReceiptSplit = isOtherExpense
        )
    }

    // Вес, объём, размеры и проценты ("400 г", "200 гр", "1 л", "0.5 кг", "40х60", "2.6%") — это НЕ сумма денег
    private val nonMoneyMeasurementRegex = Regex(
        """(?iu)(?<!\d)\d+(?:[.,]\d+)?\s*(?:кг|грамів|грами|грам|граммов|грамма|грамм|гр\.?|г\.?|мл|літрів|літри|літр|литров|литра|литр|л\.?|шт\.?|штук|см|мм|%)(?!\p{L})|(?<!\d)\d+\s*[xXхХ]\s*\d+(?!\d)"""
    )

    private fun extractAmount(lower: String): Double {
        val withoutMeasurements = lower.replace(nonMoneyMeasurementRegex, " ")

        // 1) "55 гривен 58 копеек" / "55 грн 5 коп" / "55 грн 58"
        val compound = compoundMoneyRegex.find(withoutMeasurements)
        if (compound != null) {
            val whole = compound.groupValues[1].replace(" ", "").toDoubleOrNull() ?: 0.0
            val kop = compound.groupValues[2].toIntOrNull()?.coerceIn(0, 99) ?: 0
            return kotlin.math.round((whole + kop / 100.0) * 100.0) / 100.0
        }

        // 2) "55 с половиной"
        val half = halfMoneyRegex.find(withoutMeasurements)
        if (half != null) {
            val whole = half.groupValues[1].toDoubleOrNull() ?: 0.0
            if (whole > 0) return whole + 0.5
        }

        // 3) Обычное число ("200", "55.58", "55,58", "1 500")
        val spacedNumbers = Regex("""(\d{1,3}(?:\s\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)""")
            .findAll(withoutMeasurements)
            .mapNotNull { m ->
                m.groupValues[1].replace(" ", "").replace(',', '.').toDoubleOrNull()
            }
            .toList()

        return spacedNumbers.lastOrNull { it > 0 }
            ?: parseSpokenWordsAmount(withoutMeasurements)
            ?: 0.0
    }

    private fun parseSpokenWordsAmount(lower: String): Double? {
        val map = mapOf(
            "тысяча" to 1000.0, "тысячу" to 1000.0, "тисяча" to 1000.0, "тисячу" to 1000.0,
            "пятьсот" to 500.0, "п'ятсот" to 500.0,
            "четыреста" to 400.0, "чотириста" to 400.0,
            "триста" to 300.0,
            "двести" to 200.0, "двісті" to 200.0,
            "сто" to 100.0,
            "пятьдесят" to 50.0, "п'ятдесят" to 50.0
        )
        var sum = 0.0
        for ((word, value) in map) {
            if (lower.contains(word)) sum += value
        }
        return if (sum > 0.0) sum else null
    }
}
