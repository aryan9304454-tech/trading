package com.lisatradeai

import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MarketSnapshot(
    val provider: String,
    val symbol: String,
    val currency: String,
    val candles: List<Candle>,
    val latestPrice: Double,
    val latestCandleTime: String
)

object MarketDataClient {
    private val symbolPattern = Regex("^[A-Za-z0-9.^=_-]{1,24}$")

    fun fetch(provider: String, rawSymbol: String): MarketSnapshot {
        val symbol = rawSymbol.trim()
        if (!symbolPattern.matches(symbol)) {
            throw IllegalArgumentException("Enter a valid ticker, such as ^NSEI, RELIANCE.NS, AAPL, or BTCUSDT.")
        }
        return when (provider) {
            "yahoo" -> fetchYahoo(symbol)
            "binance" -> fetchBinance(symbol)
            else -> throw IllegalArgumentException("Choose Yahoo Finance or Binance.")
        }
    }

    private fun fetchYahoo(symbol: String): MarketSnapshot {
        val encodedSymbol = Uri.encode(symbol)
        val url = URL(
            "https://query1.finance.yahoo.com/v8/finance/chart/$encodedSymbol?range=5d&interval=5m&events=history"
        )
        val json = readJson(url)
        val chart = json.optJSONObject("chart")
            ?: throw IOException("Yahoo Finance returned an invalid chart response.")
        if (!chart.isNull("error")) {
            throw IOException("Yahoo Finance rejected this ticker. Check the symbol and try again.")
        }
        val result = chart.optJSONArray("result")?.optJSONObject(0)
            ?: throw IOException("No Yahoo Finance data was found for $symbol.")
        val timestamps = result.optJSONArray("timestamp")
            ?: throw IOException("Yahoo Finance returned no candle timestamps.")
        val quote = result.optJSONObject("indicators")
            ?.optJSONArray("quote")
            ?.optJSONObject(0)
            ?: throw IOException("Yahoo Finance returned no OHLC candles.")
        val opens = quote.optJSONArray("open")
        val highs = quote.optJSONArray("high")
        val lows = quote.optJSONArray("low")
        val closes = quote.optJSONArray("close")
        val candles = readCandles(timestamps, opens, highs, lows, closes)
        val meta = result.optJSONObject("meta")
        val currency = meta?.optString("currency").orEmpty().ifBlank { "price units" }
        val latestTime = timestamps.optLong(timestamps.length() - 1, 0)
        return MarketSnapshot(
            provider = "Yahoo Finance public chart endpoint (5-minute candles)",
            symbol = meta?.optString("symbol").orEmpty().ifBlank { symbol.uppercase(Locale.US) },
            currency = currency,
            candles = candles,
            latestPrice = candles.last().close,
            latestCandleTime = formatUtc(latestTime)
        )
    }

    private fun fetchBinance(symbol: String): MarketSnapshot {
        if (!symbol.matches(Regex("^[A-Za-z0-9]{5,20}$"))) {
            throw IllegalArgumentException("Enter a Binance spot pair such as BTCUSDT or ETHUSDT.")
        }
        val url = URL(
            "https://api.binance.com/api/v3/klines?symbol=${symbol.uppercase(Locale.US)}&interval=1m&limit=100"
        )
        val rows = try {
            JSONArray(readBody(url))
        } catch (error: JSONException) {
            throw IOException("Binance returned invalid candle data.", error)
        }
        val candles = mutableListOf<Candle>()
        var latestTime = 0L
        for (index in 0 until rows.length()) {
            val row = rows.optJSONArray(index) ?: continue
            if (row.length() < 5) continue
            val timestamp = row.optLong(0, 0)
            val candle = Candle(
                open = row.optString(1).toDoubleOrNull() ?: continue,
                high = row.optString(2).toDoubleOrNull() ?: continue,
                low = row.optString(3).toDoubleOrNull() ?: continue,
                close = row.optString(4).toDoubleOrNull() ?: continue
            )
            if (!isValid(candle)) continue
            candles += candle
            latestTime = timestamp / 1000
        }
        requireCandles(candles)
        val pair = symbol.uppercase(Locale.US)
        val quoteCurrency = listOf("USDT", "USDC", "BUSD", "BTC", "ETH", "BNB", "EUR", "FDUSD")
            .firstOrNull { pair.endsWith(it) }
            ?: "price units"
        return MarketSnapshot(
            provider = "Binance public spot API (1-minute candles)",
            symbol = pair,
            currency = quoteCurrency,
            candles = candles,
            latestPrice = candles.last().close,
            latestCandleTime = formatUtc(latestTime)
        )
    }

    private fun readCandles(
        timestamps: JSONArray,
        opens: JSONArray?,
        highs: JSONArray?,
        lows: JSONArray?,
        closes: JSONArray?
    ): List<Candle> {
        if (opens == null || highs == null || lows == null || closes == null) {
            throw IOException("The market-data provider returned incomplete OHLC data.")
        }
        val candles = mutableListOf<Candle>()
        for (index in 0 until timestamps.length()) {
            val candle = Candle(
                open = opens.numberAt(index) ?: continue,
                high = highs.numberAt(index) ?: continue,
                low = lows.numberAt(index) ?: continue,
                close = closes.numberAt(index) ?: continue
            )
            if (!isValid(candle)) continue
            candles += candle
        }
        requireCandles(candles)
        return candles
    }

    private fun JSONArray.numberAt(index: Int): Double? {
        if (isNull(index)) return null
        return try {
            getDouble(index).takeIf { it.isFinite() }
        } catch (_: JSONException) {
            null
        }
    }

    private fun isValid(candle: Candle): Boolean =
        candle.open.isFinite() && candle.high.isFinite() && candle.low.isFinite() && candle.close.isFinite() &&
            candle.open > 0 && candle.high > 0 && candle.low > 0 && candle.close > 0 &&
            candle.high >= candle.low &&
            candle.high >= maxOf(candle.open, candle.close) &&
            candle.low <= minOf(candle.open, candle.close)

    private fun requireCandles(candles: List<Candle>) {
        if (candles.size < 8) {
            throw IOException("The provider returned fewer than 8 valid candles; try another ticker.")
        }
    }

    private fun readJson(url: URL): JSONObject {
        return try {
            JSONObject(readBody(url))
        } catch (error: JSONException) {
            throw IOException("The market-data provider returned invalid JSON.", error)
        }
    }

    private fun readBody(url: URL): String {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "LisaTradeAI/0.4 Android")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (text.length + count > 1_000_000) {
                        throw IOException("Market-data response exceeded the size limit.")
                    }
                    text.append(buffer, 0, count)
                }
                text.toString()
            }.orEmpty()
            if (status !in 200..299) {
                throw IOException("Market-data request failed (HTTP $status). Try again later.")
            }
            if (body.isBlank()) throw IOException("The market-data provider returned an empty response.")
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun formatUtc(epochSeconds: Long): String {
        if (epochSeconds <= 0) return "timestamp unavailable"
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
            .withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochSecond(epochSeconds))
    }
}
