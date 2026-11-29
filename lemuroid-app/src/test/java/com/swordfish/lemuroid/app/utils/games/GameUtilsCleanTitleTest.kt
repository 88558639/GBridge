package com.swordfish.lemuroid.app.utils.games

import org.junit.Assert.assertEquals
import org.junit.Test

/** [GameUtils.cleanTitle] is what the game list and the cartridge labels print. */
class GameUtilsCleanTitleTest {
    @Test fun stripsRegionAndRevisionTags() {
        assertEquals("Final Fantasy", GameUtils.cleanTitle("Final Fantasy (USA)"))
        assertEquals(
            "Pokemon - Emerald Version",
            GameUtils.cleanTitle("Pokemon - Emerald Version [T+Chi]"),
        )
    }

    @Test fun stripsTrailingHackSuffixes() {
        assertEquals("宝可梦绿宝石", GameUtils.cleanTitle("宝可梦绿宝石386修正昼夜版"))
        assertEquals("宝可梦红宝石", GameUtils.cleanTitle("宝可梦红宝石-免通讯251版"))
        assertEquals("宝可梦火红", GameUtils.cleanTitle("宝可梦火红 免通讯中文版".replace("中文", "汉化")))
    }

    @Test fun keepsTheRawTitleWhenNothingWouldRemain() {
        assertEquals("()", GameUtils.cleanTitle("()"))
    }
}
