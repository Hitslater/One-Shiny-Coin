# Инструкции и архитектурное руководство для ИИ-агентов (AGENTS.md)

Данный документ описывает, что представляет собой приложение **One Shiny Coin**, как устроены его ключевые механизмы, какие есть технические особенности («подводные камни») и как правильно собирать и тестировать проект.

---

## 1. Что это за приложение

**One Shiny Coin** — нативное Android-приложение для учёта личных и семейных финансов (ежедневные покупки, продукты, коммуналка, транспорт, здоровье, доходы и т.д.), выделенное из финансового модуля проекта `F:\app_pegionloft` и переработанное под повседневные задачи.

### Главные особенности
1. **Голосовой ввод операций**: пользователь диктует фразу (например, *«АТБ 200 грн»* или *«АТБ 55 гривен 58 копеек»*). Смешанные покупки из супермаркетов и нераспознанные траты автоматически попадают в категорию **«Другие»** со статусом **«ожидает чек»** (`needsReceiptSplit = true`).
2. **Анализ фото чеков и авто-распределение с подтверждением**: к любой записи в «Других» (или как новую операцию) можно прикрепить фото чека (камера или галерея). Приложение распознаёт все позиции, распределяет их по категориям и подкатегориям и **обязательно показывает окно проверки (`ReceiptReviewDialog`)**, где пользователь подтверждает или правит распределение, после чего исходная запись в «Других» заменяется на распределённые операции.
3. **Перенос базы и объединение с другим пользователем**:
   - **Передать базу на другое устройство (`REPLACE_DEVICE`)** — полный перенос счетов, операций и валюты.
   - **Передать данные другому пользователю (`MERGE_USER`)** — объединение двух баз в одну без дубликатов.
   - Работает по **локальному Wi-Fi через QR-код** (встроенный HTTP-сервер + сканер QR-кода) и через **экспорт/импорт `.json` файла** (Telegram, WhatsApp, Nearby Share).

---

## 2. Стек технологий и зависимости

- **Язык / UI**: Kotlin 1.9.24, Jetpack Compose (BOM `2024.04.01`), Material 3, `material-icons-extended`.
- **Архитектура**: MVVM + Repository Pattern (`StateFlow` / `Flow`, Coroutines).
- **База данных**: Room Database `2.6.1` (KSP) + `SharedPreferences` (`AppPreferencesRepository`).
- **Анализ чеков (гибридный)**:
  - **ИИ-режим (опционально)**: Gemini 2.5 Flash Vision REST API (`HttpURLConnection` + Gson, без тяжёлых SDK).
  - **Офлайн-режим (из коробки, строго украинский язык)**: Google ML Kit Text Recognition (`19.0.0`) + **Tesseract4Android (`4.9.0`)** с вшитой украинской моделью `app/src/main/assets/tessdata/ukr.traineddata`.
- **QR-коды и камера**: ZXing Core (`3.5.3`) для генерации QR, CameraX (`1.3.2`) + ML Kit Barcode Scanning (`18.3.0`) для сканирования QR.
- **Изображения**: Coil Compose (`2.6.0`).
- **Сборка**: Gradle 8.7 (Kotlin DSL), AGP `8.5.0`, `compileSdk = 34`, `minSdk = 26`, `targetSdk = 34`, `Java 17` / JBR 21.

---

## 3. Структура проекта и карта файлов

Корень проекта: `f:\One Shiny Coin`
Пакет: `com.oneshinycoin.app`

```text
app/src/main/
├── AndroidManifest.xml                  # Права: INTERNET, ACCESS_WIFI_STATE, CAMERA, RECORD_AUDIO + FileProvider
├── assets/tessdata/ukr.traineddata      # Украинская нейронная модель Tesseract 4 для офлайн-OCR чеков
├── res/
│   ├── values/ (strings, colors, themes)
│   ├── xml/file_paths.xml               # FileProvider пути: receipts/, camera/, transfer/
│   └── drawable/ic_launcher_coin.xml
└── java/com/oneshinycoin/app/
    ├── OneShinyCoinApp.kt               # Application: инициализация Room DB, репозиториев и ViewModelFactory
    ├── MainActivity.kt                  # Точка входа, переключение темы (DARK/LIGHT/SYSTEM)
    ├── domain/
    │   ├── model/Models.kt              # TransactionType, AccountType, AppCurrency, FinanceAccount,
    │   │                                # FinanceTransaction, FinanceConstants (10 расходных + 6 доходных категорий),
    │   │                                # ParsedReceiptItem, ReceiptAnalysisResult
    │   └── parser/
    │       ├── VoiceExpenseParser.kt    # Парсинг голосовых команд (копейки, счета, магазины -> «Другие», защита от «400 г»)
    │       └── CategoryClassifier.kt    # Словарь классификации товаров/услуг (UA/RU) по категориям и подкатегориям
    ├── data/
    │   ├── local/
    │   │   ├── CoinDatabase.kt          # Room DB (`one_shiny_coin.db`, version = 1)
    │   │   ├── entities/Entities.kt     # FinanceEntity, FinanceAccountEntity
    │   │   └── dao/Daos.kt              # FinanceDao (вкл. replaceTransactionWithSplit, replaceAllTransactions), FinanceAccountDao
    │   ├── repository/FinanceRepository.kt # FinanceRepository (CRUD, buildTransferPayload, applyReplaceImport, applyMergeImport)
    │   │                                # + AppPreferencesRepository (currency, themeMode, geminiApiKey)
    │   ├── receipt/ReceiptAnalyzer.kt   # Сохранение фото, Gemini Vision API, тест API-ключа, гибридный UKR OCR и 2-строчный парсер
    │   └── transfer/DataTransferManager.kt # LocalTransferServer (Wi-Fi HTTP), QrCodeGenerator, DataTransferHelper (Wi-Fi + JSON файл)
    └── ui/
        ├── theme/Theme.kt               # Material 3 палитра (тёмная/светлая) и типографика
        ├── components/CommonComponents.kt # whiteTextFieldColors, AppTextFieldShape, LedTabIndicator, DatePickerField, formatMoney, иконки
        ├── viewmodel/FinanceViewModel.kt  # Состояние всех 4 вкладок, периодов, голосового ввода, анализа чеков и переноса баз
        └── screens/
            ├── FinanceScreens.kt        # MainFinanceScreen: 4 вкладки (Счета, Категории с донатом, Операции, Обзор) + базовые диалоги
            ├── VoiceAndReceiptDialogs.kt# VoiceInputDialog, ReceiptSourcePickerDialog, ReceiptAnalyzingDialog,
            │                            # ReceiptReviewDialog, ReceiptPhotoViewerDialog, SettingsDialog (с тестом API-ключа)
            └── DataTransferDialogs.kt   # SendDataDialog (Wi-Fi QR + файл), ReceiveDataDialog (подтверждение), QrScannerCameraDialog
```

Юнит-тесты:
- `app/src/test/java/com/oneshinycoin/app/VoiceAndReceiptParserTest.kt` (8 тестов: голосовой парсер, копейки, классификатор, 2-строчный чек АТБ 174.02 грн, защита от веса/объёма).

---

## 4. Подробно о том, как работают ключевые подсистемы

### 4.1. Голосовой ввод (`VoiceExpenseParser.kt`)
1. `VoiceInputDialog` запускает системный `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (с возможностью ручной правки текста).
2. **Порядок извлечения суммы (`extractAmount`)**:
   - Сначала из копии строки удаляются любые **неденежные измерения** (`nonMoneyMeasurementRegex`: `400 г`, `200 гр`, `1.50 л`, `0.820 кг`, `40х60`, `2.6%`, `2 шт`), чтобы вес или объём никогда не воспринимались как сумма.
   - Затем ищется составная сумма с копейками/центами (`compoundMoneyRegex`): `"55 гривен 58 копеек"` → `55.58`, `"28 грн 5 коп"` → `28.05`, `"1 250 гривен 90 копеек"` → `1250.90`.
   - Затем `"55 с половиной"` → `55.50`, затем обычные числа (`200`, `55.58`) и словесные числительные.
3. **Маршрутизация в «Другие»**:
   - Если упомянут супермаркет/магазин со смешанным ассортиментом (`АТБ`, `Сільпо`, `Фора`, `Новус`, `Варус`, `Ашан`, `Ева`, `Аврора`, `Епіцентр` и др.) или категория не определена → запись попадает в `Другие` / `ожидает чек` с флагом `needsReceiptSplit = true`.
   - Если указана конкретная категория (*«Коммуналка свет 850»*, *«Такси 120 наличными»*, *«Зарплата 25000»*) → классифицируется сразу.

### 4.2. Гибридный анализ фото чеков (`ReceiptAnalyzer.kt`)
Фото сначала сжимается (до 1600px JPEG) и сохраняется в изолированную папку `context.filesDir/receipts/` (сырые `content://` URI в БД не сохраняются).

1. **Приоритет 1 — Gemini 2.5 Flash Vision (если задан API-ключ в Настройках)**:
   - Сначала запрос идёт на **Google AI Studio** (`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent`) с заголовком `x-goog-api-key`. Это работает как со старыми ключами `AIza...`, так и с новыми ключами Google AI Studio `AQ.Ab...`.
   - Если ключ начинается на `AQ.` и Google AI Studio вернул ошибку — дополнительно пробуется **Vertex AI Express** (`https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent`).
   - В Настройках есть кнопка **«Проверить API ключ»** (`ReceiptAnalyzer.testGeminiApiKey`), показывающая статус сразу.
2. **Приоритет 2 — Офлайн украинский OCR (если ключа нет, нет сети или API не ответил)**:
   - **Почему не один ML Kit?** ML Kit Text Recognition (`latin`) отлично находит координаты строк и цифры/цены, но не умеет читать кириллицу.
   - **Почему не чистый Tesseract на всём фото?** На фото чека с фоном стола Tesseract путает левую колонку (названия) и правую колонку (цены).
   - **Реализованный гибрид (`recognizeUkrainianReceiptLines`)**:
     1. ML Kit находит точные прямоугольники (`boundingBox`) всех горизонтальных строк и считывает цены/цифры.
     2. Каждая текстовая строка вырезается из ч/б фото с небольшим отступом (без фона стола) и передаётся в **Tesseract 4 строго на модели `ukr` (`PSM_SINGLE_LINE`)**.
     3. Если ML Kit нашёл цену в конце строки — цена гарантированно берётся из ML Kit, а украинское название товара слева — из Tesseract `ukr`.
3. **2-строчный парсер украинских чеков (`parseReceiptLinesOffline`)**:
   - Понимает формат АТБ / Сільпо / Фора, где название на 1-й строке (`Масло 200 г Ферма Селянське со`), а цена на 2-й (`34.60 A` или `0.820 X 32.99 = 27.05 A`).
   - Отсекает шапку (телефоны, ПН/ЗН/ФН, адрес, кассир) и останавливает чтение товаров на строке `Сума / Всього / Разом / Итого`, чтобы `ПДВ`, `ГРОШІ` и `Решта` не попадали в покупки.
   - Игнорирует строки, заканчивающиеся единицами измерения (`400 г`, `1.50 л`, `20.00%`).
   - Валидирует дату (`day in 1..31`, `month in 1..12`, `year in 2000..2100`), чтобы номера телефонов вроде `(0619)-44-89-10` не парсились как дата.
4. **Подтверждение пользователем (`ReceiptReviewDialog`)**:
   - Показывает превью фото, сводку по категориям, сверку с исходной записью (и кнопку добавить остаток в «Другие»), редактируемый список позиций.
   - При подтверждении `FinanceViewModel.confirmReceiptDistribution` атомарно заменяет исходную запись (`replaceTransactionWithSplit`) на новые распределённые операции.

### 4.3. Перенос базы и объединение данных (`DataTransferManager.kt`)
- **Отправитель (`SendDataDialog`)**:
  - Поднимает локальный `LocalTransferServer` (`ServerSocket(0)`) на Wi-Fi IP устройства с одноразовым 8-символьным токеном.
  - Генерирует QR-код формата `osc://transfer?url=<encoded_http_url>&mode=REPLACE_DEVICE|MERGE_USER`.
  - Отслеживает `downloadCount` и показывает статус получения в реальном времени.
  - Дублирует передачу кнопкой **«Отправить файлом (.json)»** через `FileProvider`.
- **Получатель (`ReceiveDataDialog`)**:
  - Сканирует QR через встроенный `QrScannerCameraDialog` (CameraX + ML Kit Barcode), либо загружает `.json` файл, либо принимает ручной Wi-Fi URL.
  - Показывает окно подтверждения с количеством счетов/операций и выбором режима:
    - `REPLACE_DEVICE` (`applyReplaceImport`): очищает локальные таблицы и полностью переносит базу и валюту.
    - `MERGE_USER` (`applyMergeImport`): сохраняет локальные записи, добавляет уникальные счета (сравнение по `name.lowercase()`), добавляет новые операции по `txId` (при совпадении `txId` оставляет более новую по `updatedAt` — защита от дублей).
  - Несуществующие на новом телефоне локальные пути `receiptPhotoPath` очищаются при импорте.

---

## 5. Важные правила и «подводные камни» для следующих ИИ

1. **Язык интерфейса — русский**, при этом **офлайн-OCR чеков настроен строго на украинский (`ukr.traineddata`)** по требованию пользователя. Не добавляйте обратно `rus.traineddata` без явного запроса.
2. **Java Regex и кириллица**: в Java/Kotlin `Regex` флаг `(?u)` (`UNICODE_CASE`) НЕ включает юникодные границы слов `\b` для кириллицы! Для границ слов с кириллицей всегда используйте `(?<!\p{L})...(?!\p{L})`.
3. **Ключи Google AI Studio `AQ.Ab...`**: не маршрутизируйте `AQ.` исключительно на `aiplatform.googleapis.com` — новые ключи Google AI Studio начинаются с `AQ.Ab...`, но работают на `generativelanguage.googleapis.com`.
4. **Единый стиль UI**:
   - Все `OutlinedTextField`: `shape = AppTextFieldShape` (`14.dp`) и `colors = whiteTextFieldColors()`.
   - Все FAB-кнопки: `shape = CircleShape`.
   - Выбор даты: только через `DatePickerField` / `DatePickerDialog` со стилем `R.style.Theme_OneShinyCoin_DatePicker`.
5. **Безопасность фото**: никогда не сохраняйте временные `content://` URI в Room — копируйте изображения в `context.filesDir/receipts/`.
6. **Обязательная проверка после правок**: запускайте юнит-тесты и сборку APK перед завершением задачи.

---

## 6. Команды сборки и проверки (Windows PowerShell)

В проекте настроены:
- `gradle.properties`: `org.gradle.java.home=C\:\\Users\\Wladislav\\.jdks\\jbr-21.0.11`
- `local.properties`: `sdk.dir=C\:\\Users\\Wladislav\\AppData\\Local\\Android\\Sdk`

Запуск всех юнит-тестов и сборка Debug APK:
```powershell
$env:JAVA_HOME = "C:\Users\Wladislav\.jdks\jbr-21.0.11"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
Set-Location "f:\One Shiny Coin"
.\gradlew.bat testDebugUnitTest assembleDebug
```

Готовый APK формируется по пути:
`f:\One Shiny Coin\app\build\outputs\apk\debug\app-debug.apk`
