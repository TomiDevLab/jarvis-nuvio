package com.nuvio.tv.jarvis.features

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.KeyEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread

/** Jarvis Nuvio extra features: prefs, phone-as-remote (LAN), diagnostics. */
object JarvisPrefs {
    private const val PREFS = "jarvis_features"
    fun get(context: Context, key: String, default: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, default)
    fun set(context: Context, key: String, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply()
    }
    const val KIDS_MODE = "kids_mode"
    const val LARGE_TEXT = "large_text"
    const val REMOTE = "phone_remote"
    const val NOTIFICATIONS = "notifications"
}

object JarvisRemoteServer {
    @Volatile var activityRef: WeakReference<Activity>? = null
    @Volatile private var running = false
    @Volatile var pairingCode: String = ""
        private set
    const val PORT = 8765

    fun localIp(): String = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }?.hostAddress ?: "?"
    } catch (_: Exception) { "?" }

    fun start(context: Context) {
        if (running) return
        val prefs = context.getSharedPreferences("jarvis_features", Context.MODE_PRIVATE)
        pairingCode = prefs.getString("remote_code", null) ?: (1000..9999).random().toString().also {
            prefs.edit().putString("remote_code", it).apply()
        }
        running = true
        thread(isDaemon = true, name = "jarvis-remote") {
            try {
                ServerSocket(PORT).use { server ->
                    while (running) {
                        server.accept().use { socket ->
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            val line = reader.readLine().orEmpty()
                            val path = line.split(" ").getOrNull(1).orEmpty()
                            if (path.startsWith("/key")) {
                                val params = path.substringAfter("?", "").split("&")
                                    .mapNotNull { it.split("=").takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
                                if (params["code"] == pairingCode) {
                                    val key = when (params["k"]) {
                                        "UP" -> KeyEvent.KEYCODE_DPAD_UP
                                        "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
                                        "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
                                        "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
                                        "OK" -> KeyEvent.KEYCODE_DPAD_CENTER
                                        "BACK" -> KeyEvent.KEYCODE_BACK
                                        "PLAY" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                                        "VOLUP" -> KeyEvent.KEYCODE_VOLUME_UP
                                        "VOLDOWN" -> KeyEvent.KEYCODE_VOLUME_DOWN
                                        else -> null
                                    }
                                    val activity = activityRef?.get()
                                    if (key != null && activity != null) {
                                        activity.runOnUiThread {
                                            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                                            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                                        }
                                    }
                                }
                            }
                            val body = HTML
                            val out = socket.getOutputStream()
                            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n".toByteArray())
                            out.write(body.toByteArray())
                            out.flush()
                        }
                    }
                }
            } catch (_: Exception) {
                running = false
            }
        }
    }

    private val HTML = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Jarvis Remote</title><style>body{font-family:sans-serif;background:#0b1620;color:#fff;text-align:center}
        button{font-size:22px;padding:18px 26px;margin:6px;border-radius:14px;border:0;background:#0e3a4a;color:#fff}
        input{font-size:22px;padding:12px;border-radius:10px;text-align:center}</style></head><body>
        <h2>Jarvis Remote</h2><input id="code" placeholder="Code" inputmode="numeric"><br>
        <button onclick="k('UP')">▲</button><br>
        <button onclick="k('LEFT')">◀</button><button onclick="k('OK')">OK</button><button onclick="k('RIGHT')">▶</button><br>
        <button onclick="k('DOWN')">▼</button><br>
        <button onclick="k('BACK')">Back</button><button onclick="k('PLAY')">Play/Pause</button><br>
        <button onclick="k('VOLDOWN')">Vol −</button><button onclick="k('VOLUP')">Vol +</button>
        <script>function k(x){fetch('/key?code='+document.getElementById('code').value+'&k='+x)}</script>
        </body></html>
    """.trimIndent()
}

object JarvisDiagnostics {
    /** Rough download speed test (Mbps) against Cloudflare speed endpoint. */
    fun speedTestMbps(): Double {
        val bytes = 5_000_000
        val start = System.nanoTime()
        val conn = URL("https://speed.cloudflare.com/__down?bytes=$bytes").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
        var read = 0L
        conn.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                read += n
            }
        }
        val seconds = (System.nanoTime() - start) / 1e9
        return if (seconds > 0) read * 8 / seconds / 1_000_000 else 0.0
    }

    fun deviceInfo(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
            "ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"
}
