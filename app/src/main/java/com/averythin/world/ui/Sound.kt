package com.averythin.world.ui

import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * All sound is generated live, so the app ships no audio files. Weather, time of day and the fire set the
 * ambience; the people at work make the sounds of their work; a slow pad plays underneath as music.
 */
class SoundEngine(private val prefs: SharedPreferences) {
    companion object {
        private const val RATE = 22050
        private const val BLOCK = 1024
        const val FX_CHOP = 0
        const val FX_HAMMER = 1
        const val FX_PICK = 2
        const val FX_TICK = 3
        const val FX_THUD = 4
    }

    @Volatile var master = prefs.getFloat("vol_master", 0.8f)
    @Volatile var music = prefs.getFloat("vol_music", 0.45f)
    @Volatile var ambience = prefs.getFloat("vol_amb", 0.7f)
    @Volatile var effects = prefs.getFloat("vol_fx", 0.8f)
    @Volatile var muted = prefs.getBoolean("snd_muted", false)

    // What the world sounds like right now, 0..1 each.
    @Volatile var rain = 0f
    @Volatile var wind = 0.2f
    @Volatile var fire = 0f
    @Volatile var day = 0f
    @Volatile var night = 0f

    private class Fx(val kind: Int, val vol: Float)
    private val queue = ConcurrentLinkedQueue<Fx>()
    @Volatile private var running = false
    private var thread: Thread? = null

    fun savePrefs() {
        prefs.edit().putFloat("vol_master", master).putFloat("vol_music", music).putFloat("vol_amb", ambience)
            .putFloat("vol_fx", effects).putBoolean("snd_muted", muted).apply()
    }

    fun play(kind: Int, volume: Float = 1f) {
        if (!running || volume < 0.03f || queue.size > 12) return
        queue.add(Fx(kind, volume.coerceAtMost(1f)))
    }

    fun start() {
        if (running) return
        running = true
        thread = Thread { run() }.apply { isDaemon = true; name = "averythin-sound"; start() }
    }

    fun stop() {
        running = false
        try { thread?.join(400) } catch (_: Exception) { }
        thread = null
        queue.clear()
    }

    // ------------------------------------------------------------------ synthesis

    private class Voice { var kind = 0; var t = 0f; var vol = 0f; var ph = 0f; var on = false }

    private var seed = 12345
    private fun rnd(): Float { seed = seed * 1664525 + 1013904223; return ((seed ushr 8) and 0xFFFF) / 32768f - 1f }
    private fun rnd01(): Float = (rnd() + 1f) * 0.5f

    private fun run() {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(max(minBuf, BLOCK * 2 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) { running = false; return }
        track.play()
        val buf = ShortArray(BLOCK)
        val dt = 1f / RATE

        // Noise filters
        var windLp = 0f; var windLp2 = 0f
        var rainLp = 0f
        var rumble = 0f
        var crackle = 0f; var crackleLp = 0f
        // Birds
        var birdT = 99f; var birdF0 = 2400f; var birdF1 = 3200f; var birdPh = 0f; var birdGap = 1f; var birdVol = 0f; var birdLeft = 0
        // Crickets
        var cricketPh = 0f; var cricketT = 0f
        // Music pad
        val chords = arrayOf(
            floatArrayOf(110.00f, 164.81f, 220.00f, 261.63f),   // A minor
            floatArrayOf(87.31f, 130.81f, 174.61f, 220.00f),    // F
            floatArrayOf(130.81f, 196.00f, 261.63f, 329.63f),   // C
            floatArrayOf(98.00f, 146.83f, 196.00f, 246.94f)     // G
        )
        val padPh = FloatArray(4); val padAmp = FloatArray(4)
        var chord = 0; var chordT = 0f
        var lfoT = 0f
        val voices = Array(8) { Voice() }
        var gMaster = 0f

        try {
            while (running) {
                // Take new effects.
                while (true) {
                    val e = queue.poll() ?: break
                    val v = voices.firstOrNull { !it.on } ?: voices[0]
                    v.on = true; v.kind = e.kind; v.t = 0f; v.vol = e.vol; v.ph = 0f
                }
                val mst = if (muted) 0f else master
                val mus = music; val amb = ambience; val fxv = effects
                val rainA = rain; val windA = wind; val fireA = fire; val dayA = day; val nightA = night
                for (n in 0 until BLOCK) {
                    lfoT += dt
                    // ---- wind: slow swells of low noise
                    val nz = rnd()
                    windLp += (nz - windLp) * 0.012f
                    windLp2 += (windLp - windLp2) * 0.03f
                    val swell = 0.55f + 0.45f * sin(lfoT * 0.21f * 2f * PI.toFloat()) * sin(lfoT * 0.07f * 2f * PI.toFloat() + 1f)
                    var s = windLp2 * 9f * windA * swell
                    // ---- rain: bright hiss and the odd drop
                    rainLp += (nz - rainLp) * 0.35f
                    s += (nz - rainLp) * 0.38f * rainA
                    if (rainA > 0.05f && rnd01() < 0.0016f * rainA) s += rnd() * 0.25f * rainA
                    // ---- fire: a low rumble and sharp pops
                    if (fireA > 0.02f) {
                        rumble += (nz - rumble) * 0.02f
                        s += rumble * 2.2f * fireA * (0.7f + 0.3f * sin(lfoT * 11f))
                        if (rnd01() < 0.0009f) crackle = 0.7f * rnd01() + 0.3f
                        crackle *= 0.9985f
                        crackleLp += (rnd() - crackleLp) * 0.6f
                        s += crackleLp * crackle * 0.45f * fireA
                    }
                    // ---- birds by day
                    if (dayA > 0.4f && rainA < 0.3f) {
                        birdGap -= dt
                        if (birdGap <= 0f && birdLeft == 0) {
                            birdLeft = 2 + (rnd01() * 4).toInt(); birdT = 0f
                            birdF0 = 2100f + rnd01() * 900f; birdF1 = birdF0 + (rnd() * 700f); birdVol = 0.05f + 0.05f * rnd01()
                            birdGap = 1.5f + rnd01() * 5f
                        }
                        if (birdLeft > 0) {
                            birdT += dt
                            val seg = 0.085f
                            val k = birdT / seg
                            if (k >= 1f) { birdLeft--; birdT = 0f; if (birdLeft == 0) birdGap = 1.5f + rnd01() * 5f }
                            else {
                                val f = birdF0 + (birdF1 - birdF0) * k
                                birdPh += 2f * PI.toFloat() * f * dt
                                s += sin(birdPh) * sin(k * PI.toFloat()) * birdVol * dayA
                            }
                        }
                    }
                    // ---- crickets by night
                    if (nightA > 0.5f && rainA < 0.2f) {
                        cricketT += dt
                        val gate = if ((cricketT * 0.9f) % 1f < 0.55f) 1f else 0f
                        val pulse = max(0f, sin(cricketT * 2f * PI.toFloat() * 17f))
                        cricketPh += 2f * PI.toFloat() * 4300f * dt
                        s += sin(cricketPh) * pulse * gate * 0.035f * (nightA - 0.5f) * 2f
                    }
                    s *= amb

                    // ---- music: a slow pad over four chords
                    chordT += dt
                    if (chordT > 14f) { chordT = 0f; chord = (chord + 1) % chords.size }
                    var pad = 0f
                    val notes = chords[chord]
                    for (k in 0 until 4) {
                        padAmp[k] += (1f - padAmp[k]) * 0.00006f
                        padPh[k] += 2f * PI.toFloat() * notes[k] * dt
                        val sw = 0.6f + 0.4f * sin(lfoT * (0.11f + k * 0.037f) * 2f * PI.toFloat() + k)
                        pad += (sin(padPh[k]) + 0.35f * sin(padPh[k] * 2.003f)) * sw * 0.07f
                    }
                    val edge = min(1f, min(chordT, 14f - chordT) / 2.5f)
                    s += pad * mus * edge

                    // ---- effects: the sounds of work
                    var fxs = 0f
                    for (v in voices) {
                        if (!v.on) continue
                        v.t += dt
                        val t = v.t
                        when (v.kind) {
                            FX_CHOP -> {
                                v.ph += 2f * PI.toFloat() * (150f - 380f * t.coerceAtMost(0.1f)) * dt
                                fxs += (sin(v.ph) * exp(-t * 28f) * 0.9f + rnd() * exp(-t * 90f) * 0.5f) * v.vol
                                if (t > 0.22f) v.on = false
                            }
                            FX_HAMMER -> {
                                v.ph += 2f * PI.toFloat() * 520f * dt
                                val t2 = t - 0.11f
                                fxs += (sin(v.ph) * exp(-t * 55f) * 0.55f + rnd() * exp(-t * 130f) * 0.4f) * v.vol
                                if (t2 > 0f) fxs += sin(v.ph * 1.06f) * exp(-t2 * 55f) * 0.4f * v.vol
                                if (t > 0.3f) v.on = false
                            }
                            FX_PICK -> {
                                v.ph += 2f * PI.toFloat() * 1750f * dt
                                fxs += (sin(v.ph) * exp(-t * 45f) * 0.35f + rnd() * exp(-t * 110f) * 0.55f) * v.vol
                                if (t > 0.18f) v.on = false
                            }
                            FX_TICK -> {
                                v.ph += 2f * PI.toFloat() * 900f * dt
                                fxs += sin(v.ph) * exp(-t * 90f) * 0.45f * v.vol
                                if (t > 0.08f) v.on = false
                            }
                            else -> {
                                v.ph += 2f * PI.toFloat() * 90f * dt
                                fxs += (sin(v.ph) * exp(-t * 20f) * 0.8f + rnd() * exp(-t * 70f) * 0.3f) * v.vol
                                if (t > 0.25f) v.on = false
                            }
                        }
                    }
                    s += fxs * fxv
                    gMaster += (mst - gMaster) * 0.0004f
                    val o = s * gMaster
                    val soft = o / (1f + abs(o))
                    buf[n] = (soft * 26000f).toInt().coerceIn(-32000, 32000).toShort()
                }
                track.write(buf, 0, BLOCK)
            }
        } catch (_: Exception) {
        } finally {
            try { track.stop() } catch (_: Exception) { }
            track.release()
        }
    }
}
