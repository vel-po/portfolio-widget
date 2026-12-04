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
)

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
)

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
)

object Defaults {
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
        Stock("RXRX", "Recursion", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("SCHD", "Schwab Dividend", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("URA", "Uranium ETF", Mode.NONE, showInWidget = false, earningsAuto = false),
        Stock("SPYD.DE", "SPDR High Dividend", Mode.NONE, showInWidget = false, earningsAuto = false),
    ).map { if (it.symbol == "UBER") it.copy(earningsDate = "2027-02-03") else it }
}
