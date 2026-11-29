package com.swordfish.lemuroid.common.drawable

import android.graphics.Bitmap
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
 * Offline cover shaped like the real cartridge of each system (GB/GBC grip-ridged
 * grey cart, wide dark GBA cart with a top-left bevel, small NDS cart with a side
 * notch, tall NES cart with bottom grooves, rounded SNES/MD/N64 carts, discs for
 * disc-based systems). When [labelArt] is given the artwork is printed on the
 * label instead of text; otherwise the clean game title is printed.
 *
 * All geometry is proportional to [bounds], so it renders at any tile size.
 */
class CartridgeDrawable(
    private val title: String,
    private val systemId: String,
    private val accentColor: Int,
    private val labelArt: Bitmap? = null,
) : Drawable() {
    private enum class Style { GB, GBC, GBA, NDS, NES, SNES, MD, N64, GENERIC, DISC }

    private val style =
        when (systemId.lowercase()) {
            "gb" -> Style.GB
            "gbc" -> Style.GBC
            "gba" -> Style.GBA
            "nds" -> Style.NDS
            "nes" -> Style.NES
            "snes" -> Style.SNES
            "md" -> Style.MD
            "n64" -> Style.N64
            "psx", "psp", "scd" -> Style.DISC
            else -> Style.GENERIC
        }

    private val bodyColor =
        when (style) {
            Style.GB -> Color.rgb(196, 196, 196)
            Style.GBC -> ColorUtils.blendARGB(accentColor, Color.WHITE, 0.55f)
            Style.GBA -> Color.rgb(51, 51, 51)
            Style.NDS -> Color.rgb(227, 227, 227)
            Style.NES -> Color.rgb(74, 74, 74)
            Style.SNES -> Color.rgb(168, 168, 168)
            Style.MD -> Color.rgb(26, 26, 26)
            Style.N64 -> Color.rgb(120, 120, 120)
            Style.GENERIC -> Color.rgb(90, 90, 90)
            Style.DISC -> Color.rgb(30, 30, 30)
        }

    private val labelColor = Color.rgb(245, 242, 232)
    private val titleColor = Color.rgb(20, 20, 20)

    private val bodyPaint = fillPaint(bodyColor)
    private val outlinePaint = strokePaint(darken(bodyColor, 0.6f))
    private val ridgePaint = strokePaint(darken(bodyColor, 0.78f))
    private val labelPaint = fillPaint(labelColor)
    private val labelBorderPaint = strokePaint(accentColor)
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val discGroovePaint = strokePaint(Color.rgb(58, 58, 58))
    private val discLabelPaint = fillPaint(Color.WHITE)
    private val holePaint = fillPaint(Color.rgb(17, 17, 17))

    private val titlePaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titleColor
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private val allPaints =
        listOf(
            bodyPaint, outlinePaint, ridgePaint, labelPaint, labelBorderPaint,
            artPaint, discGroovePaint, discLabelPaint, holePaint, titlePaint,
        )

    private var alpha = 255
    private var colorFilter: ColorFilter? = null

    private val path = Path()
    private val rect = RectF()

    private data class LayoutKey(
        val width: Int,
        val maxHeight: Int,
        val maxLines: Int,
        val startSize: Float,
    )

    private var cachedLayoutKey: LayoutKey? = null
    private var cachedLayout: StaticLayout? = null
    private var cachedTextSize = 0f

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
        // Real-world proportions: GB/GBC tall, GBA wide and short, NDS small square.
        val bw =
            when (style) {
                Style.GB, Style.GBC -> 0.78f
                Style.GBA -> 0.88f
                Style.NDS -> 0.70f
                Style.NES -> 0.72f
                Style.SNES, Style.MD, Style.N64 -> 0.84f
                else -> 0.80f
            }
        val bh =
            when (style) {
                Style.GB, Style.GBC -> 0.86f
                Style.GBA -> 0.64f
                Style.NDS -> 0.76f
                Style.NES -> 0.88f
                Style.SNES, Style.MD, Style.N64 -> 0.78f
                else -> 0.84f
            }
        val w = bw * s
        val h = bh * s
        val left = (s - w) / 2f
        val top = (s - h) / 2f
        val right = left + w
        val bottom = top + h

        val roundedTop = style == Style.SNES || style == Style.MD || style == Style.N64
        val r = if (roundedTop) 0.02f * s else 0.018f * s
        val topR = if (roundedTop) 0.10f * w else r
        val bevelLeft = style == Style.GBA
        val cut =
            when (style) {
                Style.GB, Style.GBC -> 0.13f * w
                Style.GBA -> 0.10f * w
                Style.NDS -> 0.12f * w
                Style.GENERIC -> 0.10f * w
                else -> 0f
            }
        // Side keying notch: GBA on the right edge, NDS on the left edge.
        val notchDepth = if (style == Style.GBA || style == Style.NDS) 0.045f * w else 0f
        val notchY0 = top + 0.10f * h
        val notchY1 = top + 0.24f * h

        outlinePaint.strokeWidth = 0.012f * s
        path.reset()
        if (bevelLeft) {
            path.moveTo(left + cut, top)
        } else {
            path.moveTo(left + topR, top)
        }
        if (cut > 0f && !bevelLeft) {
            path.lineTo(right - cut, top)
            path.lineTo(right, top + cut)
        } else {
            path.lineTo(right - topR, top)
            path.quadTo(right, top, right, top + topR)
        }
        if (style == Style.GBA) {
            path.lineTo(right, notchY0)
            path.lineTo(right - notchDepth, notchY0)
            path.lineTo(right - notchDepth, notchY1)
            path.lineTo(right, notchY1)
        }
        path.lineTo(right, bottom - r)
        path.quadTo(right, bottom, right - r, bottom)
        path.lineTo(left + r, bottom)
        path.quadTo(left, bottom, left, bottom - r)
        if (style == Style.NDS) {
            path.lineTo(left, notchY1)
            path.lineTo(left + notchDepth, notchY1)
            path.lineTo(left + notchDepth, notchY0)
            path.lineTo(left, notchY0)
        }
        if (bevelLeft) {
            path.lineTo(left, top + cut)
        } else {
            path.lineTo(left, top + topR)
            path.quadTo(left, top, left + topR, top)
        }
        path.close()
        canvas.drawPath(path, bodyPaint)
        canvas.drawPath(path, outlinePaint)

        ridgePaint.strokeWidth = 0.012f * s
        when (style) {
            Style.GB, Style.GBC ->
                for (f in floatArrayOf(0.045f, 0.075f, 0.105f, 0.135f)) {
                    val y = top + f * h
                    canvas.drawLine(left + 0.08f * w, y, right - 0.08f * w, y, ridgePaint)
                }
            Style.NDS ->
                for (f in floatArrayOf(0.06f, 0.10f)) {
                    val y = top + f * h
                    canvas.drawLine(left + 0.15f * w, y, right - 0.15f * w, y, ridgePaint)
                }
            Style.NES ->
                for (f in floatArrayOf(0.06f, 0.10f, 0.14f, 0.18f)) {
                    val y = bottom - f * h
                    canvas.drawLine(left + 0.10f * w, y, right - 0.10f * w, y, ridgePaint)
                }
            Style.GENERIC ->
                for (f in floatArrayOf(0.05f, 0.09f, 0.13f)) {
                    val y = top + f * h
                    canvas.drawLine(left + 0.10f * w, y, right - 0.16f * w, y, ridgePaint)
                }
            else -> {}
        }

        val labelFx0: Float
        val labelFx1: Float
        val labelFy0: Float
        val labelFy1: Float
        when (style) {
            Style.GB, Style.GBC -> {
                labelFx0 = 0.10f; labelFx1 = 0.90f; labelFy0 = 0.22f; labelFy1 = 0.94f
            }
            Style.GBA -> {
                labelFx0 = 0.08f; labelFx1 = 0.92f; labelFy0 = 0.14f; labelFy1 = 0.90f
            }
            Style.NDS -> {
                labelFx0 = 0.10f; labelFx1 = 0.90f; labelFy0 = 0.16f; labelFy1 = 0.94f
            }
            Style.NES -> {
                labelFx0 = 0.10f; labelFx1 = 0.90f; labelFy0 = 0.06f; labelFy1 = 0.66f
            }
            Style.SNES, Style.MD, Style.N64 -> {
                labelFx0 = 0.12f; labelFx1 = 0.88f; labelFy0 = 0.18f; labelFy1 = 0.86f
            }
            else -> {
                labelFx0 = 0.11f; labelFx1 = 0.89f; labelFy0 = 0.21f; labelFy1 = 0.91f
            }
        }
        val lx = left + labelFx0 * w
        val rx = left + labelFx1 * w
        val ly = top + labelFy0 * h
        val ry = top + labelFy1 * h
        val labelW = rx - lx
        val labelH = ry - ly
        val lr = 0.02f * s

        val art = labelArt
        if (art != null && art.width > 0 && art.height > 0) {
            // Printed label: keep the artwork's aspect ratio inside the label area.
            val ar = art.width.toFloat() / art.height
            var aw = labelW
            var ah = aw / ar
            if (ah > labelH) {
                ah = labelH
                aw = ah * ar
            }
            val ax = lx + (labelW - aw) / 2f
            val ay = ly + (labelH - ah) / 2f
            rect.set(ax, ay, ax + aw, ay + ah)
            canvas.drawBitmap(art, null, rect, artPaint)
            labelBorderPaint.strokeWidth = 0.015f * s
            canvas.drawRect(rect, labelBorderPaint)
        } else {
            rect.set(lx, ly, rx, ry)
            canvas.drawRoundRect(rect, lr, lr, labelPaint)
            labelBorderPaint.strokeWidth = 0.015f * s
            canvas.drawRoundRect(rect, lr, lr, labelBorderPaint)

            if (title.isNotEmpty()) {
                val padX = 0.08f * labelW
                val padY = 0.10f * labelH
                val tx = lx + padX
                val ty = ly + padY
                val maxW = (labelW - 2 * padX).toInt()
                val maxH = (labelH - 2 * padY).toInt()
                if (maxW > 0 && maxH > 0) {
                    val layout = fitLayout(title, titlePaint, maxW, maxH, 4, maxH * 0.30f)
                    canvas.save()
                    canvas.translate(tx, ty + (maxH - layout.height) / 2f)
                    layout.draw(canvas)
                    canvas.restore()
                }
            }
        }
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
        discLabelPaint.color = ColorUtils.blendARGB(accentColor, Color.WHITE, 0.35f)
        canvas.drawCircle(cx, cy, labelRadius, discLabelPaint)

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
        // draw() runs on every frame while the library scrolls, and the loop below builds a
        // StaticLayout per candidate size — pure allocation churn. Reuse the previous result
        // for unchanged geometry, restoring paint.textSize because a cached layout renders
        // with the size it was built at.
        val key = LayoutKey(width, maxHeight, maxLines, startSize)
        cachedLayout?.let {
            if (cachedLayoutKey == key) {
                paint.textSize = cachedTextSize
                return it
            }
        }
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
        cachedLayoutKey = key
        cachedLayout = layout
        cachedTextSize = paint.textSize
        return layout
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
