package com.swordfish.lemuroid.app.shared.covers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import com.swordfish.lemuroid.app.utils.games.GameUtils
import com.swordfish.lemuroid.common.drawable.CartridgeDrawable
import com.swordfish.lemuroid.common.graphics.ColorUtils
import com.swordfish.lemuroid.lib.library.db.entity.Game

/**
 * Box art bundled in assets/covers, matched to a game by title keywords and
 * checked against its system. The art is printed on the cartridge label of a
 * [CartridgeDrawable] composite, so the home grid shows real artwork instead of
 * text while keeping the physical cartridge silhouette of each system.
 */
object BundledCovers {
    data class Model(val asset: String, val title: String, val systemId: String, val accent: Int)

    fun modelFor(game: Game): Model? {
        val t = GameUtils.cleanTitle(game.title).lowercase()
        val sys = game.systemId
        val key =
            when {
                t.contains("水晶") || t.contains("crystal") -> "gbc_crystal"
                t.contains("绿宝石") || t.contains("emerald") -> "gba_emerald"
                t.contains("红宝石") || t.contains("ruby") -> "gba_ruby"
                t.contains("蓝宝石") || t.contains("sapphire") -> "gba_sapphire"
                t.contains("火红") || t.contains("firered") -> "gba_firered"
                t.contains("叶绿") || t.contains("leafgreen") -> "gba_leafgreen"
                t.contains("心金") || t.contains("心之金") || t.contains("heartgold") -> "nds_heartgold"
                t.contains("魂银") || t.contains("魂之银") || t.contains("soulsilver") -> "nds_soulsilver"
                t.contains("钻石") || t.contains("diamond") -> "nds_diamond"
                t.contains("珍珠") || t.contains("pearl") -> "nds_pearl"
                t.contains("白金") || t.contains("platinum") -> "nds_platinum"
                t.contains("黑2") || t.contains("black2") -> null
                t.contains("白2") || t.contains("white2") -> null
                t.contains("黑") || t.contains("black") -> "nds_black"
                t.contains("白") || t.contains("white") -> "nds_white"
                sys == "gbc" && (t.contains("金") || t.contains("gold")) -> "gbc_gold"
                sys == "gbc" && (t.contains("银") || t.contains("silver")) -> "gbc_silver"
                sys == "gb" && (t.contains("黄") || t.contains("yellow") || t.contains("皮卡丘")) -> "gb_yellow"
                sys == "gb" && (t.contains("红") || t.contains("red")) -> "gb_red"
                sys == "gb" && (t.contains("绿") || t.contains("green")) -> "gb_green"
                sys == "gb" && (t.contains("蓝") || t.contains("blue")) -> "gb_blue"
                else -> null
            } ?: return null
        if (key.substringBefore('_') != sys) return null
        return Model(key, GameUtils.cleanTitle(game.title), sys, ColorUtils.randomColor(game.title))
    }
}

/** Coil fetcher rendering bundled box art onto the system's cartridge silhouette. */
class BundledCoverFetcher(
    private val context: Context,
    private val model: BundledCovers.Model,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val art =
            runCatching {
                context.assets.open("covers/${model.asset}.jpg").use { BitmapFactory.decodeStream(it) }
            }.getOrNull() ?: return null
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        CartridgeDrawable(model.title, model.systemId, model.accent, art).apply {
            setBounds(0, 0, 512, 512)
            draw(Canvas(out))
        }
        return DrawableResult(out.toDrawable(context.resources), isSampled = false, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<BundledCovers.Model> {
        override fun create(
            data: BundledCovers.Model,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = BundledCoverFetcher(options.context, data)
    }
}
