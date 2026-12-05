package com.swordfish.lemuroid.app.utils.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * In-app update, adapted from TopHalo (88558639/TopHalo) for GBridge.
 *
 * Checks GitHub Releases for a newer APK, downloads it through mirror-accelerated URLs
 * (direct GitHub is the last resort) and hands the file to the system installer.
 * Dependency-free: JSON via org.json, HTTP via HttpURLConnection.
 */
object Updater {
    private const val TAG = "GBridge"

    /** A real APK is far bigger than this; used as a sanity gate when no digest is available. */
    private const val MIN_APK_BYTES = 100_000L
    const val OWNER = "88558639"
    const val REPO = "gbridge"

    /**
     * Released version of GBridge. Keep this in sync with the GitHub Release tag (vX.Y.Z)
     * and with defaultConfig.versionName, which now tracks the GBridge release as well.
     */
    const val APP_VERSION = "1.1.4"

    /**
     * Download mirrors, tried in order. Each entry is a prefix prepended to the raw GitHub
     * URL; an empty entry means a direct GitHub download. Third-party proxies may go stale.
     */
    val MIRRORS = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://ghproxy.net/",
        ""
    )

    data class UpdateInfo(val version: String, val apkUrl: String, val body: String, val sha256: String = "")

    /** Set by [check] on a network / parse failure, so the manual path can report it. */
    @Volatile
    var lastError: String? = null
        private set

    /** Set to true by the UI to abort an in-flight download. */
    @Volatile
    var cancelled = false

    /** Returns the latest release when newer than [APP_VERSION], null otherwise. */
    fun check(): UpdateInfo? {
        val latest = fetchLatest() ?: return null
        val newer = versionKey(latest.version) > versionKey(APP_VERSION)
        Log.i(TAG, "update check: installed=$APP_VERSION latest=${latest.version} newer=$newer")
        return if (newer) latest else null
    }

    private fun fetchLatest(): UpdateInfo? {
        // Direct first, mirror as fallback (same strategy as TopHalo).
        val urls = listOf(
            "https://api.github.com/repos/$OWNER/$REPO/releases/latest",
            "https://gh-proxy.com/https://api.github.com/repos/$OWNER/$REPO/releases/latest",
        )
        for (url in urls) {
            val info = fetchLatestFrom(url)
            if (info != null) return info
            Log.i(TAG, "update check fallback: $url -> $lastError")
        }
        return null
    }

    private fun fetchLatestFrom(url: String): UpdateInfo? {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "GBridge-Updater")
            }
            try {
                if (conn.responseCode != 200) {
                    lastError = "HTTP ${conn.responseCode}"
                    null
                } else {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(text)
                    val tag = json.getString("tag_name").removePrefix("v").removePrefix("V")
                    val body = json.optString("body").orEmpty()
                    val assets = json.getJSONArray("assets")
                    var apkUrl: String? = null
                    var apkSha = ""
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.getString("name").endsWith(".apk")) {
                            apkUrl = a.getString("browser_download_url")
                            // GitHub 对 asset 给出 digest（形如 "sha256:..."），下载后据此验包。
                            apkSha = a.optString("digest").removePrefix("sha256:")
                            break
                        }
                    }
                    lastError = null
                    if (apkUrl != null) UpdateInfo(tag, apkUrl, body, apkSha) else null
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            lastError = e.message
            null
        }
    }

    /** Downloads through the mirror list, reporting 0..100 progress. Returns true on success. */
    fun download(info: UpdateInfo, outFile: File, onProgress: (Int) -> Unit): Boolean {
        cancelled = false
        outFile.parentFile?.mkdirs()
        val haveDigest = info.sha256.isNotEmpty()
        for (mirror in MIRRORS) {
            if (cancelled) return false
            val url = if (mirror.isEmpty()) info.apkUrl else mirror + info.apkUrl
            val source = mirror.ifEmpty { "direct" }
            Log.i(TAG, "update download try: $url")
            if (downloadSingle(url, outFile, onProgress)) {
                if (!haveDigest) {
                    // GitHub 只对较新的 asset 给出 digest。拿不到校验值时不能顺手禁掉镜像
                    // （国内直连 github.com 常不可用），退化成结构校验并明确告警。
                    if (looksLikeApk(outFile)) {
                        Log.w(TAG, "downloaded from $source without a GitHub digest; integrity unverified")
                        return true
                    }
                    Log.w(TAG, "discarding $source: response is not an APK (and no digest to verify)")
                    outFile.delete()
                    if (cancelled) return false
                    continue
                }
                val actual = runCatching { sha256(outFile) }.getOrDefault("")
                if (actual.equals(info.sha256, ignoreCase = true)) return true
                // 镜像投递了篡改/损坏的包：丢弃后换下一个源重试。
                Log.w(TAG, "sha256 mismatch from $source: expected=${info.sha256} actual=$actual")
                outFile.delete()
            }
            if (cancelled) return false
        }
        return false
    }

    /** Cheapest possible "is this really an APK" gate, used only when no digest exists. */
    private fun looksLikeApk(file: File): Boolean =
        file.isFile &&
            file.length() >= MIN_APK_BYTES &&
            runCatching {
                file.inputStream().use { input ->
                    val magic = ByteArray(4)
                    input.read(magic) == 4 &&
                        magic[0] == 0x50.toByte() &&
                        magic[1] == 0x4B.toByte() &&
                        magic[2] == 0x03.toByte() &&
                        magic[3] == 0x04.toByte()
                }
            }.getOrDefault(false)

    private fun downloadSingle(url: String, outFile: File, onProgress: (Int) -> Unit): Boolean {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GBridge-Updater")
            }
            try {
                if (conn.responseCode != 200) {
                    false
                } else {
                    val total = conn.contentLengthLong
                    conn.inputStream.use { input ->
                        outFile.outputStream().use { output ->
                            val buf = ByteArray(8192)
                            var got = 0L
                            var last = -1
                            while (true) {
                                if (cancelled) return false
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                got += n
                                if (total > 0) {
                                    val pct = ((got * 100) / total).toInt()
                                    if (pct != last) {
                                        last = pct
                                        onProgress(pct)
                                    }
                                }
                            }
                        }
                    }
                    true
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Hands the downloaded APK to the system installer via [ApkProvider]. */
    fun install(context: Context) {
        val uri = Uri.parse("content://${context.packageName}.apk/update.apk")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    /** Whether the app may install unknown apps (always true below Android 8). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the "install unknown apps" permission page for this app. */
    fun openInstallPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))
        context.startActivity(intent)
    }

    /** Auto-check is limited to once per half-day: one in the morning, one in the afternoon. */
    fun shouldAutoCheck(context: Context): Boolean {
        val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
        val slot = if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 12) "am" else "pm"
        return prefs.getString("date", "") != today || prefs.getString("slot", "") != slot
    }

    fun markAutoChecked(context: Context) {
        val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
        val slot = if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 12) "am" else "pm"
        prefs.edit().putString("date", today).putString("slot", slot).apply()
    }

    /**
     * Silent launch check: at most once per half-day, never shows any UI. The result stays in
     * [silentUpdate] so the manual "check update" row can surface it without another request.
     */
    fun autoCheck(context: Context) {
        if (!shouldAutoCheck(context)) return
        markAutoChecked(context)
        silentUpdate = check()
        Log.i(TAG, "silent update check: ${silentUpdate?.version ?: "up to date"}")
    }

    /** Result of the last silent check; consumed by the manual path. */
    @Volatile var silentUpdate: UpdateInfo? = null

    /** Deletes the cached APK when it byte-for-byte matches the installed one. */
    fun cleanupInstalledApk(context: Context) {
        val cached = File(context.cacheDir, "apk/update.apk")
        if (!cached.isFile) return
        try {
            val installed = context.packageManager
                .getPackageInfo(context.packageName, 0)
                .applicationInfo?.sourceDir
            if (!installed.isNullOrEmpty() && sha256(File(installed)) == sha256(cached)) {
                cached.delete()
                Log.i(TAG, "cleaned installed apk cache")
            }
        } catch (e: Exception) {
            // leave the cache in place on any failure
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /**
     * Maps a semantic version like "1.0.0" (optionally v-prefixed) to a sortable Long:
     * major * 1_000_000 + minor * 1_000 + patch. Unparseable parts count as 0.
     */
    private fun versionKey(v: String): Long {
        val nums = v.removePrefix("v").removePrefix("V")
            .split(".").map { it.toIntOrNull() ?: 0 }
        val major = nums.getOrNull(0) ?: 0
        val minor = nums.getOrNull(1) ?: 0
        val patch = nums.getOrNull(2) ?: 0
        return major.toLong() * 1_000_000 + minor.toLong() * 1_000 + patch.toLong()
    }
}
