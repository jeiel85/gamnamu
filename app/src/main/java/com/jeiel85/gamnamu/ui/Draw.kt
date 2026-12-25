package com.jeiel85.gamnamu.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.gamnamu.core.*
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

val SKY = Color(0xFFBFE2F1)
val GLOW = Color(0xFFFBEBC9)
val EARTH = Color(0xFFC9A063)
val BARK = Color(0xFF6B4226)
val INK = Color(0xFF3B2A1A)
val PANEL = Color(0xFFFFFBF2)
val ORANGE = Color(0xFFE8731A)
val RED = Color(0xFFD23B2A)
val GREEN = Color(0xFF5E8C3A)
val GOLD = Color(0xFFFFC83D)

class Art(val basket: ImageBitmap, val persimmon: ImageBitmap, val hongsi: ImageBitmap, val burr: ImageBitmap, val leaf: ImageBitmap, val magpie: ImageBitmap) {
    fun of(kind: Int) = when (kind) { PERSIMMON -> persimmon; HONGSI -> hongsi; BURR -> burr; else -> leaf }
}
/** How wide each kind of thing is drawn, in hundredths of the field's width. */
private val DRAWN = floatArrayOf(10f, 10.5f, 11f, 9f)

/** A number between 0 and 1 that is always the same for the same two numbers. */
private fun chance(a: Int, b: Int): Float { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xFFFF) / 65536f }

/**
 * How the field lies in a space: as wide as the space, or less on a wide screen so that a basket is not wider than it should be for the height;
 * from `top` (under what is written at the top) down to `bottom`.
 */
class Lay(val size: Size, val top: Float, val bottom: Float) {
    val wide = min(size.width, size.height * .8f)
    val left = (size.width - wide) / 2
    /** A hundredth of the field's width, in pixels. */
    val u = wide / WIDE
    fun x(across: Float) = left + across * u
    fun y(down: Float) = top + down / 100f * (bottom - top)
    /** A place on the screen as a place across the field. */
    fun back(x: Float) = (x - left) / u
}

/** What moves besides the round itself: the time in seconds, and when the last fruit was caught, the last ten in a row made, and the last fruit missed. */
class Look(val time: Float, val caughtAt: Float = -9f, val rowAt: Float = -9f, val missedAt: Float = -9f)

/** The sky, the branch with the magpie on it, what hangs, falls and lies, and the basket. */
fun DrawScope.grove(art: Art, o: Orchard, look: Look, top: Float, bottom: Float) {
    val lay = Lay(size, top, bottom); val u = lay.u; val tick = o.tick
    drawRect(Brush.verticalGradient(listOf(SKY, GLOW), startY = 0f, endY = lay.y(GROUND)))
    // Far hills, and the ground under the tree.
    for ((n, c) in listOf(Color(0xFFE9C27A), Color(0xFFDDAA62)).withIndex()) drawOval(c, Offset(size.width * (-.3f + n * .45f), lay.y(GROUND) - size.height * (.09f - n * .02f)), Size(size.width * 1.1f, size.height * .3f))
    drawRect(EARTH, Offset(0f, lay.y(GROUND) - u), Size(size.width, size.height))
    drawRect(Color(0xFFB58B50), Offset(0f, lay.y(GROUND) - u), Size(size.width, u * .5f))

    /** A picture with its middle at a place, so wide, turned. */
    fun put(img: ImageBitmap, at: Offset, wide: Float, turn: Float = 0f, alpha: Float = 1f, squash: Float = 1f) {
        val high = wide * img.height / img.width * squash
        rotate(turn, at) { drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((at.x - wide / 2).toInt(), (at.y - high / 2).toInt()), IntSize(wide.toInt(), high.toInt()), alpha = alpha) }
    }

    // What lies on the ground fades away after a while; a soft fruit lies flat.
    for ((i, d) in o.drops.withIndex()) if (o.fate[i] == DOWN) {
        val since = tick - o.landed[i]; if (since > 150) continue
        put(art.of(d.kind), Offset(lay.x(across(d, o.landed[i])), lay.y(GROUND) - u * 1.2f), DRAWN[d.kind] * u * (if (d.kind == HONGSI) 1.25f else 1f), chance(i, 3) * 40f - 20f, (1f - since / 150f).coerceIn(0f, 1f), if (d.kind == HONGSI) .55f else 1f)
    }

    // The basket, with some of what is in it showing over its rim. After a burr it shakes.
    val shake = if (o.ouch > 0) sin(look.time * 60f) * u * .9f * o.ouch / OUCH else 0f
    val bx = lay.x(o.basket) + shake; val rim = lay.y(RIM); val wide = HALF * 2.5f * u; val high = wide * art.basket.height / art.basket.width
    for (n in 0 until min(o.caught, 5)) put(if (n == 2 && o.soft > 0) art.hongsi else art.persimmon, Offset(bx + (n - 2) * u * 4.2f, rim + u * (1.2f + (n % 2) * 1.1f)), u * 8.5f, (n - 2) * 9f)
    drawOval(Color(0x33000000), Offset(bx - wide * .45f, rim + high * .82f), Size(wide * .9f, high * .2f))
    drawImage(art.basket, IntOffset.Zero, IntSize(art.basket.width, art.basket.height), IntOffset((bx - wide / 2).toInt(), (rim - high * .12f).toInt()), IntSize(wide.toInt(), high.toInt()))
    if (o.ouch > 0) drawCircle(RED.copy(alpha = .5f * o.ouch / OUCH), wide * .62f, Offset(bx, rim + high * .4f), style = Stroke(u * .9f))
    // A fruit just caught: a ring of sparks over the basket; ten in a row: a larger golden one.
    for ((at, colour, far) in listOf(Triple(look.caughtAt, ORANGE, 7f), Triple(look.rowAt, GOLD, 13f))) {
        val since = look.time - at; if (since !in 0f..(.45f)) continue
        val p = since / .45f; for (n in 0 until 10) { val a = n * .628f; drawCircle(colour.copy(alpha = 1f - p), u * (1.1f - p * .5f), Offset(bx + cos(a) * u * far * (.4f + p), rim - u * 2f + sin(a) * u * far * .6f * (.4f + p))) }
    }

    // What falls, and what is about to: it hangs a moment at the branch, trembling, before it lets go.
    for ((i, d) in o.drops.withIndex()) {
        if (d.born - 36 > tick) break
        if (o.fate[i] != UP) continue
        val hangs = tick < d.born; val x = lay.x(across(d, tick)) + if (hangs) sin(look.time * 40f + i) * u * .5f else 0f
        val spin = if (d.kind == LEAF) sin((tick - d.born) * .045f) * 35f else if (hangs) 0f else (tick - d.born) * (chance(i, 1) - .5f) * 2.4f
        put(art.of(d.kind), Offset(x, lay.y(down(d, tick))), DRAWN[d.kind] * u, spin)
    }

    // The branch over it all, with leaves and fruit still on it, and the magpie; it hops when a fruit is left for it.
    val by = lay.y(TOP) - u * 4.5f
    val branch = Path().apply { moveTo(-u * 2, by - u * 3); cubicTo(size.width * .3f, by + u * 3.5f, size.width * .65f, by - u * 3f, size.width + u * 2, by + u * 1.5f) }
    drawPath(branch, BARK, style = Stroke(u * 3.4f, cap = StrokeCap.Round)); drawPath(branch, Color(0xFF8A5A36), style = Stroke(u * 1.1f, cap = StrokeCap.Round))
    val count = (size.width / (u * 9f)).toInt().coerceAtLeast(6)
    for (n in 0 until count) {
        val x = size.width * (n + .5f) / count + (chance(n, 5) - .5f) * u * 5f; val y = by + sin(n * 1.7f) * u * 1.6f
        if (n % 3 == 1) put(art.persimmon, Offset(x, y + u * 4.6f), u * 6.5f, chance(n, 8) * 30f - 15f) else put(art.leaf, Offset(x, y + (chance(n, 6) - .2f) * u * 3f), u * (6f + chance(n, 7) * 3f), chance(n, 9) * 200f - 100f)
    }
    val hop = (look.time - look.missedAt).let { if (it in 0f..(.5f)) sin(it / .5f * 3.1416f) * u * 2.5f else 0f }
    put(art.magpie, Offset(size.width - u * 15f, by - u * 3.2f - hop), u * 21f)
}

/** How much of the minute is left: a line that runs out. */
fun DrawScope.timeLeft(part: Float) {
    val y = size.height / 2; val r = size.height / 2
    drawLine(INK.copy(alpha = .18f), Offset(r, y), Offset(size.width - r, y), size.height, StrokeCap.Round)
    if (part > 0f) drawLine(if (part > .25f) GREEN else RED, Offset(r, y), Offset(r + (size.width - 2 * r) * part.coerceIn(0f, 1f), y), size.height, StrokeCap.Round)
}
