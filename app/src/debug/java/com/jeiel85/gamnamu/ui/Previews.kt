package com.jeiel85.gamnamu.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.gamnamu.core.*

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and time stands still in all of them. */
@Composable
private fun Screen(at: () -> Orchard, best: String = "", open: String = "", record: Boolean = false) {
    val sound = remember { object : Sounds { override fun go() {}; override fun fruit(soft: Boolean) {}; override fun row() {}; override fun sting() {}; override fun miss() {}; override fun end() {} } }
    MaterialTheme(lightColorScheme(primary = ORANGE, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
        Grove(remember { Best(best) }, sound, true, {}, {}, open = open, at = remember { at() }, record = record, frozen = true)
    }
}

/**
 * A round played up to a tick (or to its end): the basket makes for each fruit in turn, but every `idle`-th second it stands still (so that some fruit is missed);
 * with `burr`, it goes under the first burr after that tick instead and stops a few ticks after being pricked.
 */
private fun round(seed: Int, until: Int, idle: Int = 0, burr: Boolean = false): Orchard {
    val o = Orchard(seed); o.go()
    fun next(kind: (Int) -> Boolean) = o.drops.filter { kind(it.kind) && it.lands > o.tick }.minByOrNull { it.lands }?.x ?: Float.NaN
    while (!o.over && o.tick < until) o.tick(if (idle > 0 && o.tick / TICKS % idle == idle - 1) Float.NaN else next { WORTH[it] > 0 })
    if (burr) { var n = 0; while (!o.over && n++ < 2000 && o.tick(next { it == BURR }) and STUNG == 0) { }; repeat(6) { o.tick(Float.NaN) } }
    return o
}

@Preview(widthDp = 411, heightDp = 914) @Composable fun First() = Screen({ Orchard(7) })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Early() = Screen({ round(3, 700, idle = 4) }, best = "1;64;3;22")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Busy() = Screen({ round(5, 3180, idle = 7) }, best = "1;64;3;22")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Ouch() = Screen({ round(4, 1500, burr = true) }, best = "1;64;3;22")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Record() = Screen({ round(4, ROUND + 600, idle = 9) }, best = "1;101;4;31", record = true)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Rules() = Screen({ round(3, 400) }, open = "rules")
@Preview(widthDp = 914, heightDp = 411) @Composable fun Wide() = Screen({ round(5, 2000, idle = 5) }, best = "1;64;3;22")
@Preview(widthDp = 320, heightDp = 480) @Composable fun Small() = Screen({ round(3, 2600, idle = 6) })
