package com.jeiel85.gamnamu

import com.jeiel85.gamnamu.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CoreTest {
    /** Plays a round to its end, the basket wanted where `to` says (it sees the round). Gives the flags of every tick that had any. */
    private fun play(o: Orchard, to: (Orchard) -> Float): List<Int> {
        o.go(); val did = ArrayList<Int>(); var n = 0
        while (!o.over) { val d = o.tick(to(o)); if (d != 0) did += d; n++; assertTrue("the round ends", n < ROUND + 600) }
        return did
    }
    /** Always makes for the fruit that lands next. */
    private val careful = { o: Orchard -> o.drops.filter { WORTH[it.kind] > 0 && it.lands > o.tick }.minByOrNull { it.lands }?.x ?: Float.NaN }
    private fun fruit(x: Float, lands: Int, kind: Int = PERSIMMON) = Drop(kind, x, lands - 100, 100)

    @Test fun `a round is laid the same for the same seed, inside the field, and gets quicker`() {
        for (seed in 1..30) {
            val a = lay(seed); assertEquals(a.map { listOf(it.kind, it.x, it.born, it.fall) }, lay(seed).map { listOf(it.kind, it.x, it.born, it.fall) })
            assertEquals(a.map { it.born }.sorted(), a.map { it.born })
            val fruits = a.filter { WORTH[it.kind] > 0 }.sortedBy { it.lands }
            assertTrue("seed $seed: ${fruits.size} fruits", fruits.size in 55..95); assertTrue(a.count { it.kind == HONGSI } >= 3); assertTrue(a.count { it.kind == BURR } in 10..30); assertTrue(a.count { it.kind == LEAF } >= 8)
            for (d in a) { assertTrue(d.lands in 150..ROUND - 30); assertTrue(d.x >= 6f && d.x <= WIDE - 6f); assertTrue(d.fall > 0) }
            // A fruit comes down where the basket can stand under it, and can be reached from the one before it in the time between them.
            for (f in fruits) assertTrue(f.x in HALF..WIDE - HALF)
            for (k in 1 until fruits.size) assertTrue("seed $seed: fruit $k is within reach", abs(fruits[k].x - fruits[k - 1].x) <= SPEED / TICKS * (fruits[k].lands - fruits[k - 1].lands) * .8f + .01f)
            // Later in the minute fruits follow each other more closely and fall faster.
            val early = fruits.filter { it.lands < ROUND / 3 }; val late = fruits.filter { it.lands > ROUND * 2 / 3 }
            assertTrue(late.size > early.size); assertTrue(late.filter { it.kind == PERSIMMON }.maxOf { it.fall } < early.filter { it.kind == PERSIMMON }.minOf { it.fall })
        }
        assertNotEquals(lay(1).map { it.x }, lay(2).map { it.x })
    }

    @Test fun `nothing moves before the start, and the basket follows no faster than it goes and stays in the field`() {
        val o = Orchard(1); repeat(100) { assertEquals(0, o.tick(0f)) }; assertEquals(0, o.tick); assertEquals(WIDE / 2, o.basket, 0f); assertEquals(ROUND, o.left)
        o.go(); o.tick(0f); assertEquals(WIDE / 2 - SPEED / TICKS, o.basket, .001f); assertEquals(ROUND - 1, o.left)
        // Wanted nowhere, it stays; wanted nearer than a tick's way, it is there.
        val was = o.basket; o.tick(Float.NaN); assertEquals(was, o.basket, 0f); o.tick(was + 1f); assertEquals(was + 1f, o.basket, .001f)
        repeat(60) { o.tick(-50f) }; assertEquals(HALF, o.basket, 0f); repeat(60) { o.tick(500f) }; assertEquals(WIDE - HALF, o.basket, 0f)
    }

    @Test fun `a thing comes down from the branch to the rim in its time, faster and faster, and on to the ground`() {
        val d = Drop(PERSIMMON, 40f, 100, 120)
        assertEquals(TOP, down(d, 50), 0f); assertEquals(TOP, down(d, 100), 0f); assertEquals(RIM, down(d, 220), .001f)
        var before = TOP; var step = 0f
        for (t in 101..260) { val y = down(d, t); assertTrue(y - before > step); step = y - before; before = y }
        assertTrue(down(d, 219) < RIM && down(d, 240) > GROUND - 8f && down(d, 250) >= GROUND)
        assertEquals(40f, across(d, 160), 0f)
        // A leaf sways as it falls; nothing else does.
        val leaf = Drop(LEAF, 40f, 0, 280); assertTrue((1..280).maxOf { across(leaf, it) } > 45f && (1..280).minOf { across(leaf, it) } < 35f)
    }

    @Test fun `a fruit falls into a basket that is under it, a soft one is worth more, and one that is missed is the magpie's`() {
        val o = Orchard(listOf(fruit(50f, 110), fruit(50f + REACH, 150, HONGSI), fruit(50f + REACH + .5f, 190), fruit(20f, 230, HONGSI))); o.go(); val did = HashMap<Int, Int>()
        while (o.tick < 330) { val d = o.tick(Float.NaN); if (d != 0) did[o.tick] = d }
        // Under its middle, and at the very edge of what counts: in. A little further: not, and on the ground some ticks later.
        assertEquals(CAUGHT, did[110]); assertEquals(CAUGHT or SOFT, did[150]); assertEquals(null, did[190]); assertEquals(null, did[230])
        assertEquals(listOf(IN, IN, DOWN, DOWN), o.fate.toList()); assertEquals(1 + 3, o.score); assertEquals(2, o.caught); assertEquals(1, o.soft); assertEquals(2, o.share)
        val miss = did.filterValues { it and MISSED != 0 }.keys.sorted(); assertEquals(2, miss.size); assertTrue(miss[0] in 195..215 && miss[1] in 235..255); assertEquals(miss, listOf(o.landed[2], o.landed[3]))
        // The row caught is broken by the miss.
        assertEquals(0, o.streak); assertEquals(2, o.longest)
    }

    @Test fun `a burr pricks a basket under it, costs points and the row, and for a while nothing stays in the basket`() {
        val o = Orchard(listOf(fruit(50f, 110, HONGSI), Drop(BURR, 50f + PRICK, 20, 100), fruit(50f, 120 + OUCH - 1), fruit(50f, 120 + OUCH + 30), Drop(BURR, 50f + PRICK + .5f, 260, 100), Drop(BURR, 50f, 300, 100), Drop(BURR, 50f, 310, 100))); o.go(); val did = HashMap<Int, Int>()
        while (o.tick < 520) { val d = o.tick(Float.NaN); if (d != 0) did[o.tick] = d }
        assertEquals(CAUGHT or SOFT, did[110]); assertEquals(STUNG, did[120])
        // The fruit that comes down while it still smarts is not held (and is the magpie's); the next one is.
        assertEquals(null, did[120 + OUCH - 1]); assertEquals(CAUGHT, did[120 + OUCH + 30])
        // A burr a little further off goes by; two more take what there is and no more than that.
        assertEquals(null, did[360]); assertEquals(STUNG, did[400]); assertEquals(STUNG, did[410])
        assertEquals(listOf(IN, PRICKED, DOWN, IN, DOWN, PRICKED, PRICKED), o.fate.toList())
        assertEquals(3, o.stung); assertEquals(0, o.score); assertEquals(1, o.share); assertEquals(0, o.streak); assertEquals(1, o.longest)
        // (3 for the soft one, 2 off, 1 on, 2 off leaves none, and less than none there is not.)

        // What a burr takes, and for exactly how long nothing is held: the tick the smart is over, a fruit stays in again.
        val p = Orchard(listOf(fruit(50f, 110, HONGSI), Drop(BURR, 50f, 20, 100), fruit(50f, 120 + OUCH - 1), fruit(50f, 120 + OUCH))); p.go()
        while (p.tick < 120) p.tick(Float.NaN); assertEquals(WORTH[HONGSI] - STING, p.score); assertEquals(OUCH, p.ouch)
        while (p.tick < 120 + OUCH) p.tick(Float.NaN); assertEquals(listOf(IN, PRICKED, UP, IN), p.fate.toList()); assertEquals(WORTH[HONGSI] - STING + 1, p.score); assertEquals(0, p.ouch)
        // A burr alone ends the row: the fruit after it, caught, is the first of a new one.
        val q = Orchard(listOf(fruit(50f, 110), Drop(BURR, 50f, 30, 100), fruit(50f, 170))); q.go(); while (q.tick < 200) q.tick(Float.NaN)
        assertEquals(listOf(IN, PRICKED, IN), q.fate.toList()); assertEquals(1, q.streak); assertEquals(1, q.longest)
    }

    @Test fun `leaves do nothing, wherever they come down`() {
        val o = Orchard(listOf(Drop(LEAF, 50f, 0, 100), fruit(50f, 120), Drop(LEAF, 10f, 50, 100))); o.go(); val did = ArrayList<Int>()
        while (o.tick < 400) { val d = o.tick(Float.NaN); if (d != 0) did += d }
        assertEquals(listOf(CAUGHT), did); assertEquals(1, o.score); assertEquals(1, o.streak); assertEquals(0, o.share); assertEquals(IN, o.fate[1])
        // The one that came down on the basket is gone with it; the other lies on the ground.
        assertEquals(AWAY, o.fate[0]); assertEquals(DOWN, o.fate[2])
    }

    @Test fun `every tenth fruit caught in a row is worth more`() {
        val o = Orchard((0 until 25).map { fruit(50f, 110 + it * 20) }); o.go(); val rows = ArrayList<Int>()
        while (o.tick < 700) if (o.tick(Float.NaN) and ROWED != 0) rows += o.caught
        assertEquals(listOf(10, 20), rows); assertEquals(25 + 2 * BONUS, o.score); assertEquals(25, o.longest)
        // In a row: a fruit missed on the way starts the count again (the sixth here is out of reach; the tenth after it is the fifteenth caught).
        val m = Orchard((0 until 16).map { fruit(if (it == 5) 80f else 50f, 110 + it * 20) }); m.go(); val after = ArrayList<Int>()
        while (m.tick < 520) if (m.tick(Float.NaN) and ROWED != 0) after += m.caught
        assertEquals(listOf(15), after); assertEquals(15 + BONUS, m.score); assertEquals(1, m.share); assertEquals(10, m.longest)
    }

    @Test fun `a basket that makes for each fruit in turn misses none and touches no burr, in any round`() {
        for (seed in 1..40) {
            val o = Orchard(seed); val did = play(o, careful); val fruits = o.drops.filter { WORTH[it.kind] > 0 }
            assertEquals("seed $seed", fruits.size, o.caught); assertEquals(0, o.share); assertEquals("seed $seed", 0, o.stung); assertEquals(fruits.size, o.longest)
            assertEquals(fruits.sumOf { WORTH[it.kind] } + fruits.size / ROW * BONUS, o.score); assertEquals(fruits.count { it.kind == HONGSI }, o.soft)
            assertEquals(fruits.size, did.count { it and CAUGHT != 0 }); assertTrue(did.none { it and (STUNG or MISSED) != 0 })
            // It is the way the round was laid by.
            val safe = way(o.drops); val again = Orchard(seed); again.go(); for (t in 1..ROUND) { again.tick(careful(again)); assertEquals(safe[t], again.basket, .01f) }
        }
    }

    @Test fun `a basket left standing misses fruit, and the round is over when the minute is`() {
        for (seed in 1..10) {
            val o = Orchard(seed); val did = play(o) { Float.NaN }; val fruits = o.drops.count { WORTH[it.kind] > 0 }
            assertTrue("seed $seed: ${o.share} missed", o.share > fruits / 3); assertEquals(fruits, o.caught + o.share); assertEquals(o.share, did.count { it and MISSED != 0 })
            assertTrue(o.score < Orchard(seed).also { play(it, careful) }.score)
            assertEquals(OVER, did.last() and OVER); assertEquals(1, did.count { it and OVER != 0 }); assertTrue(o.tick >= ROUND && o.tick < ROUND + 60); assertEquals(0, o.left)
            assertTrue(o.fate.none { it == UP })
            val score = o.score; val at = o.tick; repeat(50) { assertEquals(0, o.tick(10f)) }; assertEquals(score, o.score); assertEquals(at, o.tick)
        }
    }

    @Test fun `the best score and the longest row are kept, and a wrong save is not read`() {
        val best = Best(); assertEquals("1;0;0;0", best.log)
        assertFalse("a first round beats nothing", best.note(40, 12)); assertEquals("1;40;1;12", best.log)
        assertFalse(best.note(30, 20)); assertEquals("1;40;2;20", best.log); assertFalse("as much is not more", best.note(40, 3)); assertTrue(best.note(41, 3)); assertEquals("1;41;4;20", best.log)
        assertEquals(best.log, Best(best.log).log)
        for (wrong in listOf("", "2;41;4;20", "1;41;4", "1;41;4;20;1", "1;x;4;20", "1;-1;4;20", "1;601;4;20", "1;41;4;201", "1;41;0;20", "1;0;0;5")) assertEquals(wrong, "1;0;0;0", Best(wrong).log)
        assertEquals("1;0;3;0", Best("1;0;3;0").log)
    }
}
