package com.vel.crypto

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Coin(
    val id: String,                     // id на CoinGecko, например "bitcoin"
    val symbol: String,                 // BTC
    val name: String,
    val dropAlertPct: Double = 10.0,    // будильник при падении за 24 часа на столько процентов
    val buyBelow: Double? = null,       // будильник, когда цена ниже этого уровня (в евро)
    val amount: Double? = null,         // сколько у вас монет
    val avgCost: Double? = null,        // средняя цена покупки, €
)

@Serializable
data class CoinQuote(
    val price: Double,
    val change24h: Double?,
    val change7d: Double?,
    val high24h: Double?,
    val low24h: Double?,
    val ath: Double?,
    val athChange: Double?,             // насколько ниже исторического максимума, %
    val marketCap: Double?,
    val rank: Int?,
    val image: String?,
    val spark: List<Double> = emptyList(),
    val time: Long,
)

@Serializable
data class NewsItem(
    val title: String,
    val original: String,
    val link: String,
    val source: String,
    val sourceUrl: String,
    val time: Long,
    val topic: String,
    val rating: Int,                    // 2 хорошо, 1 следить, 0 плохо
)

@Serializable
data class CryptoData(
    val coins: List<Coin> = Defaults.coins,
    val quotes: Map<String, CoinQuote> = emptyMap(),
    val fearGreed: Int? = null,
    val fearGreedText: String? = null,
    val marketCapChange: Double? = null,    // весь крипторынок за 24 часа, %
    val btcDominance: Double? = null,
    val news: List<NewsItem> = emptyList(),
    val lastNewsFetch: Long = 0,
    val alerts: Map<String, Int> = emptyMap(),  // монета -> уровень сигнала (чтобы звенело один раз)
    val log: List<String> = emptyList(),
    val soundOn: Boolean = true,
    val notificationsOn: Boolean = true,
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 7 * 60,
    val lastUpdate: Long = 0,
)

object Defaults {
    val coins = listOf(
        Coin("bitcoin", "BTC", "Bitcoin"),
        Coin("ethereum", "ETH", "Ethereum"),
        Coin("solana", "SOL", "Solana", dropAlertPct = 12.0),
        Coin("ripple", "XRP", "XRP", dropAlertPct = 12.0),
        Coin("binancecoin", "BNB", "BNB"),
    )
}

object CryptoStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var flow: MutableStateFlow<CryptoData>? = null

    @Synchronized
    fun state(ctx: Context): StateFlow<CryptoData> {
        flow?.let { return it }
        val raw = ctx.applicationContext.getSharedPreferences("crypto", Context.MODE_PRIVATE).getString("data", null)
        val d = raw?.let { runCatching { json.decodeFromString(CryptoData.serializer(), it) }.getOrNull() } ?: CryptoData()
        return MutableStateFlow(d).also { flow = it }
    }

    fun get(ctx: Context): CryptoData = state(ctx).value

    @Synchronized
    fun update(ctx: Context, change: (CryptoData) -> CryptoData) {
        val f = state(ctx) as MutableStateFlow
        val next = change(f.value)
        ctx.applicationContext.getSharedPreferences("crypto", Context.MODE_PRIVATE).edit()
            .putString("data", json.encodeToString(CryptoData.serializer(), next)).apply()
        f.value = next
    }
}

object Fmt {
    fun eur(v: Double): String {
        val digits = when { v >= 1000 -> 0; v >= 1 -> 2; v >= 0.01 -> 4; else -> 6 }
        return "€" + String.format(java.util.Locale.US, "%,.${digits}f", v).replace(',', ' ')
    }

    fun big(v: Double): String = when {
        v >= 1e12 -> String.format(java.util.Locale.US, "€%.2f трлн", v / 1e12)
        v >= 1e9 -> String.format(java.util.Locale.US, "€%.1f млрд", v / 1e9)
        else -> String.format(java.util.Locale.US, "€%.0f млн", v / 1e6)
    }

    fun pct(v: Double?): String = v?.let { String.format(java.util.Locale.US, "%+.2f%%", it) } ?: "—"
}
