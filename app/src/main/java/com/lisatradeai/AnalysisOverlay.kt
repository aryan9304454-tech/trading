package com.lisatradeai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Transparent full-screen on-chart scenario overlay.
 * Draws shaded Resistance/Support zones, Current Price blue line + right-edge pill,
 * Mid-Resistance green pill, dual branching bullish (green) & bearish (red) candlestick
 * bar paths with arrow tips, callout cards, header pill, and compact legend box.
 */
class AnalysisOverlay(
    context: Context,
    @Suppress("UNUSED_PARAMETER") private val windowManager: WindowManager
) : View(context) {
    private val resBandFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x28EF4444; style = Paint.Style.FILL }
    private val resLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEF4444.toInt(); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val resCardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEEFED7D7.toInt(); style = Paint.Style.FILL }
    private val supBandFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2810B981; style = Paint.Style.FILL }
    private val supLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF16A34A.toInt(); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val supCardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEED1FAE5.toInt(); style = Paint.Style.FILL }
    private val curLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1D4ED8.toInt(); strokeWidth = 3.5f; style = Paint.Style.STROKE }
    private val curTagFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B63E5.toInt(); style = Paint.Style.FILL }
    private val greenTagFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF16A34A.toInt(); style = Paint.Style.FILL }
    private val bullFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF159957.toInt(); style = Paint.Style.FILL }
    private val bullWick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF159957.toInt(); strokeWidth = 2.6f; style = Paint.Style.STROKE }
    private val bearFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDC2626.toInt(); style = Paint.Style.FILL }
    private val bearWick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDC2626.toInt(); strokeWidth = 2.6f; style = Paint.Style.STROKE }
    private val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF0081630.toInt(); style = Paint.Style.FILL }
    private val legendFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF0FFFFFF.toInt(); style = Paint.Style.FILL }
    private val legendStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFCBD5E1.toInt(); strokeWidth = 2f; style = Paint.Style.STROKE }
    private val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 26f; isFakeBoldText = true }
    private val whiteSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFBFDBFE.toInt(); textSize = 18f }
    private val tagText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val tagSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE2E8F0.toInt(); textSize = 13f; textAlign = Paint.Align.CENTER }
    private val cardTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt(); textSize = 20f; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val cardSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E293B.toInt(); textSize = 17f; textAlign = Paint.Align.CENTER }
    private val legendText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt(); textSize = 18f; isFakeBoldText = true }

    private var actionLabel = "WAIT"
    private var curPriceText = "—"
    private var resRangeText = "(—)"
    private var supRangeText = "(—)"
    private var midResText = "—"
    private var bullTargetText = "(Target: —)"
    private var bearTargetText = "(Target: —)"
    private var hasData = false

    fun update(result: AnalysisResult) {
        hasData = result.candles >= 8
        val tp = result.tradePlan
        if (tp != null) {
            actionLabel = "${tp.action} (${tp.alignedCount}/4)"
            val fmt = { v: Double? -> MarketAnalysis.formatLevel(v, tp.calibrated, tp.unit) }
            val sup = tp.support ?: 0.0
            val res = tp.resistance ?: 0.0
            val cur = tp.entryPrice ?: ((sup + res) / 2.0)
            val span = max(1.0, res - sup)
            val midRes = cur + span * 0.28
            curPriceText = fmt(cur)
            resRangeText = "(${fmt(res - span * 0.05)} – ${fmt(res)})"
            supRangeText = "(${fmt(sup)} – ${fmt(sup + span * 0.06)})"
            midResText = fmt(midRes)
            bullTargetText = "(Target: ${fmt(tp.target1 ?: (cur + span * 0.45))} – ${fmt(tp.target2 ?: (res - span * 0.06))})"
            bearTargetText = "(Target: ${fmt(cur - span * 0.14)} – ${fmt(sup)})"
        } else {
            actionLabel = result.trend
            curPriceText = result.bullishLevel?.let { "%.0f".format(it) } ?: "—"
        }
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 100f || h < 100f) return

        val axisX = w * 0.84f
        val resTopY = h * 0.14f
        val resBotY = h * 0.175f
        val supTopY = h * 0.78f
        val supBotY = h * 0.818f
        val curY = h * 0.62f
        val midResY = h * 0.48f
        val originX = w * 0.56f

        // 1. Resistance Zone shaded band
        c.drawRect(0f, resTopY, axisX, resBotY, resBandFill)
        c.drawLine(0f, resTopY, axisX, resTopY, resLine)
        c.drawLine(0f, resBotY, axisX, resBotY, resLine)
        val resRect = RectF(w * 0.54f, resTopY - 62f, axisX - 18f, resTopY - 8f)
        c.drawRoundRect(resRect, 10f, 10f, resCardFill)
        c.drawRoundRect(resRect, 10f, 10f, resLine)
        c.drawText("Resistance Zone", resRect.centerX(), resRect.top + 22f, cardTitle)
        c.drawText(resRangeText, resRect.centerX(), resRect.top + 44f, cardSub)

        // 2. Support Zone shaded band
        c.drawRect(0f, supTopY, axisX, supBotY, supBandFill)
        c.drawLine(0f, supTopY, axisX, supTopY, supLine)
        c.drawLine(0f, supBotY, axisX, supBotY, supLine)
        val supRect = RectF(w * 0.58f, supBotY + 10f, axisX - 18f, supBotY + 64f)
        c.drawRoundRect(supRect, 10f, 10f, supCardFill)
        c.drawRoundRect(supRect, 10f, 10f, supLine)
        c.drawText("Support Zone", supRect.centerX(), supRect.top + 22f, cardTitle)
        c.drawText(supRangeText, supRect.centerX(), supRect.top + 44f, cardSub)

        // 3. Current Price blue horizontal line + right-edge pill
        c.drawLine(0f, curY, axisX, curY, curLine)
        val curTag = RectF(axisX, curY - 26f, w - 8f, curY + 26f)
        c.drawRoundRect(curTag, 6f, 6f, curTagFill)
        c.drawText(curPriceText, curTag.centerX(), curY - 2f, tagText)
        c.drawText("(Current Price)", curTag.centerX(), curY + 16f, tagSub)

        // 4. Mid / Breakout Resistance green line + right-edge pill
        c.drawLine(originX + 90f, midResY, axisX, midResY, supLine)
        val midTag = RectF(axisX, midResY - 24f, w - 8f, midResY + 24f)
        c.drawRoundRect(midTag, 6f, 6f, greenTagFill)
        c.drawText(midResText, midTag.centerX(), midResY - 2f, tagText)
        c.drawText("(Resistance)", midTag.centerX(), midResY + 15f, tagSub)

        if (hasData) {
            // 5. Bullish Scenario — ascending green candlestick bars + arrow tip
            val bullSteps = listOf(
                0.00f to 0.14f, 0.12f to 0.08f, 0.09f to 0.24f, 0.22f to 0.18f,
                0.20f to 0.36f, 0.34f to 0.44f, 0.42f to 0.37f, 0.38f to 0.58f,
                0.56f to 0.52f, 0.54f to 0.72f, 0.70f to 0.66f, 0.68f to 0.86f,
                0.84f to 0.98f
            )
            val bullEndY = resBotY + (curY - resBotY) * 0.28f
            val bullSpanX = max(140f, axisX - originX - 42f)
            val bullSlot = bullSpanX / bullSteps.size
            bullSteps.forEachIndexed { idx, (oR, cR) ->
                val cx = originX + idx * bullSlot + bullSlot * 0.5f
                val oy = curY + (bullEndY - curY) * oR
                val cy = curY + (bullEndY - curY) * cR
                drawCandle(c, cx, oy, cy, max(6f, bullSlot * 0.54f), bullFill, bullWick)
            }
            val bTipX = originX + bullSpanX + 8f
            val bTipY = bullEndY - 10f
            drawArrow(c, bTipX, bTipY, atan2(bullEndY - curY, bullSpanX), 14f, bullFill)
            val bullCard = RectF(originX + 12f, bullEndY - 68f, axisX - 16f, bullEndY - 12f)
            c.drawRoundRect(bullCard, 10f, 10f, supCardFill)
            c.drawRoundRect(bullCard, 10f, 10f, supLine)
            c.drawText("Bullish Scenario", bullCard.centerX(), bullCard.top + 22f, cardTitle)
            c.drawText(bullTargetText, bullCard.centerX(), bullCard.top + 44f, cardSub)

            // 6. Bearish Scenario — descending red candlestick bars + arrow tip
            val bearSteps = listOf(
                0.00f to 0.16f, 0.14f to 0.10f, 0.11f to 0.30f, 0.28f to 0.24f,
                0.26f to 0.48f, 0.45f to 0.40f, 0.42f to 0.68f, 0.66f to 0.84f,
                0.82f to 0.98f
            )
            val bearEndY = supBotY - 10f
            val bearSpanX = bullSpanX * 0.62f
            val bearSlot = bearSpanX / bearSteps.size
            bearSteps.forEachIndexed { idx, (oR, cR) ->
                val cx = originX + idx * bearSlot + bearSlot * 0.5f
                val oy = curY + (bearEndY - curY) * oR
                val cy = curY + (bearEndY - curY) * cR
                drawCandle(c, cx, oy, cy, max(6f, bearSlot * 0.54f), bearFill, bearWick)
            }
            val rTipX = originX + bearSpanX + 8f
            val rTipY = bearEndY + 10f
            drawArrow(c, rTipX, rTipY, atan2(bearEndY - curY, bearSpanX), 14f, bearFill)
            val bearCard = RectF(originX + 70f, curY + 18f, axisX - 16f, curY + 74f)
            c.drawRoundRect(bearCard, 10f, 10f, resCardFill)
            c.drawRoundRect(bearCard, 10f, 10f, resLine)
            c.drawText("Bearish Scenario", bearCard.centerX(), bearCard.top + 22f, cardTitle)
            c.drawText(bearTargetText, bearCard.centerX(), bearCard.top + 44f, cardSub)
        }

        // 7. Top-left dark navy header badge
        val headerRect = RectF(20f, 44f, min(w * 0.58f, 520f), 112f)
        c.drawRoundRect(headerRect, 12f, 12f, headerFill)
        c.drawText("Lisa Trade AI – Future Movement", headerRect.left + 20f, headerRect.top + 32f, whiteTitle)
        c.drawText("Bias: $actionLabel  •  Live Screen Overlay", headerRect.left + 20f, headerRect.top + 56f, whiteSmall)

        // 8. Bottom-left compact Legend
        val legRect = RectF(20f, h - 148f, 226f, h - 42f)
        c.drawRoundRect(legRect, 8f, 8f, legendFill)
        c.drawRoundRect(legRect, 8f, 8f, legendStroke)
        c.drawRect(36f, legRect.top + 18f, 54f, legRect.top + 36f, bullFill)
        c.drawText("Bullish Path", 66f, legRect.top + 33f, legendText)
        c.drawRect(36f, legRect.top + 48f, 54f, legRect.top + 66f, bearFill)
        c.drawText("Bearish Path", 66f, legRect.top + 63f, legendText)
        c.drawLine(36f, legRect.top + 86f, 56f, legRect.top + 86f, curLine)
        c.drawText("Current Price", 66f, legRect.top + 92f, legendText)
    }

    private fun drawCandle(c: Canvas, cx: Float, oy: Float, cy: Float, bodyW: Float, fill: Paint, wick: Paint) {
        val top = min(oy, cy)
        val bot = max(top + 5f, max(oy, cy))
        c.drawLine(cx, top - 8f, cx, bot + 8f, wick)
        c.drawRect(cx - bodyW / 2f, top, cx + bodyW / 2f, bot, fill)
    }

    private fun drawArrow(c: Canvas, tx: Float, ty: Float, angle: Float, size: Float, fill: Paint) {
        val p = Path()
        p.moveTo(tx, ty)
        p.lineTo(tx - size * cos(angle - 0.55f), ty - size * sin(angle - 0.55f))
        p.lineTo(tx - size * cos(angle + 0.55f), ty - size * sin(angle + 0.55f))
        p.close()
        c.drawPath(p, fill)
    }
}
