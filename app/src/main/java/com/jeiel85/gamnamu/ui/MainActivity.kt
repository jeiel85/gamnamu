package com.jeiel85.gamnamu.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jeiel85.gamnamu.R
import com.jeiel85.gamnamu.core.*

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    /** Whether the orchard is in front and has the window's focus: time stands still while it is not. (The notification shade takes the focus without a pause.) */
    private var awake by mutableStateOf(false)
    private var resumed = false
    private var focused = false
    /**
     * In a build that can be debugged, what happens under the tree is also written to the log (tag "gamnamu"), for tools/play.py: while a round runs
     * the screen changes all the time and a screen-reader dump cannot be taken, so the script reads this instead.
     */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("gamnamu", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        // (A debug build can be started on a round of its own, for tools/play.py: --ei seed N.)
        val seed = if (tell != null) intent.getIntExtra("seed", 0) else 0
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = ORANGE, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
                Grove(best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = { kept.edit { putString("best", best.log) } }, awake = awake, seed = seed, tell = tell)
            }
        }
    }
    override fun onResume() { super.onResume(); resumed = true; awake = focused }
    override fun onPause() { resumed = false; awake = false; super.onPause() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); focused = hasFocus; awake = resumed && focused }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "감나무에서 감이 떨어져요. 화면을 누른 채 좌우로 끌면 바구니가 손가락을 따라가요. 바구니로 감을 받아요.\n\n" +
    "감은 1점, 말랑한 홍시는 3점이에요. 놓치지 않고 열 개를 이어 받을 때마다 5점을 더 받아요.\n\n" +
    "밤송이가 바구니에 닿으면 2점을 잃고, 잠깐 동안 감을 받지 못해요. 잎은 받아도 아무 일 없어요.\n\n" +
    "땅에 떨어진 감은 까치밥이에요.\n\n" +
    "한 판은 1분이에요. 갈수록 감이 자주, 빨리 떨어져요.\n\n" +
    "화면에서 나갔다 오거나 이 창을 닫은 뒤에는 멈춰 있다가, 누르면 이어서 가요."
/** How long after the minute is over its panel comes, in seconds. */
private const val END = .9f

/**
 * The whole orchard: the score and the time left on top, the tree's branch, what falls, and the basket that follows a finger.
 * `awake` is whether it is in front. `seed` (if not 0) is the round to begin with. `open`, `at`, `record` and `frozen` are for drawing it as a picture:
 * a panel that is open ("rules" or none), a round already under way or over, whether that round beat the best, and time standing still.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "field x0 y0 x1 y1" (where the field is on the screen), "go",
 * "sec 42 503" once a second of play (seconds left, the basket's place in tenths), "catch 1 12 4" (kind, score, row), "row 17", "sting 10", "miss 0 3" (kind, the magpie's share),
 * "over 57 41 9 2 17" (score, fruits caught, left to the magpie, burrs, longest row), "again", "held" and "goes" (time waits to be sent on, and is).
 */
@Composable
fun Grove(best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, awake: Boolean = true, seed: Int = 0, open: String = "", at: Orchard? = null, record: Boolean = false, frozen: Boolean = false, tell: ((String) -> Unit)? = null) {
    var round by remember { mutableStateOf(at ?: Orchard(if (seed != 0) seed else (System.nanoTime() % 100000).toInt() + 1)) }
    var beat by remember { mutableIntStateOf(0) }
    // What moves, read only where things are drawn: the time in seconds and when the last fruit was caught, the last row made, the last fruit missed; and where the finger wants the basket.
    var clock by remember { mutableFloatStateOf(10f) }
    val marks = remember { floatArrayOf(-9f, -9f, -9f) }
    val want = remember { floatArrayOf(Float.NaN) }
    /** What the top of the screen says, kept as values of their own so that it is written again only when they change. */
    var score by remember { mutableIntStateOf(round.score) }
    var row by remember { mutableIntStateOf(round.streak) }
    var secs by remember { mutableIntStateOf((round.left + TICKS - 1) / TICKS) }
    var sheet by rememberSaveable { mutableStateOf(open) }
    /** When the round ended (on `clock`), whether its panel may come, and whether it beat the best. */
    var endedAt by remember { mutableFloatStateOf(-9f) }
    var shown by remember { mutableStateOf(round.over) }
    var fresh by remember { mutableStateOf(record) }
    /** Whether time is waiting to be sent on: after the orchard was out of sight and after the rules were open. It goes on with the next press. */
    var held by remember { mutableStateOf(false) }
    val art = Art(
        ImageBitmap.imageResource(R.drawable.basket), ImageBitmap.imageResource(R.drawable.persimmon), ImageBitmap.imageResource(R.drawable.hongsi),
        ImageBitmap.imageResource(R.drawable.burr), ImageBitmap.imageResource(R.drawable.leaf), ImageBitmap.imageResource(R.drawable.magpie),
    )

    // (The round is not something Compose watches: whatever changes what is shown as words counts `beat` up, and it is read here, after it.)
    val o = beat.let { round }
    val began = o.began; val over = o.over
    val still = sheet != "" || !awake || frozen || (over && shown)

    fun hold() { want[0] = Float.NaN; if (round.began && !round.over && !held) { held = true; tell?.invoke("held") } }
    // (Held the moment the orchard leaves the front, not a frame later: the screen may not be drawn again before it is gone.)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hold() }

    LaunchedEffect(still, round) {
        if (still) { hold(); return@LaunchedEffect }
        var last = 0L; var owed = 0f
        while (true) {
            val now = withFrameNanos { it }; val passed = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now
            clock += passed
            if (round.over) { if (!shown && clock - endedAt >= END) shown = true; continue }
            if (!round.began || held) continue
            owed += passed * TICKS
            while (owed >= 1f && !round.over) {
                owed -= 1f
                val r = round; val did = r.tick(want[0])
                if (did and CAUGHT != 0) { marks[0] = clock; sound.fruit(did and SOFT != 0); tell?.invoke("catch ${r.drops[r.last].kind} ${r.score} ${r.streak}") }
                if (did and ROWED != 0) { marks[1] = clock; sound.row(); tell?.invoke("row ${r.score}") }
                if (did and STUNG != 0) { sound.sting(); tell?.invoke("sting ${r.score}") }
                if (did and MISSED != 0) { marks[2] = clock; sound.miss(); tell?.invoke("miss ${r.drops[r.last].kind} ${r.share}") }
                if (did and OVER != 0) { endedAt = clock; sound.end(); fresh = best.note(r.score, r.longest); save(); tell?.invoke("over ${r.score} ${r.caught} ${r.share} ${r.stung} ${r.longest}"); beat++ }
                else if (r.tick % TICKS == 0) tell?.invoke("sec ${r.left / TICKS} ${(r.basket * 10).toInt()}")
            }
            if (round.score != score) score = round.score
            if (round.streak != row) row = round.streak
            if ((round.left + TICKS - 1) / TICKS != secs) secs = (round.left + TICKS - 1) / TICKS
        }
    }

    val press by rememberUpdatedState { ->
        // (Nothing is pressed while a panel is open or after the end, however the touch got here.)
        if (sheet == "" && !round.over) {
            if (!round.began) { round.go(); sound.go(); tell?.invoke("go"); beat++ } else if (held) { held = false; tell?.invoke("goes") }
        }
    }
    fun again() { round = Orchard((System.nanoTime() % 100000).toInt() + 1); score = 0; row = 0; secs = ROUND / TICKS; shown = false; fresh = false; held = false; want[0] = Float.NaN; marks.fill(-9f); tell?.invoke("again"); beat++ }

    BackHandler(sheet == "rules") { sheet = "" }
    // In a round, going back (a swipe in from the edge of the screen, with a finger meant for the basket) holds it; once more, held, leaves.
    BackHandler(sheet == "" && began && !over && !held) { hold() }

    Box(Modifier.fillMaxSize()) {
        // The field takes the whole screen. The basket goes to where the finger is, across; the finger that came down last counts.
        val density = LocalDensity.current
        val top = with(density) { WindowInsets.safeDrawing.getTop(this) + 84.dp.toPx() }; val foot = with(density) { WindowInsets.safeDrawing.getBottom(this).toFloat() }
        Canvas(
            Modifier.fillMaxSize()
                // (The lowest part of the screen, where the finger is, is kept from the system's edge gestures, as far as the system allows.)
                .systemGestureExclusion { c -> with(density) { Rect(0f, c.size.height - foot - 200.dp.toPx(), c.size.width.toFloat(), c.size.height - foot) } }
                .then(if (tell == null) Modifier else Modifier.onGloballyPositioned { c -> c.boundsInWindow().let { r -> Lay(r.size, top, r.height - foot).let { tell("field ${(r.left + it.left).toInt()} ${(r.top + it.y(0f)).toInt()} ${(r.left + it.left + it.wide).toInt()} ${(r.top + it.y(100f)).toInt()}") } } })
                .semantics {
                    contentDescription = "감나무 아래"
                    // (A screen reader cannot drag: it moves the basket a step at a time.)
                    customActions = listOf(-1 to "바구니 왼쪽으로", 1 to "바구니 오른쪽으로").map { (to, says) -> CustomAccessibilityAction(says) { press(); want[0] = (round.basket + to * 20f).coerceIn(HALF, WIDE - HALF); true } }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        var mine = -1L
                        while (true) {
                            val e = awaitPointerEvent()
                            for (c in e.changes) if (c.changedToDown()) { mine = c.id.value; press() }
                            val down = e.changes.filter { it.pressed }; val by = down.firstOrNull { it.id.value == mine } ?: down.lastOrNull()
                            // (With no finger down the basket stays where it is.)
                            if (by != null) want[0] = Lay(size.toSize(), top, size.height - foot).back(by.position.x) else if (e.changes.any { !it.pressed && it.previousPressed }) want[0] = Float.NaN
                        }
                    }
                },
        ) { grove(art, round, Look(clock, marks[0], marks[1], marks[2]), top, size.height - foot) }

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val low = maxHeight < 560.dp
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Row(Modifier.fillMaxWidth().height(if (low) 48.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "점수 $score" }, verticalAlignment = Alignment.Bottom) {
                        Text("$score", Modifier.clearAndSetSemantics { }, fontSize = if (low) 28.sp else 34.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1)
                        Text("점", Modifier.padding(start = 3.dp, bottom = 5.dp).clearAndSetSemantics { }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .8f), maxLines = 1)
                    }
                    if (row >= 3) Text("${row}개째", Modifier.padding(start = 10.dp).clip(RoundedCornerShape(10.dp)).background(ORANGE).padding(horizontal = 8.dp, vertical = 2.dp).semantics { contentDescription = "이어 받은 감 ${row}개" }, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    Text(if (best.rounds > 0) "최고 ${best.most}" else "", Modifier.weight(1f).padding(start = 10.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .75f), maxLines = 1, softWrap = false)
                    Text("${secs}초", Modifier.padding(end = 4.dp).semantics { contentDescription = "남은 시간 ${secs}초" }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (secs <= 10) RED else INK, maxLines = 1)
                    Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                    Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
                }
                // How much of the minute is left. (Drawn from the round itself with every picture; `clock` is read so that it is drawn again.)
                Canvas(Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics { }) { clock.let { timeLeft(round.left / ROUND.toFloat()) } }
            }
            if (!over && (!began || (held && !frozen))) Text(
                if (began) "누르면 이어서 가요" else "누른 채 좌우로 끌면 바구니가 따라가요.\n누르면 시작해요",
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(PANEL.copy(alpha = .94f)).padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = INK, textAlign = TextAlign.Center,
            )
        }

        if (over && shown && sheet == "") Panel("${o.score}점", null) {
            Row(verticalAlignment = Alignment.CenterVertically) { Image(art.persimmon, null, Modifier.size(22.dp)); Text("받은 감 ${o.caught}개 (홍시 ${o.soft}개)", Modifier.padding(start = 6.dp), fontSize = 15.sp, color = INK) }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) { Image(art.magpie, null, Modifier.size(26.dp)); Text("까치밥 ${o.share}개", Modifier.padding(start = 6.dp), fontSize = 15.sp, color = INK) }
            Text("밤송이 ${o.stung}번", Modifier.padding(top = 4.dp), fontSize = 15.sp, color = INK)
            Text("가장 길게 이어 받은 감 ${o.longest}개", Modifier.padding(top = 4.dp), fontSize = 15.sp, color = INK)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("최고 ${best.most}점", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
                if (fresh) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(RED).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button({ again() }, Modifier.padding(top = 16.dp).heightIn(min = 52.dp).widthIn(min = 180.dp)) { Text("다시 하기", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the orchard. A touch beside it closes it, if it can be closed; one that cannot be closed leaves what shows beside it to be touched. */
@Composable
private fun Panel(title: String, close: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0x7A2A1C10)).then(if (close != null) Modifier.pointerInput(close) { detectTapGestures { close() } } else Modifier).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
