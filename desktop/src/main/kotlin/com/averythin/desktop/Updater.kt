package com.averythin.desktop

import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import com.averythin.world.MainActivity
import com.averythin.world.ui.BarView
import com.averythin.world.ui.GameUpdates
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Looks on GitHub for a newer build each time the game starts (and from the pause menu), asks, and fetches it.
 * The new exe is saved beside the current one as "<name>.new"; the launcher, which is waiting for the game to close, swaps them over.
 */
class Updater private constructor(private val app: MainActivity, private val exe: File, private val restart: () -> Unit) : GameUpdates {
    private class Release(val build: Int, val file: String, val size: Long, val sha256: String, val notes: String)
    /** One download. Cancelling it and starting again must not let the first one finish the second. */
    private class Job { @Volatile var cancelled = false }

    private val ui = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("updates", 0)
    private var found: Release? = null
    private var job: Job? = null

    override var state = GameUpdates.State.IDLE; private set
    override var message = ""; private set
    override var progress = 0f; private set
    override val version get() = BUILD
    override val newVersion get() = found?.build ?: 0
    override val newSizeMb get() = ((found?.size ?: 0L) / 1_000_000L).toInt()
    override val notes get() = found?.notes ?: ""
    override var onChange: ((Boolean) -> Unit)? = null
    private var onDialog: ((Boolean) -> Unit)? = null

    override val lastChecked: String get() {
        val t = prefs.getString("checked", null)?.toLongOrNull() ?: return "never"
        val at = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())
        val day = when (ChronoUnit.DAYS.between(at.toLocalDate(), LocalDate.now())) {
            0L -> "today"
            1L -> "yesterday"
            else -> at.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH))
        }
        return "$day at " + at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
    }

    private fun change(s: GameUpdates.State, m: String = "") { state = s; message = m; onChange?.invoke(true); onDialog?.invoke(true) }
    private fun step(m: String, p: Float) { message = m; progress = p; onChange?.invoke(false); onDialog?.invoke(false) }

    override fun check() = check(false)

    /** At start-up a failure is kept quiet, so people without a connection can just play. */
    fun check(quiet: Boolean) {
        if (state == GameUpdates.State.CHECKING || state == GameUpdates.State.WORKING) return
        change(GameUpdates.State.CHECKING)
        thread(isDaemon = true, name = "update check") {
            val r = try { open("version.txt").use { parse(String(it.readNBytes(64_000), Charsets.UTF_8)) } } catch (e: Exception) { null }
            ui.post {
                if (r != null) prefs.edit().putString("checked", System.currentTimeMillis().toString()).apply()
                when {
                    r == null -> change(if (quiet && !app.showingUpdates()) GameUpdates.State.IDLE else GameUpdates.State.FAILED, "Couldn't reach GitHub. Check your internet connection and try again.")
                    r.build <= BUILD -> change(GameUpdates.State.UP_TO_DATE)
                    else -> { found = r; change(GameUpdates.State.AVAILABLE); if (quiet && !app.showingUpdates()) offer(r) }
                }
            }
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
            .message("You have version $BUILD. Version ${r.build} is out ($newSizeMb MB).\n\n" + (if (r.notes.isEmpty()) "" else "What's new:\n${r.notes}\n\n") + "Your world is saved first and carries over.")
            .negative("Not now").positive("Update now") { progressDialog(); update() }.show())
    }

    /** The start-up pop-up's own progress window; the pause menu draws its own. */
    private fun progressDialog() {
        val text = app.label("Starting…", 15f, Palette.TEXT, true)
        val bar = BarView(app, 0f, Palette.GOOD)
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = app.rounded(Palette.PANEL, 18f)
            setPadding(app.dpi(20f), app.dpi(18f), app.dpi(20f), app.dpi(16f))
            isClickable = true
            addView(text, LinearLayout.LayoutParams(-1, -2))
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = app.dpi(10f) })
            addView(LinearLayout(app).apply { gravity = Gravity.END; addView(app.chip("Cancel", false) { cancel() }) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = app.dpi(12f) })
        }
        val d = Dialog(app)
        d.setCancelable(false)
        d.setContentView(card)
        d.window.setLayout(app.dpi(380f), -2)
        hold(d)
        d.show()
        onDialog = { _ ->
            if (state == GameUpdates.State.WORKING) { text.text = message; bar.value = progress; bar.invalidate() }
            else {
                onDialog = null
                d.dismiss()
                if (state == GameUpdates.State.FAILED) hold(PixelDialog(app).title("The update didn't work").message(message).positive("OK").show())
            }
        }
    }

    override fun cancel() {
        val j = job ?: return
        j.cancelled = true; job = null
        change(GameUpdates.State.AVAILABLE)
    }

    override fun update() {
        val r = found ?: return
        if (state == GameUpdates.State.WORKING) return
        val me = Job(); job = me
        progress = 0f
        change(GameUpdates.State.WORKING, "Starting…")
        thread(isDaemon = true, name = "update download") {
            val new = File(exe.path + ".new")
            val why = try { download(r, new, me) } catch (e: Exception) { "The download stopped (${e.message ?: e.javaClass.simpleName})." }
            ui.post {
                // Decided here, on the game's own thread, so a last-moment Cancel always wins.
                if (me.cancelled) { if (job == null) new.delete(); return@post }
                if (why != null) { new.delete(); job = null; change(GameUpdates.State.FAILED, "$why\n\nNothing was changed, so you can keep playing this version."); return@post }
                job = null
                step("Saving your world and restarting…", 1f)
                // A moment for that to be seen; saving holds the game still.
                ui.postDelayed({ restart() }, 400)
            }
        }
    }

    /** Null when the new exe is safely on disk, otherwise what went wrong. */
    private fun download(r: Release, to: File, me: Job): String? {
        val out = try { FileOutputStream(to) } catch (e: IOException) {
            return "Windows won't let the game change files in this folder:\n${exe.parent}\n\nMove ${exe.name} somewhere like your Desktop and try again."
        }
        val sum = MessageDigest.getInstance("SHA-256")
        val mb = r.size / 1_000_000
        var got = 0L; var shown = -1
        out.use { o ->
            open(r.file).use { i ->
                val buf = ByteArray(1 shl 16)
                while (!me.cancelled) {
                    val n = i.read(buf)
                    if (n < 0 || me.cancelled) break      // a retry may already be writing this file
                    got += n
                    if (got > r.size) break
                    o.write(buf, 0, n); sum.update(buf, 0, n)
                    val pct = (got * 100 / r.size).toInt()
                    if (pct != shown) { shown = pct; val done = got / 1_000_000; ui.post { if (job === me) step("Downloading… $pct%  ($done of $mb MB)", pct / 100f) } }
                }
            }
        }
        if (me.cancelled) return null
        return if (got == r.size && sum.digest().joinToString("") { "%02x".format(it) } == r.sha256) null else "The download arrived damaged. Try again in a few minutes."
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
