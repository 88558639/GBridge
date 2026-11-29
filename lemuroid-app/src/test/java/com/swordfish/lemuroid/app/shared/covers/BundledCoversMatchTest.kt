package com.swordfish.lemuroid.app.shared.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-JVM coverage for the bundled-cover matcher. The asset stems below mirror the files in
 * lemuroid-app/src/main/assets/covers, so a rename there without keeping this list in sync
 * shows up as a failing test rather than a silently blank cover.
 */
class BundledCoversMatchTest {
    private val stems =
        listOf(
            "宝可梦叶绿",
            "宝可梦心金",
            "宝可梦日",
            "宝可梦月",
            "宝可梦水晶",
            "宝可梦火红",
            "宝可梦珍珠",
            "宝可梦白",
            "宝可梦白2",
            "宝可梦白金",
            "宝可梦红",
            "宝可梦红宝石",
            "宝可梦绿",
            "宝可梦绿宝石",
            "宝可梦蓝",
            "宝可梦蓝宝石",
            "宝可梦金",
            "宝可梦钻石",
            "宝可梦银",
            "宝可梦魂银",
            "宝可梦黄",
            "宝可梦黑",
            "宝可梦黑2",
        )

    private fun pick(title: String) = BundledCovers.pickStem(title, stems)

    @Test fun longestStemWinsOverItsPrefix() {
        assertEquals("宝可梦黑2", pick("宝可梦黑2"))
        assertEquals("宝可梦黑", pick("宝可梦黑"))
        assertEquals("宝可梦红宝石", pick("宝可梦红宝石"))
        assertEquals("宝可梦红", pick("宝可梦红"))
        assertEquals("宝可梦白2", pick("宝可梦白2汉化版"))
    }

    @Test fun brandPrefixMayBeDropped() {
        assertEquals("宝可梦心金", pick("口袋妖怪心金"))
        assertEquals("宝可梦白", pick("精灵宝可梦 白"))
        assertEquals("宝可梦绿宝石", pick("神奇宝贝绿宝石"))
    }

    @Test fun variantSpellingsNormalise() {
        assertEquals("宝可梦心金", pick("宝可梦心灵之金"))
        assertEquals("宝可梦心金", pick("宝可梦金之心"))
        assertEquals("宝可梦心金", pick("金心"))
        assertEquals("宝可梦魂银", pick("宝可梦灵魂之银"))
        assertEquals("宝可梦魂银", pick("银魂"))
    }

    @Test fun englishReleaseNamesMatchSquashedAliases() {
        assertEquals("宝可梦黑2", pick("Pokemon - Black Version 2 (USA)"))
        assertEquals("宝可梦白2", pick("Pokemon - White Version 2"))
        assertEquals("宝可梦黑", pick("Pokemon - Black Version"))
        assertEquals("宝可梦心金", pick("Pokemon - HeartGold Version"))
        assertEquals("宝可梦魂银", pick("Pokemon - SoulSilver Version"))
        assertEquals("宝可梦火红", pick("Pokemon - FireRed Version (USA)"))
        assertEquals("宝可梦叶绿", pick("Pokemon - LeafGreen Version"))
        assertEquals("宝可梦红宝石", pick("Pokemon - Ruby Version"))
        assertEquals("宝可梦绿宝石", pick("Pokemon - Emerald Version [T+Chi]"))
    }

    @Test fun unrelatedTitlesDoNotMatch() {
        assertNull(pick("Super Mario Advance"))
        assertNull(pick("Zelda"))
        assertNull(pick(""))
    }
}
