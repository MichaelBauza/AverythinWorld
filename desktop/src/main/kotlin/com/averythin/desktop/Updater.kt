package com.averythin.desktop

import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import com.averythin.world.MainActivity
import com.averythin.world.ui.BarView
import com.averythin.world.ui.PixelDialog
import com.averythin.world.ui.Palette
import com.averythin.world.ui.chip
import com.averythin.world.ui.dpi
import com.averythin.world.ui.label
import com.averythin.world.ui.rounded
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Looks on GitHub for a newer build each time the game starts, asks, and fetches it.
 * The new exe is saved beside the current one as "<name>.new"; the launcher, which is waiting for the game to close, swaps them over.
 */
class Updater private constructor(private val app: MainActivity, private val exe: File, private val restart: () -> Unit) {
    private class Release(val build: Int, val file: String, val size: Long, val sha256: String, val notes: String)

    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false

    fun check() {
        thread(isDaemon = true, name = "update check") {
            // No connection, or nothing published: say nothing and let people play.
            val r = try { open("version.txt").use { parse(String(it.readNBytes(64_000), Charsets.UTF_8)) } } catch (e: Exception) { null }
            if (r != null && r.build > BUILD) ui.post { offer(r) }
        }
    }

    private fun open(name: String): InputStream {
        val c = URI("$base/$name").toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 20000; c.useCaches = false
        c.setRequestProperty("User-Agent", "AverythinWorld/$BUILD")
        if (c.responseCode != 200) throw IOException("GitHub answered ${c.responseCode}")
        return c.inputStream
    }

    /** "key=value" lines, an empty line, then what's new in plain words. */
    private fun parse(t: String): Release? {
        val text = t.removePrefix("﻿").replace("\r", "")
        val v = text.substringBefore("\n\n").lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        val file = v["file"] ?: return null
        val sha = v["sha256"]?.lowercase() ?: return null
        val size = v["size"]?.toLongOrNull() ?: return null
        if (!file.matches(Regex("[A-Za-z0-9._-]+")) || !sha.matches(Regex("[0-9a-f]{64}")) || size !in 1..400_000_000L) return null
        return Release(v["build"]?.toIntOrNull() ?: return null, file, size, sha, text.substringAfter("\n\n", "").trim())
    }

    private fun hold(d: Dialog) { app.holdTime(true); d.onGone { app.holdTime(false) } }

    private fun offer(r: Release) {
        hold(PixelDialog(app).title("A new version is ready")
            .message("You have version $BUILD. Version ${r.build} is out (${r.size / 1_000_000} MB).\n\n" + (if (r.notes.isEmpty()) "" else "What's new:\n${r.notes}\n\n") + "Your world is saved first and carries over.")
            .negative("Not now").positive("Update now") { fetch(r) }.show())
    }

    private fun problem(why: String) { hold(PixelDialog(app).title("The update didn't work").message("$why\n\nNothing was changed, so you can keep playing this version.").positive("OK").show()) }

    private fun fetch(r: Release) {
        cancelled = false
        val text = app.label("Downloading… 0%", 15f, Palette.TEXT, true)
        val bar = BarView(app, 0f, Palette.GOOD)
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = app.rounded(Palette.PANEL, 18f)
            setPadding(app.dpi(20f), app.dpi(18f), app.dpi(20f), app.dpi(16f))
            isClickable = true
            addView(text, LinearLayout.LayoutParams(-1, -2))
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = app.dpi(10f) })
        }
        val d = Dialog(app)
        card.addView(LinearLayout(app).apply { gravity = Gravity.END; addView(app.chip("Cancel", false) { cancelled = true; d.dismiss() }) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = app.dpi(12f) })
        d.setCancelable(false)
        d.setContentView(card)
        d.window.setLayout(app.dpi(360f), -2)
        hold(d)
        d.show()
        thread(isDaemon = true, name = "update download") {
            val new = File(exe.path + ".new")
            var why: String? = null
            try {
                val out = try { FileOutputStream(new) } catch (e: IOException) { null }
                if (out == null) why = "Windows won't let the game change files in this folder:\n${exe.parent}\n\nMove ${exe.name} somewhere like your Desktop and try again."
                else {
                    val sum = MessageDigest.getInstance("SHA-256")
                    var got = 0L; var shown = 0
                    out.use { o ->
                        open(r.file).use { i ->
                            val buf = ByteArray(1 shl 16)
                            while (!cancelled) {
                                val n = i.read(buf)
                                if (n < 0) break
                                got += n
                                if (got > r.size) break
                                o.write(buf, 0, n); sum.update(buf, 0, n)
                                val pct = (got * 100 / r.size).toInt()
                                if (pct != shown) { shown = pct; ui.post { text.text = "Downloading… $pct%"; bar.value = pct / 100f; bar.invalidate() } }
                            }
                        }
                    }
                    if (!cancelled && (got != r.size || sum.digest().joinToString("") { "%02x".format(it) } != r.sha256)) why = "The download arrived damaged. Try again in a few minutes."
                }
            } catch (e: Exception) { why = "The download stopped: ${e.message ?: e.javaClass.simpleName}" }
            ui.post {
                // Decided here, on the game's own thread, so a last-moment Cancel always wins.
                if (cancelled || why != null) { new.delete(); if (!cancelled) { d.dismiss(); problem(why!!) } }
                else { text.text = "Restarting…"; restart() }
            }
        }
    }

    companion object {
        const val PAGE = "github.com/MichaelBauza/AverythinWorld/releases/tag/pc"
        /** Exit code that tells the launcher a new version is waiting. */
        const val RESTART = 77
        /** Set when the exe is built; 0 when run straight from the sources. */
        val BUILD: Int = Integer.getInteger("averythin.build", 0)
        private val base: String = System.getProperty("averythin.update") ?: "https://github.com/MichaelBauza/AverythinWorld/releases/download/pc"

        fun create(app: MainActivity, test: Boolean, restart: () -> Unit): Updater? {
            val exe = System.getenv("AVERYTHIN_EXE")?.let { File(it) } ?: return null
            if (BUILD == 0 || !exe.isFile || (test && System.getProperty("averythin.update") == null)) return null
            return Updater(app, exe, restart)
        }
    }
}
