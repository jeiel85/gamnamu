package com.jeiel85.gamnamu.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the orchard asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** The round begins. */
    fun go()
    /** A fruit falls into the basket; a soft one sounds fuller. */
    fun fruit(soft: Boolean)
    /** Ten in a row. */
    fun row()
    /** A burr. */
    fun sting()
    /** A fruit comes to the ground. */
    fun miss()
    /** The minute is over. */
    fun end()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var rustle: Int? = null
    @Volatile private var tok: Int? = null
    @Volatile private var plop: Int? = null
    @Volatile private var ring: Int? = null
    @Volatile private var buzz: Int? = null
    @Volatile private var thud: Int? = null
    @Volatile private var home: Int? = null

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-7 * d) * (d / .004).coerceAtMost(1.0) }
            // The start: the branch is shaken, leaves rustle.
            rustle = load("rustle-v1", .6) { t -> hiss(t) * sin(PI * t / .6) * (.6 + .4 * sin(2 * PI * 11 * t)) * .2 }
            // Into the basket: a knock on wicker, with a small note; a soft fruit lands lower and fuller.
            tok = load("tok-v1", .25) { t -> (sin(2 * PI * (300 - 500 * t) * t) * exp(-30 * t) * .6 + note(t, 0.0, 880.0) * .14) * (t / .003).coerceAtMost(1.0) }
            plop = load("plop-v1", .35) { t -> (sin(2 * PI * (210 - 260 * t) * t) * exp(-18 * t) * .7 + note(t, 0.0, 659.3) * .16 + note(t, .06, 987.8) * .12) * (t / .003).coerceAtMost(1.0) }
            // Ten in a row: three notes going up.
            ring = load("ring-v1", 1.0) { t -> (note(t, 0.0, 784.0) + note(t, .09, 987.8) + note(t, .18, 1318.5)) * .22 }
            // A burr: a short harsh buzz.
            buzz = load("buzz-v1", .3) { t -> (if (sin(2 * PI * 140 * t) > 0) 1.0 else -1.0) * exp(-11 * t) * (.6 + .4 * sin(2 * PI * 31 * t)) * (t / .004).coerceAtMost(1.0) * .22 }
            // On the ground: a small dull thud.
            thud = load("thud-v1", .2) { t -> sin(2 * PI * (120 - 150 * t) * t) * exp(-24 * t) * (t / .003).coerceAtMost(1.0) * .45 }
            // The end: four notes, the last left to ring.
            home = load("home-v1", 1.3) { t -> (note(t, 0.0, 523.3) + note(t, .12, 659.3) + note(t, .24, 784.0) + note(t, .36, 1046.5)) * .22 }
        }
    }

    override fun go() = play(rustle, .5f)
    override fun fruit(soft: Boolean) = play(if (soft) plop else tok, .6f)
    override fun row() = play(ring, .55f)
    override fun sting() = play(buzz, .6f)
    override fun miss() = play(thud, .4f)
    override fun end() = play(home, .6f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Gamnamu", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
