package com.swordfish.lemuroid.common.drawable

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.ColorUtils

/**
 * Offline fallback cover shaped like a game cartridge (or a disc for disc-based
 * systems), with the full game title printed on the label. Replaces the old
 * letter-only [TextDrawable] so libraries whose names never match the libretro
 * thumbnail database (e.g. Chinese ROM names) still get a meaningful cover.
 *
 * All geometry is proportional to [bounds], so it renders at any tile size.
 */
class CartridgeDrawable(
    private val title: String,
    private val systemId: String,
    private val accentColor: Int,
) : Drawable() {
    private enum class Style { GB, GBC, GBA, NDS, GENERIC, DISC }

    private val style =
        when (systemId.lowercase()) {
            "gb" -> Style.GB
            "gbc" -> Style.GBC
            "gba" -> Style.GBA
            "nds" -> Style.NDS
            "psx", "psp", "scd" -> Style.DISC
            else -> Style.GENERIC
        }

    private val bodyColor =
        when (style) {
            Style.GB -> Color.rgb(196, 196, 196)
            Style.GBC -> ColorUtils.blendARGB(accentColor, Color.WHITE, 0.55f)
            Style.GBA -> Color.rgb(51, 51, 51)
            Style.NDS -> Color.rgb(227, 227, 227)
            Style.GENERIC -> Color.rgb(90, 90, 90)
            Style.DISC -> Color.rgb(30, 30, 30)
        }

    private val labelColor = Color.rgb(245, 242, 232)
    private val titleColor = Color.rgb(20, 20, 20)

    private val bodyPaint = fillPaint(bodyColor)
    private val outlinePaint =
        strokePaint(darken(bodyColor, 0.6f)).apply { strokeWidth = 0f }
    private val ridgePaint = strokePaint(darken(bodyColor, 0.78f))
    private val notchPaint = fillPaint(darken(bodyColor, 0.7f))
    private val labelPaint = fillPaint(labelColor)
    private val stripPaint = fillPaint(accentColor)
    private val discGroovePaint = strokePaint(Color.rgb(58, 58, 58))
    private val holePaint = fillPaint(Color.rgb(17, 17, 17))

    private val titlePaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titleColor
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
    private val stripPaintText =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private val allPaints =
        listOf(
            bodyPaint, outlinePaint, ridgePaint, notchPaint, labelPaint,
            stripPaint, discGroovePaint, holePaint, titlePaint, stripPaintText,
        )

    private var alpha = 255
    private var colorFilter: ColorFilter? = null

    private val path = Path()
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        allPaints.forEach {
            it.alpha = alpha
            it.colorFilter = colorFilter
        }
        val s = minOf(b.width(), b.height()).toFloat()
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        if (style == Style.DISC) drawDisc(canvas, s) else drawCartridge(canvas, s)
        canvas.restore()
    }

    private fun drawCartridge(canvas: Canvas, s: Float) {
        val left = 0.08f * s
        val top = 0.06f * s
        val right = 0.92f * s
        val bottom = 0.94f * s
        val w = right - left
        val h = bottom - top
        val r = 0.035f * s
        val cut = 0.12f * w
        val cutLeft = style == Style.GBA

        outlinePaint.strokeWidth = 0.012f * s
        path.reset()
        if (cutLeft) {
            path.moveTo(left + cut, top)
            path.lineTo(right - r, top)
            path.quadTo(right, top, right, top + r)
            path.lineTo(right, bottom - r)
            path.quadTo(right, bottom, right - r, bottom)
            path.lineTo(left + r, bottom)
            path.quadTo(left, bottom, left, bottom - r)
            path.lineTo(left, top + cut)
            path.close()
        } else {
            path.moveTo(left + r, top)
            path.lineTo(right - cut, top)
            path.lineTo(right, top + cut)
            path.lineTo(right, bottom - r)
            path.quadTo(right, bottom, right - r, bottom)
            path.lineTo(left + r, bottom)
            path.quadTo(left, bottom, left, bottom - r)
            path.lineTo(left, top + r)
            path.quadTo(left, top, left + r, top)
            path.close()
        }
        canvas.drawPath(path, bodyPaint)
        canvas.drawPath(path, outlinePaint)

        if (style == Style.GB || style == Style.GBC || style == Style.NDS) {
            ridgePaint.strokeWidth = 0.012f * s
            val x0 = left + 0.10f * w
            val x1 = right - 0.16f * w
            for (f in floatArrayOf(0.05f, 0.09f, 0.13f)) {
                val y = top + f * h
                canvas.drawLine(x0, y, x1, y, ridgePaint)
            }
        }

        val lx = left + 0.11f * w
        val rx = right - 0.11f * w
        val ly = top + (if (style == Style.GBA) 0.16f else 0.21f) * h
        val ry = bottom - 0.09f * h
        val lr = 0.02f * s
        val labelW = rx - lx
        val labelH = ry - ly
        val stripH = 0.17f * labelH

        rect.set(lx, ly, rx, ry)
        canvas.drawRoundRect(rect, lr, lr, stripPaint)
        path.reset()
        path.moveTo(lx, ly + stripH)
        path.lineTo(rx, ly + stripH)
        path.lineTo(rx, ry - lr)
        path.quadTo(rx, ry, rx - lr, ry)
        path.lineTo(lx + lr, ry)
        path.quadTo(lx, ry, lx, ry - lr)
        path.close()
        canvas.drawPath(path, labelPaint)

        val systemLabel = systemLabel()
        if (systemLabel.isNotEmpty()) {
            val pad = 0.04f * labelW
            val layout =
                fitLayout(
                    systemLabel, stripPaintText, (labelW - 2 * pad).toInt(),
                    (stripH * 0.72f).toInt(), 1, stripH * 0.5f,
                )
            canvas.save()
            canvas.translate(
                lx + (labelW - layout.width) / 2f,
                ly + (stripH - layout.height) / 2f,
            )
            layout.draw(canvas)
            canvas.restore()
        }

        if (title.isNotEmpty()) {
            val padX = 0.06f * labelW
            val padY = 0.07f * labelH
            val tx = lx + padX
            val ty = ly + stripH + padY
            val maxW = (labelW - 2 * padX).toInt()
            val maxH = (ry - ty - padY).toInt()
            if (maxW > 0 && maxH > 0) {
                val layout = fitLayout(title, titlePaint, maxW, maxH, 4, maxH * 0.30f)
                canvas.save()
                canvas.translate(tx, ty + (maxH - layout.height) / 2f)
                layout.draw(canvas)
                canvas.restore()
            }
        }

        rect.set(
            left + 0.33f * w, bottom - 0.055f * h,
            left + 0.67f * w, bottom - 0.02f * h,
        )
        canvas.drawRect(rect, notchPaint)
    }

    private fun drawDisc(canvas: Canvas, s: Float) {
        val cx = s / 2f
        val cy = s / 2f
        val radius = 0.44f * s
        canvas.drawCircle(cx, cy, radius, bodyPaint)
        discGroovePaint.strokeWidth = 0.008f * s
        for (f in floatArrayOf(0.95f, 0.85f, 0.75f)) {
            canvas.drawCircle(cx, cy, radius * f, discGroovePaint)
        }
        val labelRadius = radius * 0.60f
        stripPaint.color = ColorUtils.blendARGB(accentColor, Color.WHITE, 0.35f)
        canvas.drawCircle(cx, cy, labelRadius, stripPaint)
        stripPaint.color = accentColor

        if (title.isNotEmpty()) {
            val maxW = (labelRadius * 1.05f).toInt()
            val maxH = (labelRadius * 0.8f).toInt()
            val layout = fitLayout(title, titlePaint, maxW, maxH, 3, maxH * 0.28f)
            canvas.save()
            canvas.translate(cx - layout.width / 2f, cy - layout.height / 2f)
            layout.draw(canvas)
            canvas.restore()
        }

        canvas.drawCircle(cx, cy, radius * 0.10f, holePaint)
    }

    private fun fitLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        maxHeight: Int,
        maxLines: Int,
        startSize: Float,
    ): StaticLayout {
        var size = startSize.coerceAtLeast(4f)
        var layout: StaticLayout
        while (true) {
            paint.textSize = size
            layout =
                StaticLayout.Builder
                    .obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(maxLines)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .setLineSpacing(0f, 1.05f)
                    .build()
            if (layout.height <= maxHeight || size <= 5f) break
            size *= 0.9f
        }
        return layout
    }

    private fun systemLabel(): String =
        when (systemId.lowercase()) {
            "gb" -> "GAME BOY"
            "gbc" -> "GAME BOY COLOR"
            "gba" -> "GAME BOY ADVANCE"
            "nds" -> "NINTENDO DS"
            "nes" -> "NES"
            "snes" -> "SUPER NES"
            "md" -> "MEGA DRIVE"
            "psx" -> "PLAYSTATION"
            "psp" -> "PSP"
            else -> systemId.uppercase()
        }

    private fun fillPaint(color: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }

    private fun strokePaint(color: Int) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
        }

    private fun darken(color: Int, factor: Float): Int =
        Color.rgb(
            (Color.red(color) * factor).toInt(),
            (Color.green(color) * factor).toInt(),
            (Color.blue(color) * factor).toInt(),
        )

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = -1

    override fun getIntrinsicHeight(): Int = -1

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        this.colorFilter = colorFilter
        invalidateSelf()
    }
}
