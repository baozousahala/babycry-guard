package com.babycry.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 13 deterministic unit cases for `buildChecklist`, matching
 * `05_规则上下文辅助提示_设计规范.md §7.1`.
 *
 * All timestamps are epoch ms (UTC). `T` is a fixed "now".
 * History entries use `T - n days` so their time-of-day equals T and they fall
 * inside the ±2 h "same time bucket".
 */
class ChecklistRulesTest {

    private val T = 1_734_350_000_000L
    private val MIN = 60_000L
    private val DAY = 86_400_000L

    private fun rec(
        feedM: Long? = null,
        diaperM: Long? = null,
        sleepM: Long? = null,
        wakeM: Long? = null,
        c1h: Int = 0,
        c24h: Int = 0
    ) = ContextRecord(
        lastFeedAt = feedM?.let { T + it * MIN },
        lastDiaperAt = diaperM?.let { T + it * MIN },
        lastSleepAt = sleepM?.let { T + it * MIN },
        lastWakeAt = wakeM?.let { T + it * MIN },
        cryCount1h = c1h,
        cryCount24h = c24h
    )

    private fun hist(vararg pairs: Pair<Cause, Int>): List<CauseEvent> =
        pairs.mapIndexed { _, (cause, daysAgo) -> CauseEvent(cause, T - daysAgo.toLong() * DAY) }

    private val on = HintSettings(contextHintsEnabled = true)

    // 1. All three over reference interval + history >= 5 with "hungry" dominant
    //    -> ready, 3 items, feed first, feed annotated.
    //    Note: spec writes feed "-160m" but that is below the 180 m reference and would
    //    yield only 2 items; we use -200m to exercise the stated "3 items, feed first".
    @Test
    fun case1_threeItemsReorderedAndAnnotated() {
        val r = ChecklistRules.buildChecklist(
            T,
            rec(feedM = -200, diaperM = -220, wakeM = -150, c1h = 2, c24h = 5),
            hist(
                Cause.HUNGRY to 1, Cause.HUNGRY to 2, Cause.HUNGRY to 3, Cause.HUNGRY to 4,
                Cause.DIAPER to 5, Cause.DIAPER to 6
            ),
            on
        )
        assertEquals(HintStatus.READY, r.status)
        assertEquals(3, r.items.size)
        assertEquals(Kind.FEED, r.items[0].kind)
        val note = r.items[0].historyNote
        assertTrue("feed item should carry a history note, got=$note", note != null)
        assertTrue(note!!.contains("饿"))
        assertTrue(note.contains("4 次"))
        assertEquals(2, r.facts.cry1h)
        assertEquals(5, r.facts.cry24h)
    }

    // 2. All four timestamps missing -> insufficient, no items.
    @Test
    fun case2_allMissingInsufficient() {
        val r = ChecklistRules.buildChecklist(T, rec(), emptyList(), on)
        assertEquals(HintStatus.INSUFFICIENT, r.status)
        assertTrue(r.items.isEmpty())
    }

    // 3. Only feed -160m (< 180 m reference) -> ready, empty items, "not yet due" note.
    @Test
    fun case3_belowReferenceYieldsEmptyItems() {
        val r = ChecklistRules.buildChecklist(T, rec(feedM = -160), emptyList(), on)
        assertEquals(HintStatus.READY, r.status)
        assertTrue(r.items.isEmpty())
        assertTrue(r.notes.any { it.contains("还没到参考间隔") })
    }

    // 4. Only feed -200m -> ready, one feed item with "距上次喂奶 3 小时 20 分".
    @Test
    fun case4_singleFeedItem() {
        val r = ChecklistRules.buildChecklist(T, rec(feedM = -200), emptyList(), on)
        assertEquals(HintStatus.READY, r.status)
        assertEquals(1, r.items.size)
        assertEquals(Kind.FEED, r.items[0].kind)
        assertEquals("看看是否需要喂奶", r.items[0].title)
        assertEquals("距上次喂奶 3 小时 20 分", r.items[0].basis)
        assertNull(r.items[0].historyNote)
    }

    // 5. Feed timestamp in the future -> ignored; nothing else -> insufficient.
    @Test
    fun case5_futureTimestampIgnored() {
        val r = ChecklistRules.buildChecklist(T, rec(feedM = 10), emptyList(), on)
        assertEquals(HintStatus.INSUFFICIENT, r.status)
        assertTrue(r.items.isEmpty())
    }

    // 6. Feed 25 h old (stale > 24 h) -> ignored; nothing else -> insufficient.
    @Test
    fun case6_staleTimestampIgnored() {
        val r = ChecklistRules.buildChecklist(T, rec(feedM = -25 * 60), emptyList(), on)
        assertEquals(HintStatus.INSUFFICIENT, r.status)
        assertTrue(r.items.isEmpty())
    }

    // 7. wake -3h, sleep -1h (contradictory) -> use the later (sleep) as basis -> 1 h,
    //    below 2 h reference -> no sleep item.
    @Test
    fun case7_contradictoryWakeSleepUsesLater() {
        val r = ChecklistRules.buildChecklist(T, rec(sleepM = -60, wakeM = -180), emptyList(), on)
        assertTrue(r.items.isEmpty())
        assertTrue(r.items.none { it.kind == Kind.SLEEP })
    }

    // 8. History sample = 2 -> time facts only, no reorder, no annotation, no note.
    @Test
    fun case8_twoSamplesNoReorderNoAnnotation() {
        val r = ChecklistRules.buildChecklist(
            T, rec(feedM = -200),
            hist(Cause.HUNGRY to 1, Cause.HUNGRY to 2), on
        )
        assertEquals(HintStatus.READY, r.status)
        assertEquals(1, r.items.size)
        assertNull(r.items[0].historyNote)
        assertFalse(r.notes.any { it.contains("顺序参考") })
    }

    // 9. History sample = 4 -> reordering happens, note added, no ratio annotation.
    @Test
    fun case9_fourSamplesReorderOnly() {
        val r = ChecklistRules.buildChecklist(
            T, rec(feedM = -200, diaperM = -220, wakeM = -150),
            hist(Cause.HUNGRY to 1, Cause.DIAPER to 2, Cause.HUNGRY to 3, Cause.DIAPER to 4),
            on
        )
        assertEquals(HintStatus.READY, r.status)
        assertEquals(3, r.items.size)
        assertTrue(r.notes.any { it.contains("顺序参考") })
        assertTrue(r.items.all { it.historyNote == null })
    }

    // 10. History sample = 6 but no "hungry" causes -> no feed annotation.
    @Test
    fun case10_sixSamplesButNoFeedAnnotation() {
        val r = ChecklistRules.buildChecklist(
            T, rec(feedM = -200),
            hist(Cause.DIAPER to 1, Cause.DIAPER to 2, Cause.DIAPER to 3,
                Cause.SLEEPY to 4, Cause.SLEEPY to 5, Cause.SLEEPY to 6),
            on
        )
        assertEquals(1, r.items.size)
        assertEquals(Kind.FEED, r.items[0].kind)
        assertNull(r.items[0].historyNote)
    }

    // 11. Switch off -> disabled, no items.
    @Test
    fun case11_disabled() {
        val r = ChecklistRules.buildChecklist(
            T, rec(feedM = -200), emptyList(), HintSettings(contextHintsEnabled = false)
        )
        assertEquals(HintStatus.DISABLED, r.status)
        assertTrue(r.items.isEmpty())
    }

    // 12. Delete the "feed" record and recompute (case 4 input minus feed)
    //     -> feed item disappears, nothing else appears.
    @Test
    fun case12_deletedFeedDisappears() {
        val r = ChecklistRules.buildChecklist(T, rec(), emptyList(), on)
        assertEquals(HintStatus.INSUFFICIENT, r.status)
        assertTrue(r.items.none { it.kind == Kind.FEED })
    }

    // 13. cry1h = 0, cry24h = 0 -> facts empty (no count line).
    @Test
    fun case13_zeroCountsGiveEmptyFacts() {
        val r = ChecklistRules.buildChecklist(T, rec(feedM = -200), emptyList(), on)
        assertTrue(r.facts.isEmpty)
        assertNull(r.facts.cry1h)
        assertNull(r.facts.cry24h)
    }
}
