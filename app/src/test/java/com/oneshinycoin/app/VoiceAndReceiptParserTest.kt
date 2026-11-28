package com.oneshinycoin.app

import com.oneshinycoin.app.data.receipt.ReceiptAnalyzer
import com.oneshinycoin.app.domain.model.FinanceConstants
import com.oneshinycoin.app.domain.model.TransactionType
import com.oneshinycoin.app.domain.parser.CategoryClassifier
import com.oneshinycoin.app.domain.parser.VoiceExpenseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAndReceiptParserTest {

    @Test
    fun voiceAtb200GoesToOtherPendingReceipt() {
        val parsed = VoiceExpenseParser.parse("АТБ 200 грн")
        assertEquals(200.0, parsed.amount, 0.01)
        assertEquals("АТБ", parsed.description)
        assertEquals(TransactionType.EXPENSE, parsed.type)
        assertEquals(FinanceConstants.CATEGORY_OTHER_EXPENSE, parsed.categoryName)
        assertEquals(FinanceConstants.SUBCATEGORY_PENDING_RECEIPT, parsed.subcategory)
        assertTrue(parsed.needsReceiptSplit)
    }

    @Test
    fun voiceParsesHryvniaAndKopecks() {
        val p1 = VoiceExpenseParser.parse("АТБ 55 гривен 58 копеек")
        assertEquals(55.58, p1.amount, 0.001)
        assertEquals("АТБ", p1.description)
        assertEquals(FinanceConstants.CATEGORY_OTHER_EXPENSE, p1.categoryName)

        val p2 = VoiceExpenseParser.parse("Хлеб 28 грн 5 коп")
        assertEquals(28.05, p2.amount, 0.001)
        assertEquals("Продукты", p2.categoryName)

        val p3 = VoiceExpenseParser.parse("Сильпо 1 250 гривен 90 копеек картой")
        assertEquals(1250.90, p3.amount, 0.001)
        assertEquals("Сильпо", p3.description)
        assertEquals("Карта", p3.accountHint)
    }

    @Test
    fun voiceUtilityElectricityClassifiedDirectly() {
        val parsed = VoiceExpenseParser.parse("коммуналка свет 850 грн наличными")
        assertEquals(850.0, parsed.amount, 0.01)
        assertEquals("Коммуналка", parsed.categoryName)
        assertEquals("электричество", parsed.subcategory)
        assertEquals("Наличные", parsed.accountHint)
    }

    @Test
    fun voiceSalaryRecognizedAsIncome() {
        val parsed = VoiceExpenseParser.parse("Зарплата 25000 грн")
        assertEquals(25000.0, parsed.amount, 0.01)
        assertEquals(TransactionType.INCOME, parsed.type)
        assertEquals("Зарплата", parsed.categoryName)
    }

    @Test
    fun offlineReceiptParserSplitsItemsIntoCategories() {
        val lines = listOf(
            "АТБ-МАРКЕТ",
            "Молоко Яготинське 2.6% 45.50 А",
            "Хліб нарізний 28.00 А",
            "Порошок пральний 126.50 А",
            "СУМА 200.00"
        )
        val result = ReceiptAnalyzer.parseReceiptLinesOffline(
            lines = lines,
            rawText = lines.joinToString("\n"),
            fallbackAmount = 200.0,
            fallbackTitle = "АТБ"
        )
        assertEquals("АТБ", result.storeName)
        assertEquals(200.0, result.totalAmount, 0.01)
        assertEquals(3, result.items.size)
        assertEquals("Продукты", result.items[0].categoryName)
        assertEquals("молочные продукты", result.items[0].subcategory)
        assertEquals("Продукты", result.items[1].categoryName)
        assertEquals("хлеб и выпечка", result.items[1].subcategory)
        assertEquals("Дом и быт", result.items[2].categoryName)
        assertEquals("бытовая химия", result.items[2].subcategory)
    }

    @Test
    fun classifierDetectsReturnAsIncome() {
        val match = CategoryClassifier.classify("Повернення товару")
        assertEquals(TransactionType.INCOME, match.type)
        assertEquals("Кэшбэк", match.categoryName)
    }

    @Test
    fun offlineAtbMultiLineReceipt17402ParsedExactly() {
        val lines = listOf(
            "ГАРЯЧА ЛІНІЯ 0 800 500 415",
            "e-mail: in@atbmarket.com",
            "ТОВ \"АТБ-Маркет\"",
            "МАГАЗИН ПРОДУКТИ-882",
            "М.МЕЛІТОПОЛЬ",
            "ВУЛ.ГЕРОЇВ УКРАЇНИ, 14, ПРИМ.2",
            "(0619)-44-89-10",
            "ПН 304872104175",
            "ЗН АТ402206810 ФН 3000059799",
            "Копія чеків",
            "==================================",
            "Базіліва Н. В. Каса 04",
            "----------------------------------",
            "Мандарини Пакистан 1гат.",
            "0.820 X 32.99 = 27.05 A",
            "Пакет п/е 40х60 зі святковою с",
            "1.45 A",
            "Банан 1гат 0.724 X 21.99 = 15.92 A",
            "Масло 200 г Ферма Селянське со",
            "34.60 A",
            "Сир твердий 185 г Клуб Сиру Ай",
            "22.60 A",
            "Ковбаса 300 г М\\'ясна лавка Са",
            "31.20 A",
            "Майонез 350 г Олком Фітнес сти",
            "13.90 A",
            "Крекер 400 г Своя лінія Ніжний",
            "13.80 A",
            "Нектар 1 л Sandora Чорна Сморо",
            "13.50 A",
            "Сума 174.02",
            "ПДВ_А А = 20.00% 29.00",
            "ГРОШІ 200.00",
            "Решта -25.98",
            "000812350 00564 25.01.2017 17:26"
        )
        val result = ReceiptAnalyzer.parseReceiptLinesOffline(
            lines = lines,
            rawText = lines.joinToString("\n"),
            fallbackAmount = 0.0,
            fallbackTitle = ""
        )
        assertEquals("АТБ", result.storeName)
        assertEquals("25.01.2017", result.detectedDate)
        assertEquals(174.02, result.totalAmount, 0.001)
        assertEquals(9, result.items.size)
        assertEquals(174.02, result.items.sumOf { it.amount }, 0.001)
        assertEquals("Продукты", result.items[0].categoryName)
        assertEquals("Дом и быт", result.items[1].categoryName)
        assertEquals("Продукты", result.items[3].categoryName)
        assertEquals("молочные продукты", result.items[3].subcategory)
        assertEquals("Продукты", result.items[5].categoryName)
        assertEquals("мясо и рыба", result.items[5].subcategory)
        assertEquals("Продукты", result.items[7].categoryName)
        assertEquals("сладости и снеки", result.items[7].subcategory)
        assertEquals("Продукты", result.items[8].categoryName)
        assertEquals("напитки", result.items[8].subcategory)
    }

    @Test
    fun weightAndVolumeAreNotTreatedAsAmounts() {
        val voice = VoiceExpenseParser.parse("Крекер 400 г 13 грн 80 коп")
        assertEquals(13.80, voice.amount, 0.001)

        val voiceOnlyWeight = VoiceExpenseParser.parse("Масло 200 г")
        assertEquals(0.0, voiceOnlyWeight.amount, 0.001)

        val receiptLines = listOf(
            "Вода мінеральна 1.50 л",
            "18.50 A",
            "Крекер 400 г",
            "13.80 A",
            "Сума 32.30"
        )
        val parsed = ReceiptAnalyzer.parseReceiptLinesOffline(
            lines = receiptLines,
            rawText = receiptLines.joinToString("\n"),
            fallbackAmount = 0.0,
            fallbackTitle = ""
        )
        assertEquals(2, parsed.items.size)
        assertEquals(18.50, parsed.items[0].amount, 0.001)
        assertEquals(13.80, parsed.items[1].amount, 0.001)
    }
}
