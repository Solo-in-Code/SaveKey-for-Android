// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.soloincode.savekey.core.UrlMatcher
import io.github.soloincode.savekey.core.WebsiteIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Downloads a website's logo, as the iPhone app does. Only the site's address is used (never the
 * rest of the entry's URL), always over HTTPS, without cookies, and with time and size limits.
 */
object WebsiteIconFetcher {
    class Icon(val png: ByteArray, val fullBleed: Boolean)

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    private const val TIMEOUT_MS = 8_000
    private const val TOTAL_MS = 20_000L

    /** Blocks (call off the main thread). Tries the host, then its registrable domain. */
    fun fetch(host: String): Icon? {
        val deadline = SystemClock.elapsedRealtime() + TOTAL_MS
        fetchIcon(host, deadline)?.let { return it }
        val base = UrlMatcher.baseDomain(host)
        return if (base != host) fetchIcon(base, deadline) else null
    }

    private fun fetchIcon(host: String, deadline: Long): Icon? {
        val candidates = mutableListOf<String>()
        fetchPage("https://$host/")?.let { (html, url) -> candidates += WebsiteIcon.iconCandidates(html, url) }
        for (path in listOf("/apple-touch-icon.png", "/favicon.ico")) {
            val url = "https://$host$path"
            if (url !in candidates) candidates += url
        }
        var best: Bitmap? = null
        for (url in candidates.take(6)) {
            if (SystemClock.elapsedRealtime() > deadline) break
            val image = fetchImage(url) ?: continue
            if (image.width > (best?.width ?: 0)) best = image
            if (image.width >= 120) break
        }
        return best?.takeIf { it.width >= 16 }?.let(::normalize)
    }

    /** An HTTPS connection without cookies or caches; redirects only to other HTTPS addresses. */
    private fun open(url: String): HttpsURLConnection? = try {
        (URL(url).openConnection() as? HttpsURLConnection)?.apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept-Language", "en")
        }
    } catch (_: Exception) {
        null
    }

    /** Reads the page only up to the end of its <head> (where icons are declared), at most 300 KB. */
    private fun fetchPage(url: String): Pair<String, String>? {
        val connection = open(url) ?: return null
        return try {
            if (connection.responseCode !in 200..299) return null
            val data = connection.inputStream.use { readUpTo(it, 300_000) { bytes, size -> headEnded(bytes, size) } }
            String(data, Charsets.UTF_8) to connection.url.toString()
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun headEnded(bytes: ByteArray, size: Int): Boolean {
        val from = maxOf(0, size - 4096)
        return String(bytes, from, size - from, Charsets.ISO_8859_1).contains("</head>", ignoreCase = true)
    }

    private fun fetchImage(url: String): Bitmap? {
        val connection = open(url) ?: return null
        return try {
            if (connection.responseCode !in 200..299) return null
            if (connection.contentLengthLong >= 3_000_000) return null
            val data = connection.inputStream.use { readUpTo(it, 3_000_000) { _, _ -> false } }
            if (data.size >= 3_000_000) return null
            decode(data)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Reads at most [limit] bytes, stopping early when [done] says so (checked every 2 KB). */
    private fun readUpTo(input: InputStream, limit: Int, done: (ByteArray, Int) -> Boolean): ByteArray {
        var data = ByteArray(64 * 1024)
        var size = 0
        while (size < limit) {
            if (size == data.size) data = data.copyOf(minOf(data.size * 2, limit))
            val n = input.read(data, size, minOf(2048, data.size - size))
            if (n < 0) break
            size += n
            if (done(data, size)) break
        }
        return data.copyOf(size)
    }

    /** PNG, JPEG, GIF, WebP, ICO…; very large pictures are decoded at a smaller size. */
    private fun decode(data: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
        return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Scales the logo into a 128×128 PNG and checks whether it fills the square. */
    private fun normalize(image: Bitmap): Icon? {
        val side = 128
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val scale = minOf(side.toFloat() / image.width, side.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val rect = RectF((side - w) / 2, (side - h) / 2, (side + w) / 2, (side + h) / 2)
        Canvas(output).drawBitmap(image, null, rect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val near = 4
        val far = side - 5
        val fullBleed = image.width >= 57 &&
            listOf(near to near, far to near, near to far, far to far).all { (x, y) -> (output.getPixel(x, y) ushr 24) > 200 }
        val png = ByteArrayOutputStream()
        if (!output.compress(Bitmap.CompressFormat.PNG, 100, png)) return null
        return Icon(png.toByteArray(), fullBleed)
    }
}

/**
 * Website logos kept on this phone (never in the database), with Settings › Show website icons.
 * A site whose logo couldn't be found is tried again after 3 days.
 */
object WebsiteIcons {
    class Cached(val image: ImageBitmap, val fullBleed: Boolean)

    /** The logos shown so far, by host. */
    val icons = mutableStateMapOf<String, Cached>()

    private val pending = HashSet<String>()
    private var failures: MutableMap<String, Long>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // A few at a time, so a long list doesn't open dozens of connections at once.
    private val downloads = Semaphore(4)
    private const val RETRY_AFTER_MS = 3L * 24 * 3600 * 1000

    private fun directory(context: Context) = File(context.noBackupFilesDir, "website-icons").apply { mkdirs() }

    private fun file(context: Context, host: String, fullBleed: Boolean) =
        File(directory(context), if (fullBleed) "$host.full.png" else "$host.png")

    /** Shows the kept logo for [host], or downloads it in the background. Safe to call repeatedly. */
    fun request(context: Context, host: String) {
        if (icons.containsKey(host) || !pending.add(host)) return
        val app = context.applicationContext
        scope.launch {
            try {
                val kept = withContext(Dispatchers.IO) { load(app, host) }
                if (kept != null) {
                    icons[host] = kept
                    return@launch
                }
                if (!AppSettings.showWebsiteIcons) return@launch
                val failed = withContext(Dispatchers.IO) { failures(app)[host] }
                if (failed != null && System.currentTimeMillis() - failed < RETRY_AFTER_MS) return@launch
                val icon = downloads.withPermit { withContext(Dispatchers.IO) { WebsiteIconFetcher.fetch(host) } }
                val image = icon?.let { BitmapFactory.decodeByteArray(it.png, 0, it.png.size)?.asImageBitmap() }
                if (icon != null && image != null) {
                    withContext(Dispatchers.IO) { runCatching { file(app, host, icon.fullBleed).writeBytes(icon.png) } }
                    icons[host] = Cached(image, icon.fullBleed)
                } else {
                    withContext(Dispatchers.IO) {
                        failures(app)[host] = System.currentTimeMillis()
                        saveFailures(app)
                    }
                }
            } finally {
                pending.remove(host)
            }
        }
    }

    private fun load(context: Context, host: String): Cached? {
        for (fullBleed in listOf(true, false)) {
            val f = file(context, host, fullBleed)
            if (!f.exists()) continue
            val image = BitmapFactory.decodeFile(f.path) ?: continue
            return Cached(image.asImageBitmap(), fullBleed)
        }
        return null
    }

    /** Settings › Delete downloaded icons. */
    fun clear(context: Context) {
        icons.clear()
        pending.clear()
        failures = mutableMapOf()
        directory(context).deleteRecursively()
    }

    @Synchronized
    private fun failures(context: Context): MutableMap<String, Long> {
        failures?.let { return it }
        val loaded = mutableMapOf<String, Long>()
        try {
            val json = JSONObject(File(directory(context), "failures.json").readText())
            for (key in json.keys()) loaded[key] = json.getLong(key)
        } catch (_: Exception) {
        }
        failures = loaded
        return loaded
    }

    @Synchronized
    private fun saveFailures(context: Context) {
        val json = JSONObject()
        failures?.forEach { (host, time) -> json.put(host, time) }
        runCatching { File(directory(context), "failures.json").writeText(json.toString()) }
    }
}
