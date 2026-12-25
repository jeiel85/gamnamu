package com.jeiel85.gamnamu.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Time goes in ticks; a round is a minute. Places are in hundredths of the width (across) and of the height (down). */
const val TICKS = 60
const val ROUND = 60 * TICKS
const val WIDE = 100f
/** Things come off the branch at TOP, pass the rim of the basket at RIM and lie on the ground at GROUND. */
const val TOP = 8f
const val RIM = 82f
const val GROUND = 96f
/** Half the width of the basket; how near its middle a fruit must come down to fall in; how near a burr pricks. */
const val HALF = 11f
const val REACH = 9f
const val PRICK = 13f
/** How far the basket goes in a second. */
const val SPEED = 170f

const val PERSIMMON = 0
const val HONGSI = 1
const val BURR = 2
const val LEAF = 3
val WORTH = intArrayOf(1, 3, 0, 0)
/** A burr costs this many points, and for this many ticks the basket holds nothing that falls in. */
const val STING = 2
const val OUCH = 30
/** Every so many fruits caught in a row are worth this much more. */
const val ROW = 10
const val BONUS = 5

/** What a tick did. */
const val CAUGHT = 1
const val SOFT = 2
const val STUNG = 4
const val MISSED = 8
const val ROWED = 16
const val OVER = 32

/** What became of a thing. */
const val UP = 0
const val IN = 1
const val DOWN = 2
const val PRICKED = 3
const val AWAY = 4

/** A thing that comes off the branch: what it is, where across, the tick it lets go, and how many ticks it takes to the rim of the basket. */
class Drop(val kind: Int, val x: Float, val born: Int, val fall: Int) { val lands get() = born + fall }

/** How far down a thing is at a tick: slowly at first, then faster, past the rim on to the ground. */
fun down(d: Drop, tick: Int): Float { val p = (tick - d.born) / d.fall.toFloat(); return if (p <= 0f) TOP else TOP + (RIM - TOP) * (.4f * p + .6f * p * p) }
/** Where across it is: a leaf sways, the rest come straight down. */
fun across(d: Drop, tick: Int) = if (d.kind == LEAF) d.x + sin((tick - d.born) * .045f) * 7f else d.x

/** Where a basket is at every tick of a round if it always makes for the fruit that lands next, as fast as it goes. */
fun way(drops: List<Drop>): FloatArray {
    val fruits = drops.filter { WORTH[it.kind] > 0 }.sortedBy { it.lands }; val at = FloatArray(ROUND + 1); var x = WIDE / 2; var k = 0; at[0] = x
    for (t in 1..ROUND) { while (k < fruits.size && fruits[k].lands < t) k++; if (k < fruits.size) x += (fruits[k].x - x).coerceIn(-SPEED / TICKS, SPEED / TICKS); at[t] = x }
    return at
}

/**
 * What falls in a round, the same every time for the same seed, in the order it lets go.
 * Every fruit can be reached from the one before it, and no burr comes down where a basket that goes from fruit to fruit would be:
 * a round can be played without missing a fruit or touching a burr. Things come quicker and faster as the minute goes.
 */
fun lay(seed: Int): List<Drop> {
    val rng = Random(seed); val all = ArrayList<Drop>()
    fun fall(kind: Int, part: Float) = ((150f - 58f * part) * floatArrayOf(1f, .82f, .9f, 1.9f)[kind]).toInt()
    var a = 150 + rng.nextInt(30); var x = WIDE / 2; var before = 0
    while (a <= ROUND - 30) {
        val part = a / ROUND.toFloat(); val kind = if (rng.nextInt(6) == 0) HONGSI else PERSIMMON
        x = (x + (rng.nextFloat() * 2 - 1) * min(SPEED / TICKS * (a - before) * .8f, 55f)).coerceIn(HALF, WIDE - HALF)
        all += Drop(kind, x, a - fall(kind, part), fall(kind, part)); before = a
        a += ((70f - 40f * part) * (.75f + rng.nextFloat() * .5f)).toInt()
    }
    val safe = way(all)
    a = 240 + rng.nextInt(60)
    while (a <= ROUND - 30) {
        val part = a / ROUND.toFloat()
        for (n in 0 until 20) {
            val bx = 6f + rng.nextFloat() * (WIDE - 12f)
            if ((a - 14..a + 14).all { abs(safe[it.coerceIn(0, ROUND)] - bx) >= PRICK + 8f }) { all += Drop(BURR, bx, a - fall(BURR, part), fall(BURR, part)); break }
        }
        a += ((250f - 140f * part) * (.7f + rng.nextFloat() * .6f)).toInt()
    }
    a = 300 + rng.nextInt(80)
    while (a <= ROUND - 30) { val part = a / ROUND.toFloat(); all += Drop(LEAF, 8f + rng.nextFloat() * (WIDE - 16f), a - fall(LEAF, part), fall(LEAF, part)); a += (200 * (.6f + rng.nextFloat() * .8f)).toInt() }
    return all.sortedBy { it.born }
}

/** A round under the tree. Nothing moves before `go`. */
class Orchard(val drops: List<Drop>) {
    constructor(seed: Int) : this(lay(seed))

    /** What became of each thing (UP while it hangs or falls), and the tick it came to the ground. */
    val fate = IntArray(drops.size)
    val landed = IntArray(drops.size)
    var basket = WIDE / 2; private set
    var tick = 0; private set
    var began = false; private set
    var over = false; private set
    var score = 0; private set
    /** Fruits in the basket, the soft ones among them, fruits left on the ground (the magpie's share), and burrs touched. */
    var caught = 0; private set
    var soft = 0; private set
    var share = 0; private set
    var stung = 0; private set
    /** Fruits caught in a row, and the longest such row. */
    var streak = 0; private set
    var longest = 0; private set
    /** Ticks left in which the basket holds nothing, after a burr. */
    var ouch = 0; private set
    /** Which thing the last tick's flag was about. */
    var last = -1; private set
    private var first = 0
    val left get() = max(0, ROUND - tick)

    fun go() { began = true }

    /** A tick with the basket wanted at a place across (NaN: where it is). Says what happened: CAUGHT, SOFT, STUNG, MISSED, ROWED, OVER, added up. */
    fun tick(to: Float): Int {
        if (!began || over) return 0
        tick++
        if (!to.isNaN()) basket = (basket + (to - basket).coerceIn(-SPEED / TICKS, SPEED / TICKS)).coerceIn(HALF, WIDE - HALF)
        if (ouch > 0) ouch--
        var did = 0; var i = first
        while (i < drops.size && drops[i].born <= tick) {
            val d = drops[i]
            if (fate[i] == UP) {
                if (tick == d.lands) {
                    // At the rim: into the basket if the basket is under it.
                    val near = abs(across(d, tick) - basket)
                    if (d.kind == BURR) { if (near <= PRICK) { fate[i] = PRICKED; last = i; stung++; score = max(0, score - STING); streak = 0; ouch = OUCH; did = did or STUNG } }
                    else if (d.kind == LEAF) { if (near <= REACH) fate[i] = AWAY }
                    else if (near <= REACH && ouch == 0) {
                        fate[i] = IN; last = i; caught++; score += WORTH[d.kind]; streak++; longest = max(longest, streak); did = did or CAUGHT
                        if (d.kind == HONGSI) { soft++; did = did or SOFT }
                        if (streak % ROW == 0) { score += BONUS; did = did or ROWED }
                    }
                } else if (tick > d.lands && down(d, tick) >= GROUND) {
                    fate[i] = DOWN; landed[i] = tick
                    if (WORTH[d.kind] > 0) { last = i; share++; streak = 0; did = did or MISSED }
                }
            }
            i++
        }
        while (first < drops.size && fate[first] != UP) first++
        if (tick >= ROUND && first == drops.size) { over = true; did = did or OVER }
        return did
    }
}

/** What is remembered between rounds: the best score, rounds played to the end, and the longest row of fruits caught. */
class Best(saved: String = "") {
    var most = 0; private set
    var rounds = 0; private set
    var longest = 0; private set

    init {
        val p = saved.split(";").map { it.toIntOrNull() }
        // (No round is worth more than every thing in it being a soft fruit caught in one row, and no row is longer than a round has things.)
        if (p.size == 4 && p[0] == 1 && p.all { it != null && it >= 0 } && p[1]!! <= 600 && p[3]!! <= 200 && (p[2]!! > 0 || (p[1] == 0 && p[3] == 0))) { most = p[1]!!; rounds = p[2]!!; longest = p[3]!! }
    }

    /** Writes a finished round down. Says whether it beat the best score that was there. */
    fun note(score: Int, row: Int): Boolean { val beat = rounds > 0 && score > most; rounds++; most = max(most, score); longest = max(longest, row); return beat }

    val log get() = "1;$most;$rounds;$longest"
}
