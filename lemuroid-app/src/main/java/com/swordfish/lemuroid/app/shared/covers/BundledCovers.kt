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
 * Box art bundled in assets/covers.
 *
 * Matching is filename-driven: the cleaned ROM title (whitespace removed, console prefix
 * stripped) must contain a cover's core name, longest first, so 宝可梦黑2 wins over 宝可梦黑
 * and 宝可梦红宝石 wins over 宝可梦红. Chinese fan names go through [CN_ALIASES] and English
 * ROM names through [ALIASES]; both tables are applied longest-key-first so a longer
 * variant can never be eaten by a shorter one (灵魂之银 must not be reduced by 魂之银).
 */
object BundledCovers {
    data class Model(val asset: String, val title: String, val systemId: String, val accent: Int)

    private data class Asset(val core: String, val stem: String, val file: String)

    /** Console names commonly glued in front of a ROM title; stripped before matching. */
    private val PREFIXES =
        listOf("精灵宝可梦", "宝可梦", "神奇宝贝", "宠物小精灵", "口袋妖怪", "口袋怪兽")

    /**
     * Chinese fan names mapped to the canonical core name, longest key first.
     * HeartGold: 心金 / 心之金 / 心灵之金 / 金之心 / 心灵金 / 金心.
     * SoulSilver: 魂银 / 魂之银 / 灵魂之银 / 银之魂 / 灵魂银 / 银魂.
     */
    private val CN_ALIASES =
        listOf(
            "心灵之金" to "心金",
            "金之心" to "心金",
            "心之金" to "心金",
            "心灵金" to "心金",
            "金心" to "心金",
            "灵魂之银" to "魂银",
            "银之魂" to "魂银",
            "魂之银" to "魂银",
            "灵魂银" to "魂银",
            "银魂" to "魂银",
            "太阳" to "日",
            "月亮" to "月",
        ).sortedByDescending { it.first.length }

    /** English ROM names mapped to the asset stem, longest key first. */
    private val ALIASES =
        listOf(
            "heartgold" to "宝可梦心金",
            "soulsilver" to "宝可梦魂银",
            "leafgreen" to "宝可梦叶绿",
            "firered" to "宝可梦火红",
            "black2" to "宝可梦黑2",
            "white2" to "宝可梦白2",
            "platinum" to "宝可梦白金",
            "diamond" to "宝可梦钻石",
            "pearl" to "宝可梦珍珠",
            "emerald" to "宝可梦绿宝石",
            "sapphire" to "宝可梦蓝宝石",
            "ruby" to "宝可梦红宝石",
            "crystal" to "宝可梦水晶",
            "yellow" to "宝可梦黄",
            "pikachu" to "宝可梦黄",
            "moon" to "宝可梦月",
            "sun" to "宝可梦日",
            "silver" to "宝可梦银",
            "gold" to "宝可梦金",
            "black" to "宝可梦黑",
            "white" to "宝可梦白",
            "green" to "宝可梦绿",
            "blue" to "宝可梦蓝",
            "red" to "宝可梦红",
        ).sortedByDescending { it.first.length }

    @Volatile private var cached: List<Asset>? = null

    /** Bundled covers, longest core name first so a longer match always wins. */
    private fun assets(context: Context): List<Asset> {
        cached?.let { return it }
        return synchronized(this) {
            cached
                ?: runCatching {
                    context.assets.list("covers")
                        ?.filter { it.endsWith(".jpg") || it.endsWith(".png") }
                        ?.map {
                            val stem = it.substringBeforeLast('.')
                            Asset(stripPrefixes(stem), stem, it)
                        }
                        ?.sortedByDescending { it.core.length }
                        ?: emptyList()
                }.getOrDefault(emptyList()).also { cached = it }
        }
    }

    private fun stripPrefixes(name: String): String = PREFIXES.fold(name.lowercase()) { acc, p -> acc.replace(p, "") }

    /** Normalizes a ROM title for matching: no whitespace, console prefix and fan names unified. */
    private fun normalize(title: String): String {
        var out = stripPrefixes(title).replace(Regex("\\s+"), "")
        CN_ALIASES.forEach { (from, to) -> out = out.replace(from, to) }
        return out
    }

    fun modelFor(
        context: Context,
        game: Game,
    ): Model? {
        val clean = GameUtils.cleanTitle(game.title)
        val compact = normalize(clean)
        val list = assets(context)
        val matched =
            list.firstOrNull { it.core.isNotEmpty() && compact.contains(it.core) }
                ?: ALIASES
                    .firstOrNull { compact.contains(it.first) }
                    ?.second
                    ?.let { stem -> list.firstOrNull { it.stem == stem } }
                ?: return null
        return Model(matched.file, clean, game.systemId, ColorUtils.randomColor(game.title))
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
                context.assets.open("covers/${model.asset}").use { BitmapFactory.decodeStream(it) }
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
