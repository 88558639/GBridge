package com.swordfish.lemuroid.app.utils.games

import android.content.Context
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.entity.Game

class GameUtils {
    companion object {
        /**
         * Display name stripped of ROM-scene noise: region/revision/translation tags in
         * brackets and trailing hack suffixes ("…-免通讯251版", "…386修正昼夜版").
         * Falls back to the raw title if cleaning would leave nothing.
         */
        fun cleanTitle(raw: String): String {
            var title =
                raw
                    .replace(Regex("\\([^)]*\\)"), "")
                    .replace(Regex("\\[[^]]*\\]"), "")
                    .replace(Regex("【[^】]*】"), "")
                    .replace('_', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
            title = title.replace(Regex("[-–—][^-–—]*版$"), "").trim()
            title =
                title
                    .replace(
                        Regex("(免通讯\\d*|386修正|493修正|修正昼夜|昼夜|修正|汉化|官译|大字|完美)*(版)?$"),
                        "",
                    ).trim()
            return title.ifBlank { raw }
        }

        fun getGameSubtitle(
            context: Context,
            game: Game,
        ): String {
            val systemName = getSystemNameForGame(context, game)
            val developerName =
                if (game.developer?.isNotBlank() == true) {
                    "- ${game.developer}"
                } else {
                    ""
                }
            return "$systemName $developerName"
        }

        private fun getSystemNameForGame(
            context: Context,
            game: Game,
        ): String {
            val systemTitleResource = GameSystem.findById(game.systemId).shortTitleResId
            return context.getString(systemTitleResource)
        }
    }
}
