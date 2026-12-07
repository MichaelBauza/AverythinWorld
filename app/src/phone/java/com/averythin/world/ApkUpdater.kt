package com.averythin.world

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.averythin.world.ui.GameUpdates
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread

/**
 * The phone's updater. Looks at the "latest" release on GitHub for a newer build, streams the new APK straight into Android's
 * installer (checking its size and SHA-256 first), then Android asks the player to confirm. Same rules as the PC one: nothing is
 * changed unless the file arrives whole, and a failure leaves the game as it was.
 */
class ApkUpdater(private val app: Application) : GameUpdates {
    private class Release(val build: Int, val file: String, val size: Long, val sha256: String, val notes: String)
    /** One download. Cancelling it and starting again must not let the first one finish the second. */
    private class Job { @Volatile var cancelled = false; @Volatile var session = -1 }

    private val ui = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("updates", 0)
    private var found: Release? = null
    private var job: Job? = null
    private var offered = 0
    private var activity: WeakReference<MainActivity>? = null

    override var state = GameUpdates.State.IDLE; private set
    override var message = ""; private set
    override var progress = 0f; private set
    @Suppress("DEPRECATION")
    override val version: Int = try { app.packageManager.getPackageInfo(app.packageName, 0).versionCode } catch (e: Exception) { 0 }
    override val newVersion get() = found?.build ?: 0
    override val newSizeMb get() = maxOf(1L, (((found?.size ?: 0L) + 500_000L) / 1_000_000L)).toInt()
    override val notes get() = found?.notes ?: ""
    override var onChange: ((Boolean) -> Unit)? = null
    override val workingNote = "When it's ready, Android asks you to confirm the install. Your world is saved first and carries over."

    /** Where the files are. A test can point this somewhere else by putting the address in files/update-url.txt. */
    private val base: String get() = try {
        File(app.filesDir, "update-url.txt").takeIf { it.isFile }?.readText()?.trim()?.trimEnd('/')?.ifEmpty { null }
    } catch (e: Exception) { null } ?: "https://github.com/MichaelBauza/AverythinWorld/releases/download/latest"

    override val lastChecked: String get() {
        val t = prefs.getString("checked", null)?.toLongOrNull() ?: return "never"
        val then = Calendar.getInstance().apply { timeInMillis = t }
        val now = Calendar.getInstance()
        fun day(c: Calendar) = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val d = when (day(then)) {
            day(now) -> "today"
            day(yesterday) -> "yesterday"
            else -> SimpleDateFormat("MMMM d, yyyy", Locale.ENGLISH).format(then.time)
        }
        return d + " at " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(then.time)
    }

    private fun change(s: GameUpdates.State, m: String = "") {
        state = s; message = m
        Log.i("AverythinUpdate", "$s ${m.replace('\n', ' ')}")
        onChange?.invoke(true)
    }
    private fun step(m: String, p: Float) { message = m; progress = p; onChange?.invoke(false) }

    private val result = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val me = job ?: return
            if (i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != me.session) return
            when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val next = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (next == null) { job = null; change(GameUpdates.State.FAILED, "Android didn't show its install screen.\n\nNothing was changed."); return }
                    step("Waiting for you to confirm the install…", 1f)
                    try { app.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
                        job = null; change(GameUpdates.State.FAILED, "Android didn't show its install screen.\n\nNothing was changed.")
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {}      // the new version replaces this one and closes the game
                PackageInstaller.STATUS_FAILURE_ABORTED -> { if (me.session >= 0) job = null; change(GameUpdates.State.AVAILABLE, "The install was cancelled, so nothing changed.") }
                else -> {
                    job = null
                    val why = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.takeIf { it.isNotBlank() }
                    change(GameUpdates.State.FAILED, "Android wouldn't install it" + (why?.let { " ($it)" } ?: "") + ".\n\nNothing was changed, so you can keep playing this version.")
                }
            }
        }
    }

    init {
        val filter = IntentFilter(ACTION)
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(result, filter, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(result, filter)
        // Leftovers from a run that was closed half way.
        try { app.packageManager.packageInstaller.mySessions.forEach { app.packageManager.packageInstaller.abandonSession(it.sessionId) } } catch (e: Exception) {}
    }

    fun attach(a: MainActivity) { activity = WeakReference(a); if (state == GameUpdates.State.AVAILABLE) offer(a) }
    fun detach(a: MainActivity) { if (activity?.get() === a) activity = null }

    private fun offer(a: MainActivity) {
        val r = found ?: return
        if (offered == r.build) return
        offered = r.build
        a.offerUpdate()
    }

    override fun check() = check(false)

    /** At start-up a failure is kept quiet, so people without a connection can just play. */
    fun check(quiet: Boolean) {
        if (state == GameUpdates.State.CHECKING || state == GameUpdates.State.WORKING) return
        change(GameUpdates.State.CHECKING)
        thread(isDaemon = true, name = "update check") {
            val r = try { open("version.txt").use { parse(it.bufferedReader(Charsets.UTF_8).readText().take(64_000)) } } catch (e: Exception) { Log.w("AverythinUpdate", "check failed: $e"); null }
            ui.post {
                if (r != null) prefs.edit().putString("checked", System.currentTimeMillis().toString()).apply()
                when {
                    r == null -> change(if (quiet) GameUpdates.State.IDLE else GameUpdates.State.FAILED, "Couldn't reach GitHub. Check your internet connection and try again.")
                    r.build <= version -> change(GameUpdates.State.UP_TO_DATE)
                    else -> {
                        found = r; change(GameUpdates.State.AVAILABLE)
                        if (quiet) activity?.get()?.let { offer(it) }
                        // Lets an automated test run the whole update without anyone tapping (needs adb to create the file).
                        if (File(app.filesDir, "update-auto.txt").isFile) update()
                    }
                }
            }
        }
    }

    private fun open(name: String): java.io.InputStream {
        val c = URL("$base/$name").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 20000; c.useCaches = false
        c.setRequestProperty("User-Agent", "AverythinWorld/$version")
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
        if (!file.matches(Regex("[A-Za-z0-9._-]+")) || !sha.matches(Regex("[0-9a-f]{64}")) || size !in 1..200_000_000L) return null
        return Release(v["build"]?.toIntOrNull() ?: return null, file, size, sha, text.substringAfter("\n\n", "").trim())
    }

    override fun cancel() {
        val j = job ?: return
        j.cancelled = true; job = null
        if (j.session >= 0) try { app.packageManager.packageInstaller.abandonSession(j.session) } catch (e: Exception) {}
        change(GameUpdates.State.AVAILABLE)
    }

    override fun update() {
        val r = found ?: return
        if (state == GameUpdates.State.WORKING) return
        // Android makes each app ask once for the right to install other apps (which is what an update is).
        if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
            change(GameUpdates.State.AVAILABLE, "Android needs your OK first. On the screen that opens, switch on “Allow from this source”, then come back and tap Update now again.")
            try { app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
            return
        }
        val me = Job(); job = me
        progress = 0f
        change(GameUpdates.State.WORKING, "Starting…")
        val installer = app.packageManager.packageInstaller
        val session = try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setSize(r.size) }
            installer.openSession(installer.createSession(params).also { me.session = it })
        } catch (e: Exception) { job = null; change(GameUpdates.State.FAILED, "Android wouldn't start the update (${e.message ?: e.javaClass.simpleName}).\n\nNothing was changed."); return }
        thread(isDaemon = true, name = "update download") {
            val why = try { download(r, session, me) } catch (e: Exception) { "The download stopped (${e.message ?: e.javaClass.simpleName})." }
            ui.post {
                // Decided here, on the game's own thread, so a last-moment Cancel always wins.
                if (me.cancelled) { try { session.abandon() } catch (e: Exception) {}; return@post }
                if (why != null) {
                    try { session.abandon() } catch (e: Exception) {}
                    job = null; change(GameUpdates.State.FAILED, "$why\n\nNothing was changed, so you can keep playing this version."); return@post
                }
                step("Saving your world…", 1f)
                activity?.get()?.saveNow()
                try {
                    val intent = Intent(ACTION).setPackage(app.packageName)
                    val pi = PendingIntent.getBroadcast(app, me.session, intent, PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
                    session.commit(pi.intentSender)
                    session.close()
                } catch (e: Exception) {
                    try { session.abandon() } catch (x: Exception) {}
                    job = null; change(GameUpdates.State.FAILED, "Android wouldn't install it (${e.message ?: e.javaClass.simpleName}).\n\nNothing was changed.")
                }
            }
        }
    }

    /** Null when the new APK is whole and sitting in the installer's session, otherwise what went wrong. */
    private fun download(r: Release, session: PackageInstaller.Session, me: Job): String? {
        val sum = MessageDigest.getInstance("SHA-256")
        val total = "%.1f".format(Locale.ENGLISH, r.size / 1_000_000.0)
        var got = 0L; var shown = -1
        session.openWrite("apk", 0, r.size).use { out ->
            open(r.file).use { i ->
                val buf = ByteArray(1 shl 16)
                while (!me.cancelled) {
                    val n = i.read(buf)
                    if (n < 0 || me.cancelled) break
                    got += n
                    if (got > r.size) break
                    out.write(buf, 0, n); sum.update(buf, 0, n)
                    val pct = (got * 100 / r.size).toInt()
                    if (pct != shown) { shown = pct; val done = "%.1f".format(Locale.ENGLISH, got / 1_000_000.0); ui.post { if (job === me) step("Downloading… $pct%  ($done of $total MB)", pct / 100f) } }
                }
            }
            if (!me.cancelled && got == r.size) session.fsync(out)
        }
        if (me.cancelled) return null
        return if (got == r.size && sum.digest().joinToString("") { "%02x".format(it) } == r.sha256) null else "The download arrived damaged. Try again in a few minutes."
    }

    companion object {
        private const val ACTION = "com.averythin.world.UPDATE_RESULT"
    }
}
