package com.drnoob.datamonitor.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight in-app GitHub Releases updater & APK installer.
 * - Checks Star-Dust-0/OneDataMonitor latest release using ETag (304 = zero wasted bandwidth).
 * - Downloads APK directly into cache/updates/, verifies file size and SHA-256 digest.
 * - Launches the Android system package installer via FileProvider.
 * - Uses shared background-priority AppExecutors.io() pool (zero raw daemon thread spawning).
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val PREFS = "onedatamonitor_update_prefs"
    private const val K_AUTO = "auto_check"
    private const val K_DAY = "last_check_day"
    private const val K_ETAG = "etag"
    private const val K_LATEST = "latest_version"
    private const val K_NOTES = "latest_notes"
    private const val K_URL = "latest_url"
    private const val K_SIZE = "latest_size"
    private const val K_SHA = "latest_sha256"

    private const val API = "https://api.github.com/repos/Star-Dust-0/OneDataMonitor/releases/latest"
    const val RELEASES_PAGE = "https://github.com/Star-Dust-0/OneDataMonitor/releases/latest"

    private val APK_NAME_REGEX = Regex("^OneDataMonitor-v(.+)\\.apk$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val SEMVER_REGEX = Regex("([0-9]+(?:\\.[0-9]+)+)")

    data class ReleaseAsset(
        val version: String,
        val notes: String,
        val url: String,
        val size: Long,
        val sha256: String?
    )

    sealed class CheckState {
        object Idle : CheckState()
        object Checking : CheckState()
        object UpToDate : CheckState()
        object Failed : CheckState()
        data class Available(val asset: ReleaseAsset) : CheckState()
    }

    sealed class DownloadState {
        object Idle : DownloadState()
        data class Downloading(val percent: Int, val done: Long, val total: Long) : DownloadState()
        data class Ready(val version: String) : DownloadState()
        object Failed : DownloadState()
    }

    interface Listener {
        fun onUpdateStateChanged()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<Listener>()

    @Volatile var checkState: CheckState = CheckState.Idle
        private set
    @Volatile var downloadState: DownloadState = DownloadState.Idle
        private set
    @Volatile var latestAsset: ReleaseAsset? = null
        private set

    @Volatile private var checkInFlight = false
    @Volatile private var downloadInFlight = false
    @Volatile private var downloadCancelled = false
    @Volatile private var activeConnection: HttpURLConnection? = null

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun updatesDir(c: Context) = File(c.applicationContext.cacheDir, "updates").apply { mkdirs() }
    fun apkFileFor(c: Context, version: String) = File(updatesDir(c), "OneDataMonitor-v$version.apk")

    fun addListener(l: Listener) {
        synchronized(listeners) { listeners.add(l) }
    }

    fun removeListener(l: Listener) {
        synchronized(listeners) { listeners.remove(l) }
    }

    private fun notifyListeners() {
        mainHandler.post {
            val copy = synchronized(listeners) { listeners.toList() }
            copy.forEach { it.onUpdateStateChanged() }
        }
    }

    @JvmStatic
    fun isAutoCheckEnabled(c: Context): Boolean = sp(c).getBoolean(K_AUTO, true)

    @JvmStatic
    fun setAutoCheckEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(K_AUTO, enabled).apply()
    }

    @JvmStatic
    fun currentVersion(c: Context): String = try {
        val raw = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "1.0"
        raw.trim().removePrefix("v").removePrefix("V")
    } catch (_: Throwable) {
        "1.0"
    }

    @JvmStatic
    fun init(c: Context) {
        val app = c.applicationContext
        AppExecutors.io().execute {
            try {
                val cur = currentVersion(app)
                updatesDir(app).listFiles()?.forEach { f ->
                    val v = APK_NAME_REGEX.find(f.name)?.groupValues?.get(1)
                    if (v == null || !isNewer(v, cur)) {
                        f.delete()
                    }
                }
                val p = sp(app)
                val known = p.getString(K_LATEST, null)
                val stored = if (known != null) storedAsset(p, known) else null
                if (stored != null && isNewer(stored.version, cur) && isSafeGithubUrl(stored.url)) {
                    latestAsset = stored
                    checkState = CheckState.Available(stored)
                    if (apkFileFor(app, stored.version).exists() && downloadState !is DownloadState.Downloading) {
                        downloadState = DownloadState.Ready(stored.version)
                    }
                    notifyListeners()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "init failed", t)
            }
        }
    }

    private fun storedAsset(p: android.content.SharedPreferences, version: String): ReleaseAsset? {
        val url = p.getString(K_URL, null) ?: return null
        return ReleaseAsset(
            version = version,
            notes = p.getString(K_NOTES, "") ?: "",
            url = url,
            size = p.getLong(K_SIZE, 0L),
            sha256 = p.getString(K_SHA, null)
        )
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    @JvmStatic
    fun autoCheck(c: Context) {
        if (!isAutoCheckEnabled(c)) return
        if (sp(c).getString(K_DAY, "") == today()) return
        checkNow(c)
    }

    @JvmStatic
    fun checkNow(c: Context) {
        if (checkInFlight) return
        checkInFlight = true
        checkState = CheckState.Checking
        notifyListeners()
        val app = c.applicationContext

        AppExecutors.io().execute {
            var next: CheckState = CheckState.Failed
            try {
                val p = sp(app)
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "OneDataMonitor")
                p.getString(K_ETAG, null)?.let { conn.setRequestProperty("If-None-Match", it) }

                val code = conn.responseCode
                if (code == 304) {
                    val known = p.getString(K_LATEST, null)
                    val stored = if (known != null) storedAsset(p, known) else null
                    if (stored != null && isNewer(stored.version, currentVersion(app)) && isSafeGithubUrl(stored.url)) {
                        latestAsset = stored
                        next = CheckState.Available(stored)
                    } else {
                        next = CheckState.UpToDate
                    }
                } else if (code == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val found = parseRelease(JSONObject(body))
                    if (found != null) {
                        p.edit()
                            .putString(K_LATEST, found.version)
                            .putString(K_NOTES, found.notes)
                            .putString(K_ETAG, conn.getHeaderField("ETag"))
                            .putString(K_URL, found.url)
                            .putLong(K_SIZE, found.size)
                            .putString(K_SHA, found.sha256)
                            .apply()
                        latestAsset = found
                        next = if (isNewer(found.version, currentVersion(app))) {
                            if (apkFileFor(app, found.version).exists() && downloadState !is DownloadState.Downloading) {
                                downloadState = DownloadState.Ready(found.version)
                            }
                            CheckState.Available(found)
                        } else {
                            CheckState.UpToDate
                        }
                    }
                }
                conn.disconnect()
                if (next !is CheckState.Failed) {
                    p.edit().putString(K_DAY, today()).apply()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "update check failed", t)
            }
            checkState = next
            checkInFlight = false
            notifyListeners()
        }
    }

    fun startDownloadOrInstall(c: Context) {
        val app = c.applicationContext
        val asset = latestAsset
        val ds = downloadState

        if (ds is DownloadState.Ready && asset != null) {
            val file = apkFileFor(app, asset.version)
            if (file.exists()) {
                installApk(app, file)
                return
            }
        }
        if (asset == null || downloadInFlight) {
            if (asset == null) {
                downloadState = DownloadState.Failed
                notifyListeners()
            }
            return
        }

        downloadInFlight = true
        downloadCancelled = false
        downloadState = DownloadState.Downloading(0, 0L, asset.size)
        notifyListeners()

        AppExecutors.io().execute {
            val part = File(updatesDir(app), "OneDataMonitor-v${asset.version}.apk.part")
            val out = apkFileFor(app, asset.version)
            try {
                if (!isSafeGithubUrl(asset.url)) {
                    throw SecurityException("Untrusted download URL")
                }
                val conn = URL(asset.url).openConnection() as HttpURLConnection
                activeConnection = conn
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", "OneDataMonitor")
                if (conn.responseCode != 200) {
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }
                val total = if (asset.size > 0L) asset.size else conn.contentLengthLong
                val md = MessageDigest.getInstance("SHA-256")
                var done = 0L
                var lastPct = -1

                conn.inputStream.use { ins ->
                    part.outputStream().use { os ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            if (downloadCancelled) throw InterruptedException("cancelled")
                            val n = ins.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            md.update(buf, 0, n)
                            done += n
                            val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
                            if (pct != lastPct) {
                                lastPct = pct
                                downloadState = DownloadState.Downloading(pct, done, total)
                                notifyListeners()
                            }
                        }
                    }
                }
                conn.disconnect()

                if (asset.size > 0L && done != asset.size) {
                    throw IllegalStateException("Size mismatch: $done != ${asset.size}")
                }
                val computedSha = md.digest().joinToString("") { "%02x".format(it) }
                if (asset.sha256 != null && computedSha != asset.sha256) {
                    throw IllegalStateException("SHA-256 mismatch")
                }
                if (out.exists()) out.delete()
                if (!part.renameTo(out)) {
                    throw IllegalStateException("Could not finalize downloaded APK")
                }

                downloadState = DownloadState.Ready(asset.version)
                notifyListeners()
                mainHandler.post { installApk(app, out) }
            } catch (_: InterruptedException) {
                part.delete()
                downloadState = DownloadState.Idle
                notifyListeners()
            } catch (t: Throwable) {
                part.delete()
                Log.w(TAG, "download failed", t)
                downloadState = if (downloadCancelled) DownloadState.Idle else DownloadState.Failed
                notifyListeners()
            } finally {
                activeConnection = null
                downloadInFlight = false
            }
        }
    }

    fun cancelDownload() {
        downloadCancelled = true
        downloadState = DownloadState.Idle
        notifyListeners()
        val conn = activeConnection
        if (conn != null) {
            AppExecutors.io().execute {
                try { conn.disconnect() } catch (_: Throwable) {}
            }
        }
    }

    fun installApk(context: Context, apk: File) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(settingsIntent)
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.provider", apk)
        val installIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(installIntent)
    }

    private fun parseRelease(release: JSONObject): ReleaseAsset? {
        val tag = release.optString("tag_name").trim().removePrefix("v").removePrefix("V")
        val notes = release.optString("body", "").trim()
        val assets = release.optJSONArray("assets") ?: return null

        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = a.optString("browser_download_url")
            if (!isSafeGithubUrl(url)) continue
            val sha = a.optString("digest")
                .removePrefix("sha256:")
                .lowercase(Locale.ROOT)
                .takeIf { SHA256_REGEX.matches(it) }
            val version = tag.ifEmpty {
                SEMVER_REGEX.find(name)?.groupValues?.get(1) ?: return null
            }
            return ReleaseAsset(version, notes, url, a.optLong("size", 0L), sha)
        }
        return null
    }

    private fun isSafeGithubUrl(u: String): Boolean = try {
        val parsed = URL(u)
        parsed.protocol == "https" && (
            (parsed.host == "github.com" && parsed.path.startsWith("/Star-Dust-0/OneDataMonitor/releases/download/")) ||
            parsed.host == "objects.githubusercontent.com" ||
            parsed.host.endsWith(".githubusercontent.com")
        )
    } catch (_: Throwable) {
        false
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.removePrefix("v").removePrefix("V").split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.removePrefix("v").removePrefix("V").split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
