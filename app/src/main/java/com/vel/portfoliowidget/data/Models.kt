package com.vel.portfoliowidget.data

import kotlinx.serialization.Serializable

object Mode {
    const val FAIR = "FV"        // сигналы по скидке к справедливой цене
    const val LEVELS = "LEVELS"  // сигналы по фиксированным уровням цены (ETF)
    const val NONE = "NONE"      // без сигналов
}

@Serializable
data class Stock(
    val symbol: String,                 // символ Yahoo Finance, например NVDA или VUAA.DE
    val name: String = "",
    val mode: String = Mode.FAIR,
    val fairValue: Double? = null,
    val buyLevel: Double? = null,       // для режима LEVELS
    val strongLevel: Double? = null,    // для режима LEVELS
    val showInWidget: Boolean = true,
    val earningsDate: String? = null,   // yyyy-MM-dd
    val earningsAuto: Boolean = true,
    val analystTarget: Double? = null,
    val analystCount: Int? = null,
    val analystRec: String? = null,
    val shares: Double? = null,         // сколько штук у вас
    val avgCost: Double? = null,        // средняя цена покупки
    val sector: String? = null,
    val domain: String? = null,         // сайт компании — для логотипа
    val epsActual: Double? = null,      // последний отчёт: прибыль на акцию
    val epsEstimate: Double? = null,    // прогноз аналитиков
    val epsSurprise: Double? = null,    // сюрприз, %
    val epsQuarter: String? = null,
    val targetPct: Double? = null,      // целевая доля в портфеле, %
)

@Serializable
data class Point(val t: Long, val c: Double)

@Serializable
data class Div(val t: Long, val amount: Double)

@Serializable
data class OptionPos(
    val id: Long,
    val symbol: String,
    val type: String = "PUT",           // PUT или CALL
    val strike: Double,
    val expiry: String,                 // yyyy-MM-dd
    val alertPct: Double = 3.0,
    val alertPrice: Double? = null,     // если задано вручную, перекрывает процент
    val contracts: Int = 1,
    val note: String = "",
    val covered: Boolean = false,       // проданный покрытый колл: сигнал, когда цена подходит к страйку снизу
    val premium: Double? = null,        // полученная премия за акцию
)

/** Символ опциона на Yahoo (OCC): NU270319C00016000. */
fun OptionPos.yahooSymbol(): String? = runCatching {
    val d = java.time.LocalDate.parse(expiry)
    val ymd = String.format(java.util.Locale.US, "%02d%02d%02d", d.year % 100, d.monthValue, d.dayOfMonth)
    val k = String.format(java.util.Locale.US, "%08d", Math.round(strike * 1000))
    symbol.substringBefore('.') + ymd + (if (type == "PUT") "P" else "C") + k
}.getOrNull()

@Serializable
data class Settings(
    val buyPct: Double = 15.0,
    val strongPct: Double = 25.0,
    val soundOn: Boolean = true,
    val notificationsOn: Boolean = true,
    val quietEnabled: Boolean = true,
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 7 * 60,
    val summaryEnabled: Boolean = true,
    val summaryTime: Int = 8 * 60,
    val earningsDaysBefore: Int = 2,
    val useGps: Boolean = true,
    val city: String = "Esbeek",
    val cityLat: Double = 51.466,
    val cityLon: Double = 5.130,
    val widgetBgColor: Long = 0xFF4A72C4,
    val widgetBgAlpha: Int = 225,
    val widgetTextColor: Long = 0xFFFFFFFF,
    val widgetTextSize: Float = 14f,
    val widgetTempSize: Float = 46f,
    val widgetFont: String = "sans",
    val widgetBgImage: Boolean = false,
    val widgetMaxRows: Int = 7,
    val liveMode: Boolean = false,          // котировки в реальном времени, пока открыты биржи
    val liveIntervalSec: Int = 60,
    val liveMarketHoursOnly: Boolean = true,
    val appBgImage: Boolean = false,        // своя картинка фоном в приложении
    val appBgDim: Float = 0.6f,             // насколько затемнять/осветлять картинку
    val appBgStamp: Long = 0,               // меняется при выборе новой картинки
    val proTheme: Boolean = true,           // тёмная «биржевая» тема
    val hideAmounts: Boolean = false,       // скрыть суммы — вместо них состав по секторам
    val cashEur: Double = 4.29,            // наличные на счёте, €
    val benchmark: String = "^GSPC",        // с чем сравнивать портфель
    // Моя доходность из IBKR (TWR, в евро). Вписывается вручную — синхронизации нет.
    val myRet1m: Double? = -3.59,
    val myRetYtd: Double? = 19.20,
    val myRet1y: Double? = 21.45,
    val myRetAsOf: String = "17.12.2026",
    val myNavAsOf: Double? = 13000.26,      // стоимость счёта в IBKR на ту же дату — от неё цифры пересчитываются вживую
    // Просадка по IBKR: от пика 1 года (09.10.2026, +41,0%) до сегодня и худшее падение за год (до 20.11.2026).
    val myDdNow: Double? = -17.0,
    val myDdMax: Double? = -22.7,
    val deposits: Double = 12641.0,         // всего пополнено, € — для доходности за всё время
    val firstDeposit: String = "16.12.2025",
    val incepRet: Double? = 59.96,           // доходность «с открытия счёта» из IBKR, %
    val incepAsOf: String = "18.12.2026",             // на какую дату эта цифра
    val incepStart: String = "",            // дата открытия счёта          // дата первого пополнения (ДД.ММ.ГГГГ) — с неё считаются индексы
)

@Serializable
data class NewsItem(
    val title: String,          // на русском
    val original: String,       // на английском
    val link: String,
    val source: String,
    val time: Long,
    val topic: String,          // тикер или «ФРС», «Бразилия»
    val rating: Int,            // 2 хорошо, 1 следить, 0 плохо
    val sourceUrl: String = "",
)

@Serializable
data class Quote(
    val price: Double,
    val prevClose: Double? = null,
    val currency: String = "USD",
    val time: Long = 0,
)

@Serializable
data class DayForecast(val date: String, val max: Double, val min: Double, val code: Int)

@Serializable
data class WeatherData(
    val city: String,
    val temp: Double,
    val code: Int,
    val todayMax: Double,
    val todayMin: Double,
    val days: List<DayForecast> = emptyList(),
    val time: Long = 0,
)

@Serializable
data class AlertState(val level: Int = 0, val remindAt: Long? = null)

@Serializable
data class LogEntry(val time: Long, val text: String)

@Serializable
data class AppData(
    val settings: Settings = Settings(),
    val stocks: List<Stock> = Defaults.stocks,
    val options: List<OptionPos> = emptyList(),
    val quotes: Map<String, Quote> = emptyMap(),
    val weather: WeatherData? = null,
    val alerts: Map<String, AlertState> = emptyMap(),
    val log: List<LogEntry> = emptyList(),
    val lastSummaryDay: String? = null,
    val notifiedKeys: List<String> = emptyList(),
    val lastEarningsFetchDay: String? = null,
    val gpsLat: Double? = null,
    val gpsLon: Double? = null,
    val gpsCity: String? = null,
    val lastUpdate: Long = 0,
    val news: List<NewsItem> = emptyList(),
    val lastNewsFetch: Long = 0,
    val lastAnalystFetchDay: String? = null,
    val defaultsVersion: Int = 1,
    val summaryTitle: String? = null,       // последняя утренняя сводка — окошко на странице «Новости»
    val summaryText: String? = null,
    val summaryTime: Long = 0,
    val sparks: Map<String, List<Double>> = emptyMap(),   // мини-графики за неделю
    val lastSparkFetch: Long = 0,
    val history: Map<String, List<Point>> = emptyMap(),   // дневные цены за год — для сравнения с S&P 500
    val dividends: Map<String, List<Div>> = emptyMap(),   // выплаты за год на одну бумагу
    val lastHistoryDay: String? = null,
    val twr: List<Point> = emptyList(),                   // индекс доходности (TWR), как в IBKR
    val twrBaseIdx: Double? = null,
    val twrBaseValue: Double? = null,
    val twrSig: String = "",
    val properties: List<Property> = emptyList(),         // недвижимость
    val pbk: List<Point> = emptyList(),                   // индекс цен на жильё в Нидерландах (CBS), по месяцам
    val lastPropFetchDay: String? = null,
    val rubPerEur: Double? = null,                        // курс ЦБ РФ: рублей за 1 евро
)

/** Объект недвижимости. Цена ищется сама (Нидерланды: WOZ + индекс цен CBS), можно вписать свою. */
@Serializable
data class Property(
    val id: Long,
    val name: String,
    val address: String,
    val purchasePrice: Double? = null,
    val purchaseDate: String = "",           // ДД.ММ.ГГГГ
    val manualValue: Double? = null,         // своя оценка — если указана, считается главной
    val share: Double = 100.0,               // ваша доля, %
    val mortgage: Double? = null,            // остаток ипотеки, €
    val found: String? = null,               // найденный адрес
    val lat: Double? = null,
    val lon: Double? = null,
    val city: String? = null,
    val municipality: String? = null,
    val municipalityCode: String? = null,
    val country: String? = null,
    val woz: List<Point> = emptyList(),      // WOZ по годам (t = 1 января года оценки)
    val regionAvg: List<Point> = emptyList(),// средняя цена продажи в общине по годам
    val error: String? = null,
    val currency: String = "EUR",            // EUR, RUB или USD
    val countryCode: String = "",            // NL, RU, UA, … — для точного поиска; пусто = определить по адресу
    val area: Double? = null,                // площадь, м²
    val rooms: Int? = null,
    val ppm: List<Point> = emptyList(),      // цена за м² по объявлениям — история замеров
    val ppmNote: String? = null,             // откуда последний замер
    val ppmLow: Double? = null,              // нижняя четверть цен за м² (дешёвые варианты)
    val ppmHigh: Double? = null,             // верхняя четверть
    val ppmSources: Map<String, String> = emptyMap(), // источник → итог проверки
)

object Defaults {
    const val VERSION = 8

    /** Покрытый колл из IBKR (11.12.2026): продано 2 контракта NU 19.03.2027 CALL 16 по $0,30. */
    val NU_CC = OptionPos(
        id = 2027031916L, symbol = "NU", type = "CALL", strike = 16.0, expiry = "2027-03-19",
        alertPct = 3.0, contracts = 2, covered = true, premium = 0.3034, note = "Покрытый колл на 200 акций NU",
    )

    /** Пульс рынка в шапке. */
    val pulse = listOf("^GSPC" to "S&P 500", "^IXIC" to "Nasdaq", "EURUSD=X" to "EUR/USD", "GC=F" to "Золото", "^VIX" to "VIX")

    /** Позиции из IBKR на 17.12.2026: количество и средняя цена. Дальше — правится в приложении. */
    private val holdings = mapOf(
        "AMD" to (1.0 to 197.54), "AMZN" to (1.0 to 217.80), "ARM" to (1.0 to 110.47), "EGLN.F" to (11.0 to 70.61),
        "ETN" to (1.0 to 408.75), "GOOGL" to (7.0085 to 300.05), "GRID.DE" to (14.0 to 56.02), "NU" to (201.0 to 13.00),
        "NVDA" to (11.0032 to 170.76), "RXRX" to (61.0 to 4.24), "SCHD" to (8.2366 to 27.52), "SPYD.DE" to (7.9 to 74.82),
        "TSM" to (6.0081 to 353.30), "UBER" to (18.0 to 70.48), "UNIC.PA" to (10.0 to 15.03), "URA" to (6.0 to 59.23),
        "VUAA.DE" to (5.4 to 130.09),
    )

    private val meta = mapOf(
        "NVDA" to ("Полупроводники" to "nvidia.com"), "AMD" to ("Полупроводники" to "amd.com"),
        "TSM" to ("Полупроводники" to "tsmc.com"), "ARM" to ("Полупроводники" to "arm.com"),
        "UNIC.PA" to ("Полупроводники" to "amundietf.com"), "GOOGL" to ("Техгиганты" to "google.com"),
        "AMZN" to ("Техгиганты" to "amazon.com"), "NU" to ("Финтех" to "nubank.com.br"),
        "UBER" to ("Платформы" to "uber.com"), "ETN" to ("Энергосети" to "eaton.com"),
        "GRID.DE" to ("Энергосети" to "ftglobalportfolios.com"), "URA" to ("Уран" to "globalxetfs.com"),
        "EGLN.F" to ("Золото" to "ishares.com"), "VUAA.DE" to ("Широкий рынок" to "vanguard.com"),
        "SCHD" to ("Дивиденды" to "schwab.com"), "SPYD.DE" to ("Дивиденды" to "ssga.com"),
        "RXRX" to ("Биотех" to "recursion.com"),
    )

    // Добавлено 10.12.2026: Amundi Global Memory Chips (UNIC, Euronext Paris), уровни по графику за год.
    val UNIC = Stock("UNIC.PA", "Чипы памяти (UNIC)", Mode.LEVELS, buyLevel = 13.5, strongLevel = 12.0, earningsAuto = false)

    /** Темы новостей вне компаний: ставка ФРС и Бразилия (важно для NU). */
    val macroTopics = listOf(
        "ФРС" to "Federal Reserve interest rate decision",
        "Бразилия" to "Brazil central bank Selic real economy",
    )

    /** При обновлении приложения добавляем новые бумаги, не трогая ваши правки. */
    fun migrate(d: AppData): AppData {
        if (d.defaultsVersion >= VERSION) return d
        var stocks = d.stocks
        if (stocks.none { it.symbol == UNIC.symbol }) stocks = stocks + UNIC
        stocks = stocks.map { s ->
            var x = s
            // v5: позиции сверены с IBKR 17.12.2026 — записываем точные количества и цены покупки
            holdings[s.symbol]?.let { (n, c) -> if (x.shares == null || d.defaultsVersion < 5) x = x.copy(shares = n, avgCost = c) }
            meta[s.symbol]?.let { (sec, dom) -> x = x.copy(sector = x.sector ?: sec, domain = x.domain ?: dom) }
            x
        }
        var options = d.options
        if (options.none { it.symbol == "NU" && it.strike == 16.0 && it.expiry == "2027-03-19" }) options = options + NU_CC
        val fresh = Settings()
        val st = if (d.defaultsVersion < 5) d.settings.copy(
            cashEur = fresh.cashEur, myRet1m = fresh.myRet1m, myRetYtd = fresh.myRetYtd, myRet1y = fresh.myRet1y,
            myRetAsOf = fresh.myRetAsOf, myNavAsOf = fresh.myNavAsOf, myDdNow = fresh.myDdNow, myDdMax = fresh.myDdMax,
            deposits = fresh.deposits, firstDeposit = fresh.firstDeposit,
        ) else d.settings
        val st7 = if (d.defaultsVersion < 7) st.copy(incepRet = fresh.incepRet, incepAsOf = fresh.incepAsOf) else st
        // v8: поиск адресов в России стал лучше — повторить поиск для ненайденных объектов
        val props = if (d.defaultsVersion < 8) d.properties.map { p ->
            if (p.lat == null) p.copy(found = null, error = null,
                currency = if (p.address.any { it in '\u0400'..'\u04FF' }) "RUB" else p.currency) else p
        } else d.properties
        return d.copy(stocks = stocks, options = options, settings = st7, properties = props, defaultsVersion = VERSION)
    }

    // Справедливые цены посчитаны 4 декабря 2026: прогноз прибыли × обычный множитель с запасом.
    val stocks = listOf(
        Stock("NVDA", "Nvidia", fairValue = 220.0),
        Stock("NU", "Nu Holdings", fairValue = 17.0),
        Stock("UBER", "Uber", fairValue = 80.0),
        Stock("TSM", "TSMC", fairValue = 420.0),
        Stock("AMZN", "Amazon", fairValue = 290.0),
        Stock("ETN", "Eaton", fairValue = 390.0, earningsDate = "2027-02-02"),
        Stock("AMD", "AMD", fairValue = 490.0),
        Stock("GOOGL", "Alphabet", fairValue = 295.0),
        Stock("ARM", "Arm Holdings", fairValue = 130.0),
        Stock("VUAA.DE", "Vanguard S&P 500", Mode.LEVELS, buyLevel = 128.0, strongLevel = 124.0, earningsAuto = false),
        Stock("GRID.DE", "Smart Grid ETF", Mode.LEVELS, buyLevel = 48.0, strongLevel = 46.0, earningsAuto = false),
        Stock("EGLN.F", "Золото (EGLN)", Mode.LEVELS, buyLevel = 62.0, strongLevel = 60.0, earningsAuto = false),
        UNIC,
        Stock("RXRX", "Recursion", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("SCHD", "Schwab Dividend", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("URA", "Uranium ETF", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("SPYD.DE", "SPDR High Dividend", Mode.NONE, showInWidget = false, earningsAuto = false),
    ).map { if (it.symbol == "UBER") it.copy(earningsDate = "2027-02-03") else it }
}
