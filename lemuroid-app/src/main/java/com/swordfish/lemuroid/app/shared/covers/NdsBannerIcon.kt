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
 * Reads the icon embedded in a Nintendo DS ROM banner — the artwork ships inside the game
 * file, so no network or name matching is needed.
 *
 * Banner versions 1..3 carry a 4bpp 32x32 icon plus a 16-colour palette (banner record
 * 0x240 bytes). DSi-enhanced banners (version 0x0103) switch to an 8bpp icon with a
 * 256-colour palette and a longer record (0x23C0 bytes), so they must be decoded
 * separately instead of being pushed through the 4bpp layout, which produced noise.
 */
object NdsBannerIcon {
    /** Custom Coil model: a plain String would be mapped to Uri before fetcher lookup. */
    data class Model(val fileUri: String)

    private const val HEADER_SIZE = 0x80
    private const val BANNER_DS_BYTES = 0x240
    private const val BANNER_DSI_BYTES = 0x23C0
    private const val DSI_VERSION = 0x0103
    private const val ICON_OFFSET = 0x20
    private const val DS_PALETTE_OFFSET = 0x220
    private const val DSI_PALETTE_OFFSET = 0x420

    fun modelFor(game: Game): Model = Model(game.fileUri)

    fun read(context: Context, fileUri: String): Bitmap? =
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(fileUri))?.use { input ->
                val header = ByteArray(HEADER_SIZE)
                if (!readFully(input, header)) return null
                if (!hasNdsMagic(header)) return null
                val bannerOffset = readLe32(header, 0x68)
                if (bannerOffset < 0x200) return null
                if (!skipFully(input, bannerOffset.toLong() - HEADER_SIZE)) return null

                val versionBytes = ByteArray(2)
                if (!readFully(input, versionBytes)) return null
                val version = readLe16(versionBytes, 0)
                val dsi = version == DSI_VERSION
                if (!dsi && version !in 1..3) return null

                val banner = ByteArray(if (dsi) BANNER_DSI_BYTES else BANNER_DS_BYTES)
                banner[0] = versionBytes[0]
                banner[1] = versionBytes[1]
                if (!readFully(input, banner, 2)) return null

                decode(banner, dsi)
            }
        }.getOrNull()

    /**
     * Every DS ROM carries 24 FF AE 51 at 0x0C; DSi-enhanced cartridges use 24 FF AE 53.
     * Without this check a renamed non-ROM file would be parsed as a banner.
     */
    private fun hasNdsMagic(header: ByteArray): Boolean =
        (header[0x0C].toInt() and 0xFF) == 0x24 &&
            (header[0x0D].toInt() and 0xFF) == 0xFF &&
            (header[0x0E].toInt() and 0xFF) == 0xAE &&
            ((header[0x0F].toInt() and 0xFF) == 0x51 || (header[0x0F].toInt() and 0xFF) == 0x53)

    private fun decode(banner: ByteArray, dsi: Boolean): Bitmap? {
        val paletteSize = if (dsi) 256 else 16
        val paletteOffset = if (dsi) DSI_PALETTE_OFFSET else DS_PALETTE_OFFSET
        val palette = IntArray(paletteSize)
        for (i in 0 until paletteSize) {
            val at = paletteOffset + i * 2
            if (at + 1 >= banner.size) return null
            val v = readLe16(banner, at)
            val r = (v and 0x1F) shl 3
            val g = ((v shr 5) and 0x1F) shl 3
            val b = ((v shr 10) and 0x1F) shl 3
            palette[i] = if (i == 0) Color.TRANSPARENT else Color.rgb(r, g, b)
        }
        val icon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (tile in 0 until 16) {
            val tileX = (tile % 4) * 8
            val tileY = (tile / 4) * 8
            val tileStart = ICON_OFFSET + tile * if (dsi) 64 else 32
            for (py in 0 until 8) {
                for (px in 0 until 8) {
                    val index =
                        if (dsi) {
                            val at = tileStart + py * 8 + px
                            if (at >= banner.size) return null
                            banner[at].toInt() and 0xFF
                        } else {
                            val at = tileStart + (py * 8 + px) / 2
                            if (at >= banner.size) return null
                            val byte = banner[at].toInt() and 0xFF
                            if (px % 2 == 0) byte and 0x0F else byte shr 4
                        }
                    icon.setPixel(tileX + px, tileY + py, palette[index])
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

    private fun readLe16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int = 0): Boolean {
        var got = offset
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
