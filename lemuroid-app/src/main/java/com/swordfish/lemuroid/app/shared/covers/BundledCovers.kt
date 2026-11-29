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
 * Box art bundled in assets/covers. Matching is filename-driven: the cleaned game
 * title (whitespace removed) must contain the image's filename stem, longest stem
 * first (宝可梦黑2 before 宝可梦黑, 宝可梦红宝石 before 宝可梦红). English ROM
 * names go through a fixed alias table, not fuzzy guessing.
 */
object BundledCovers {
    data class Model(val asset: String, val title: String, val systemId: String, val accent: Int)

    private val ALIASES =
        listOf(
            "heart gold" to "宝可梦心金",
            "heartgold" to "宝可梦心金",
            "soul silver" to "宝可梦魂银",
            "soulsilver" to "宝可梦魂银",
            "leaf green" to "宝可梦叶绿",
            "leafgreen" to "宝可梦叶绿",
            "fire red" to "宝可梦火红",
            "firered" to "宝可梦火红",
            "black 2" to "宝可梦黑2",
            "black2" to "宝可梦黑2",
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
        ).sortedByDescending { it.first.length }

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
                }.getOrDefault(emptyList()).also { cached = it }
        }
    }

    fun modelFor(context: Context, game: Game): Model? {
        val clean = GameUtils.cleanTitle(game.title)
        // User-confirmed equivalences: ROM titles may write these variants.
        val compact =
            clean.replace(Regex("\\s+"), "")
                .replace("心之金", "心金")
                .replace("魂之银", "魂银")
                .replace("心灵之金", "心金")
                .replace("灵魂之银", "魂银")
                .replace("太阳", "日")
                .replace("月亮", "月")
        val lower = clean.lowercase()
        val list = assets(context)
        val stem =
            list.firstOrNull { compact.contains(it.first) }?.first
                ?: ALIASES.firstOrNull { lower.contains(it.first) }?.second
                ?: return null
        val asset = list.firstOrNull { it.first == stem }?.second ?: return null
        return Model(asset, clean, game.systemId, ColorUtils.randomColor(game.title))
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
