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
 * Box art bundled in assets/covers. Matching is filename-driven and happens in three
 * layers, all of them pure string work so they can be unit-tested without Android:
 *
 *  1. the normalised Chinese title contains the image's stem — longest stem first, so
 *     `宝可梦黑2` wins over `宝可梦黑` and `宝可梦红宝石` over `宝可梦红`;
 *  2. otherwise the stem minus its brand prefix must appear in the title (`口袋妖怪心金`
 *     still finds `宝可梦心金`), which covers users who drop 宝可梦/口袋妖怪/…;
 *  3. otherwise the space-free lowercase English title contains a squashed alias
 *     (`Pokemon - Black Version 2` → `blackversion2` → 宝可梦黑2), longest alias first.
 */
object BundledCovers {
    data class Model(val asset: String, val title: String, val systemId: String, val accent: Int)

    /** Brand prefixes users may drop when renaming a ROM. */
    private val BRAND_PREFIXES = listOf("精灵宝可梦", "宠物小精灵", "口袋怪兽", "口袋妖怪", "神奇宝贝", "宝可梦")

    /** Spellings of the same game that must normalise onto one canonical stem. */
    private val VARIANTS =
        listOf(
            "心灵之金" to "心金",
            "心之金" to "心金",
            "心灵金" to "心金",
            "金之心" to "心金",
            "金心" to "心金",
            "灵魂之银" to "魂银",
            "魂之银" to "魂银",
            "灵魂银" to "魂银",
            "银之魂" to "魂银",
            "银魂" to "魂银",
            "太阳" to "日",
            "月亮" to "月",
        ).sortedByDescending { it.first.length }

    /** English release names → canonical Chinese stem, matched against the squashed title. */
    private val ENGLISH_ALIASES =
        listOf(
            "heart gold" to "宝可梦心金",
            "heartgold" to "宝可梦心金",
            "soul silver" to "宝可梦魂银",
            "soulsilver" to "宝可梦魂银",
            "leaf green" to "宝可梦叶绿",
            "leafgreen" to "宝可梦叶绿",
            "fire red" to "宝可梦火红",
            "firered" to "宝可梦火红",
            "black version 2" to "宝可梦黑2",
            "black 2" to "宝可梦黑2",
            "black2" to "宝可梦黑2",
            "white version 2" to "宝可梦白2",
            "white 2" to "宝可梦白2",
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
        ).map { squashEnglish(it.first) to it.second }
            .sortedByDescending { it.first.length }

    @Volatile private var cached: List<Pair<String, String>>? = null

    /** (filename stem, full filename), longest stem first. */
    private fun assets(context: Context): List<Pair<String, String>> {
        cached?.let { return it }
        return synchronized(this) {
            cached
                ?: runCatching {
                    context.assets.list("covers")
                        ?.filter { it.endsWith(".jpg") || it.endsWith(".png") }
                        ?.map { it.substringBeforeLast('.') to it }
                        ?.sortedByDescending { it.first.length }
                        ?: emptyList()
                }.getOrDefault(emptyList()).also { if (it.isNotEmpty()) cached = it }
        }
    }

    fun modelFor(context: Context, game: Game): Model? {
        val clean = GameUtils.cleanTitle(game.title)
        val list = assets(context)
        val stem = pickStem(clean, list.map { it.first }) ?: return null
        val asset = list.firstOrNull { it.first == stem }?.second ?: return null
        return Model(asset, clean, game.systemId, ColorUtils.randomColor(game.title))
    }

    /** Pure matcher: returns the asset stem to use, or null when nothing matches. */
    internal fun pickStem(
        cleanTitle: String,
        stems: List<String>,
        aliases: List<Pair<String, String>> = ENGLISH_ALIASES,
    ): String? {
        val compact = normaliseChinese(cleanTitle)
        for (stem in stems.sortedByDescending { it.length }) {
            if (compact.contains(stem)) return stem
            val core = stemCore(stem)
            // A two-character-or-longer core may appear anywhere (黑2 in 宝可梦黑2汉化版), but a
            // single character only counts as a title suffix — otherwise 宝可梦日月 would match 月
            // and any mention of 黑 anywhere would match 宝可梦黑.
            if (core.length >= 2 && compact.contains(core)) return stem
            if (core.length == 1 && compact.endsWith(core)) return stem
        }
        val squashed = squashEnglish(cleanTitle)
        return aliases.firstOrNull { squashed.contains(it.first) }?.second
    }

    private fun normaliseChinese(title: String): String {
        var out = title.filterNot { it.isWhitespace() }
        for ((from, to) in VARIANTS) out = out.replace(from, to)
        return out
    }

    private fun stemCore(stem: String): String {
        val prefix = BRAND_PREFIXES.firstOrNull { stem.startsWith(it) } ?: return stem
        return stem.removePrefix(prefix)
    }

    private fun squashEnglish(title: String): String =
        title
            .lowercase()
            .filterNot { it.isWhitespace() || it == '-' || it == '_' || it == '.' || it == ':' }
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
