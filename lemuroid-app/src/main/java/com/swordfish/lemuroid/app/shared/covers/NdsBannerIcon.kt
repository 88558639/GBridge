package com.swordfish.lemuroid.app.shared.covers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import com.swordfish.lemuroid.lib.library.db.entity.Game
import java.io.InputStream

/**
 * Reads the icon embedded in a Nintendo DS ROM banner, the same idea Azahar uses
 * for 3DS SMDH icons: the artwork ships inside the game file, so no network or
 * name matching is needed. The 32x32 4bpp tile icon is decoded with the banner
 * palette and composited nearest-neighbour onto a square background.
 */
object NdsBannerIcon {
    /** Custom Coil model: a plain String would be mapped to Uri before fetcher lookup. */
    data class Model(val fileUri: String)

    fun modelFor(game: Game): Model = Model(game.fileUri)

    fun read(context: Context, fileUri: String): Bitmap? {
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(fileUri))?.use { input ->
                val header = ByteArray(0x80)
                if (!readFully(input, header)) return null
                val bannerOffset = readLe32(header, 0x68)
                if (bannerOffset < 0x200) return null
                if (!skipFully(input, bannerOffset.toLong() - header.size)) return null
                val banner = ByteArray(0x240)
                if (!readFully(input, banner)) return null
                val version = (banner[0].toInt() and 0xFF) or ((banner[1].toInt() and 0xFF) shl 8)
                if (version !in intArrayOf(1, 2, 3, 0x0103)) return null
                decode(banner)
            }
        }.getOrNull()
    }

    private fun decode(banner: ByteArray): Bitmap {
        val palette = IntArray(16)
        for (i in 0 until 16) {
            val v =
                (banner[0x220 + i * 2].toInt() and 0xFF) or
                    ((banner[0x221 + i * 2].toInt() and 0xFF) shl 8)
            val r = (v and 0x1F) shl 3
            val g = ((v shr 5) and 0x1F) shl 3
            val b = ((v shr 10) and 0x1F) shl 3
            palette[i] = if (i == 0) Color.TRANSPARENT else Color.rgb(r, g, b)
        }
        val icon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (tile in 0 until 16) {
            val tileX = (tile % 4) * 8
            val tileY = (tile / 4) * 8
            for (py in 0 until 8) {
                for (px in 0 until 8) {
                    val byte = banner[0x20 + tile * 32 + (py * 8 + px) / 2].toInt() and 0xFF
                    val nibble = if (px % 2 == 0) byte and 0x0F else byte shr 4
                    icon.setPixel(tileX + px, tileY + py, palette[nibble])
                }
            }
        }
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(26, 26, 26))
        val paint = Paint().apply { isFilterBitmap = false }
        canvas.drawBitmap(icon, null, Rect(96, 96, 416, 416), paint)
        return out
    }

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun readFully(input: InputStream, buffer: ByteArray): Boolean {
        var got = 0
        while (got < buffer.size) {
            val n = input.read(buffer, got, buffer.size - got)
            if (n < 0) return false
            got += n
        }
        return true
    }

    private fun skipFully(input: InputStream, bytes: Long): Boolean {
        var left = bytes
        while (left > 0) {
            val n = input.skip(left)
            if (n <= 0) {
                if (input.read() < 0) return false
                left--
            } else {
                left -= n
            }
        }
        return true
    }
}

/** Coil fetcher serving [NdsBannerIcon.Model] from the ROM itself. */
class NdsBannerFetcher(private val context: Context, private val model: NdsBannerIcon.Model) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bitmap = NdsBannerIcon.read(context, model.fileUri) ?: return null
        return DrawableResult(
            bitmap.toDrawable(context.resources),
            isSampled = false,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<NdsBannerIcon.Model> {
        override fun create(
            data: NdsBannerIcon.Model,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = NdsBannerFetcher(options.context, data)
    }
}
