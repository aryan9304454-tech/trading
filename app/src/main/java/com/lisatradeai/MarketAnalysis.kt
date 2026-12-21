package com.lisatradeai

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class Candle(val open: Double, val high: Double, val low: Double, val close: Double)
data class Indicators(val ema20: Double?, val rsi14: Double?, val macd: Double?, val atr14: Double?)
data class PriceAxis(val topPrice: Double, val bottomPrice: Double, val symbol: String)
data class TradePlan(
    val action: String,
    val alignedCount: Int,
    val calibrated: Boolean,
    val unit: String,
    val entryPrice: Double?,
    val stopLoss: Double?,
    val target1: Double?,
    val target2: Double?,
    val support: Double?,
    val resistance: Double?,
    val summary: String
)
data class AnalysisResult(
    val candles: Int,
    val trend: String,
    val indicators: Indicators,
    val bullishLevel: Double?,
    val bearishLevel: Double?,
    val note: String,
    val tradePlan: TradePlan? = null
)

object MarketAnalysis {
    @Volatile private var priceAxis: PriceAxis? = null

    fun setPriceAxis(topPrice: Double, bottomPrice: Double, symbol: String) {
        if (topPrice > bottomPrice) {
            priceAxis = PriceAxis(topPrice, bottomPrice, symbol.trim())
        }
    }

    fun clearPriceAxis() {
        priceAxis = null
    }

    fun formatLevel(value: Double?, calibrated: Boolean, unit: String): String {
        if (value == null) return "—"
        if (!calibrated) return "%.1f px".format(value)
        val digits = if (abs(value) >= 10.0) 2 else 4
        return "${unit}%.${digits}f".format(value)
    }

    fun detectCandles(bitmap: Bitmap): List<Candle> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 10 || h < 10) return emptyList()
        val startX = 0
        val endX = w
        val startY = 0
        val endY = h
        val axis = priceAxis
        val ySpan = max(1, endY - startY).toDouble()
        fun yToPrice(y: Int): Double = if (axis != null && axis.topPrice > axis.bottomPrice) {
            axis.bottomPrice + ((endY - y) / ySpan) * (axis.topPrice - axis.bottomPrice)
        } else {
            (h - y).toDouble()
        }

        val stepY = max(1, h / 700)
        val active = BooleanArray(w)
        val tops = IntArray(w) { h }
        val bottoms = IntArray(w) { -1 }
        val sample = IntArray(w)
        for (x in startX until endX) {
            var count = 0
            var top = h
            var bottom = -1
            var green = 0
            var red = 0
            for (y in startY until endY step stepY) {
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val b = c and 255
                val isGreen = g > 105 && g > r * 1.22 && g > b * 1.08
                val isRed = r > 115 && r > g * 1.22 && r > b * 1.12
                if (isGreen || isRed) {
                    count++
                    top = min(top, y)
                    bottom = max(bottom, y)
                    if (isGreen) green++ else red++
                }
            }
            if (count >= 2 && bottom - top >= 4) {
                active[x] = true
                tops[x] = top
                bottoms[x] = bottom
                sample[x] = if (green >= red) 1 else -1
            }
        }

        val result = mutableListOf<Candle>()
        var x = startX
        while (x < endX) {
            if (!active[x]) { x++; continue }
            val start = x
            var top = tops[x]
            var bottom = bottoms[x]
            var up = 0
            var down = 0
            while (x < endX && active[x]) {
                top = min(top, tops[x])
                bottom = max(bottom, bottoms[x])
                if (sample[x] > 0) up++ else down++
                x++
            }
            val high = yToPrice(top)
            val low = yToPrice(bottom)
            val span = (high - low).coerceAtLeast(if (axis != null) 0.0001 else 1.0)
            val bullish = up >= down
            val body = if (axis != null) span * 0.24 else max(2.0, span * 0.42)
            val open = if (bullish) low + body else high - body
            val close = if (bullish) high - body else low + body
            if (start < x) result.add(Candle(open, high, low, close))
        }
        return result.takeLast(180)
    }

    fun calculate(c: List<Candle>): Indicators {
        val closes = c.map { it.close }
        if (closes.isEmpty()) return Indicators(null, null, null, null)
        val ema20 = ema(closes, 20)
        val ema12 = ema(closes, 12)
        val ema26 = ema(closes, 26)
        val macd = if (ema12 != null && ema26 != null) ema12 - ema26 else null
        val rsi = if (closes.size >= 2) {
            val changes = closes.zipWithNext { a, b -> b - a }.takeLast(14)
            val divisor = max(1, changes.size).toDouble()
            val gains = changes.filter { it > 0 }.sum() / divisor
            val losses = -changes.filter { it < 0 }.sum() / divisor
            when {
                losses == 0.0 && gains == 0.0 -> 50.0
                losses == 0.0 -> 100.0
                else -> 100.0 - 100.0 / (1.0 + gains / losses)
            }
        } else null
        val atr = if (c.size >= 2) c.takeLast(14).map { it.high - it.low }.average() else null
        return Indicators(ema20, rsi, macd, atr)
    }

    private fun ema(values: List<Double>, period: Int): Double? {
        if (values.isEmpty()) return null
        val alpha = 2.0 / (period + 1.0)
        return values.drop(1).fold(values.first()) { e, v -> alpha * v + (1 - alpha) * e }
    }

    fun analyze(c: List<Candle>): AnalysisResult = analyze(c, priceAxis)

    fun analyzeMarket(candles: List<Candle>, currency: String): AnalysisResult {
        val prefix = when (currency.uppercase()) {
            "USD", "USDT", "USDC", "BUSD", "FDUSD" -> "$"
            "INR" -> "₹"
            "EUR" -> "€"
            "GBP" -> "£"
            "JPY" -> "¥"
            else -> "$currency "
        }
        return analyze(candles, PriceAxis(1.0, 0.0, prefix))
    }

    private fun analyze(c: List<Candle>, axis: PriceAxis?): AnalysisResult {
        val ind = calculate(c)
        val calibrated = axis != null && axis.topPrice > axis.bottomPrice
        val unit = if (calibrated && axis != null) axis.symbol else "px"
        if (c.size < 8) {
            val emptyPlan = TradePlan("WAIT", 0, calibrated, unit, null, null, null, null, null, null,
                "Need at least 8 visible candle-like marks before computing Buy/Sell zones.")
            return AnalysisResult(c.size, "Insufficient chart data", ind, null, null,
                "Need at least 8 visible candle-like marks. Try a zoomed chart with clear green/red candles.", emptyPlan)
        }

        val last = c.last().close
        val recent8 = c.takeLast(8)
        val recent20 = c.takeLast(20)
        val support = recent20.minOf { it.low }
        val resistance = recent20.maxOf { it.high }
        val atr = ind.atr14 ?: max((resistance - support) / 10.0, if (calibrated) 0.01 else 4.0)
        val slope = recent8.last().close - recent8.first().close
        val slopeThreshold = if (calibrated) atr * 0.2 else 3.0
        val trend = when {
            slope > slopeThreshold -> "Upward trend"
            slope < -slopeThreshold -> "Downward trend"
            else -> "Sideways / range"
        }

        val ema20 = ind.ema20 ?: last
        val macd = ind.macd ?: 0.0
        val rsi = ind.rsi14 ?: 50.0
        var bull = 0
        var bear = 0
        if (slope > slopeThreshold) bull++ else if (slope < -slopeThreshold) bear++
        if (last > ema20) bull++ else if (last < ema20) bear++
        if (macd > 0.0) bull++ else if (macd < 0.0) bear++
        if (rsi <= 28.0 || rsi in 52.0..71.9) bull++ else if (rsi >= 72.0 || rsi in 28.1..48.0) bear++

        val action = when {
            bull >= 3 && rsi < 76.0 -> "BUY"
            bear >= 3 && rsi > 24.0 -> "SELL"
            else -> "WAIT"
        }
        val aligned = max(bull, bear)

        val plan = when (action) {
            "BUY" -> {
                val entry = min(last, (last + ema20) / 2.0)
                val rawStop = min(entry - atr * 1.35, support - atr * 0.25)
                val risk = max(atr * 0.85, min(entry - rawStop, atr * 2.4))
                val sl = entry - risk
                val tp1 = entry + risk * 1.5
                val tp2 = entry + risk * 2.5
                TradePlan(action, aligned, calibrated, unit, entry, sl, tp1, tp2, support, resistance,
                    "$bull/4 checks bullish. Buy near ${formatLevel(entry, calibrated, unit)}, SL ${formatLevel(sl, calibrated, unit)}, targets ${formatLevel(tp1, calibrated, unit)} / ${formatLevel(tp2, calibrated, unit)}.")
            }
            "SELL" -> {
                val entry = max(last, (last + ema20) / 2.0)
                val rawStop = max(entry + atr * 1.35, resistance + atr * 0.25)
                val risk = max(atr * 0.85, min(rawStop - entry, atr * 2.4))
                val sl = entry + risk
                val tp1 = entry - risk * 1.5
                val tp2 = entry - risk * 2.5
                TradePlan(action, aligned, calibrated, unit, entry, sl, tp1, tp2, support, resistance,
                    "$bear/4 checks bearish. Sell near ${formatLevel(entry, calibrated, unit)}, SL ${formatLevel(sl, calibrated, unit)}, targets ${formatLevel(tp1, calibrated, unit)} / ${formatLevel(tp2, calibrated, unit)}.")
            }
            else -> {
                TradePlan(action, aligned, calibrated, unit, last, support - atr * 0.35, resistance, resistance + atr * 1.5, support, resistance,
                    "Mixed signals ($bull bull / $bear bear). Watch breakout above ${formatLevel(resistance, calibrated, unit)} or breakdown below ${formatLevel(support, calibrated, unit)}.")
            }
        }

        val note = if (calibrated) {
            "Rule-based levels from calibrated chart bounds. Educational estimate, not financial advice."
        } else {
            "Call LisaAndroid.setPriceAxis(top, bottom, symbol) to convert pixel units to real prices. Not financial advice."
        }
        return AnalysisResult(c.size, trend, ind, last + atr, last - atr, note, plan)
    }

    fun format(r: AnalysisResult): String = buildString {
        val tp = r.tradePlan
        append("Lisa Trade AI • OFFLINE ANALYSIS\n")
        if (tp != null) {
            append("Signal: ${tp.action} (${tp.alignedCount}/4 checks aligned)\n")
            val entryLbl = if (tp.action == "SELL") "Sell Entry" else "Buy Entry"
            append("$entryLbl: ${formatLevel(tp.entryPrice, tp.calibrated, tp.unit)} | SL: ${formatLevel(tp.stopLoss, tp.calibrated, tp.unit)}\n")
            append("TP1 (1:1.5): ${formatLevel(tp.target1, tp.calibrated, tp.unit)} | TP2 (1:2.5): ${formatLevel(tp.target2, tp.calibrated, tp.unit)}\n")
            append("Support: ${formatLevel(tp.support, tp.calibrated, tp.unit)} | Resistance: ${formatLevel(tp.resistance, tp.calibrated, tp.unit)}\n")
        }
        append("Candle-like marks: ${r.candles}\nTrend: ${r.trend}\n")
        append("EMA20: ${r.indicators.ema20?.let { "%.2f".format(it) } ?: "—"}\n")
        append("RSI14: ${r.indicators.rsi14?.let { "%.1f".format(it) } ?: "—"}\n")
        append("MACD: ${r.indicators.macd?.let { "%.2f".format(it) } ?: "—"}\n")
        append("ATR14: ${r.indicators.atr14?.let { "%.2f".format(it) } ?: "—"}\n")
        append(r.note)
    }

    fun formatMarket(r: AnalysisResult, snapshot: MarketSnapshot): String = buildString {
        append("Lisa Trade AI • ONLINE MARKET DATA\n")
        append("Source: ${snapshot.provider}\n")
        append("Symbol: ${snapshot.symbol}\n")
        append("Latest candle: ${snapshot.latestCandleTime}\n")
        append("Latest price: ${formatLevel(snapshot.latestPrice, true, r.tradePlan?.unit ?: snapshot.currency)}\n")
        append(format(r).substringAfter('\n').substringBeforeLast('\n'))
        append("\nIndicators and rule-based scenario levels use provider OHLC candles. Public feeds may be delayed or incomplete; these are not validated forecasts or financial advice.")
    }
}
