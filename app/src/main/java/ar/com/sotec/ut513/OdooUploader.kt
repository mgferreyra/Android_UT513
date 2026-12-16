package ar.com.sotec.ut513

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingDeque

/**
 * Cola de tramas -> POST /sotec_ut513/api/frames en lotes, cada ~1 s.
 * Si no hay red, las tramas quedan en cola (hasta MAX_QUEUE) y se reenvían en orden.
 * En reposo el equipo repite la misma trama: se mandan solo los cambios + 1 cada 5 s (keep-alive).
 */
class OdooUploader(
    private val baseUrl: () -> String,
    private val token: () -> String,
    private val onResult: (ok: Boolean, msg: String, pending: Int, sent: Long) -> Unit,
) {
    companion object {
        const val MAX_QUEUE = 20000
        const val BATCH = 200
        val APP_INFO = "SOTEC UT513A ${BuildConfigCompat.VERSION} / Android ${Build.VERSION.RELEASE}"
    }

    private data class Item(val t: Long, val hex: String)

    private val queue = LinkedBlockingDeque<Item>()
    @Volatile private var running = false
    private var thread: Thread? = null
    private var sent = 0L
    private var lastHex = ""
    private var lastQueuedAt = 0L

    fun offer(frame: ByteArray, t: Long) {
        val hex = Ut513Protocol.toHex(frame)
        if (hex == lastHex && t - lastQueuedAt < 5000) return
        lastHex = hex; lastQueuedAt = t
        if (queue.size >= MAX_QUEUE) queue.pollFirst()
        queue.offerLast(Item(t, hex))
    }

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "ut513-upload").apply { isDaemon = true; start() }
    }

    fun stop() { running = false; thread?.interrupt() }

    private fun loop() {
        var backoff = 1000L
        while (running) {
            try { Thread.sleep(if (queue.isEmpty()) 1000 else 200) } catch (_: InterruptedException) { }
            if (queue.isEmpty() || baseUrl().isBlank() || token().isBlank()) continue
            val batch = ArrayList<Item>()
            while (batch.size < BATCH) batch.add(queue.pollFirst() ?: break)
            try {
                val res = post("/sotec_ut513/api/frames", JSONObject()
                    .put("app", APP_INFO)
                    .put("frames", JSONArray().apply {
                        batch.forEach { put(JSONObject().put("t", it.t).put("hex", it.hex)) }
                    }))
                sent += batch.size
                backoff = 1000L
                val test = res.optString("test").takeIf { it.isNotBlank() && it != "false" }
                onResult(true, if (test != null) "Odoo OK · $test" else "Odoo OK", queue.size, sent)
            } catch (e: Exception) {
                batch.asReversed().forEach { queue.offerFirst(it) }   // reintenta en orden
                onResult(false, "Sin envío: ${e.message}", queue.size, sent)
                try { Thread.sleep(backoff) } catch (_: InterruptedException) { }
                backoff = minOf(backoff * 2, 30000L)
            }
        }
    }

    fun ping(): String = post("/sotec_ut513/api/ping", null).optString("device", "?")

    private fun post(path: String, body: JSONObject?): JSONObject {
        val url = URL(baseUrl().trimEnd('/') + path)
        val c = url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 15000
            c.setRequestProperty("X-UT513-Token", token())
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            } else {
                c.requestMethod = "GET"
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            val json = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw RuntimeException("HTTP $code ${json.optString("error", text.take(80))}")
            }
            return json
        } finally {
            c.disconnect()
        }
    }
}

/** Versión de la app sin depender de BuildConfig (deshabilitado por defecto en AGP 8). */
object BuildConfigCompat { const val VERSION = "1.0.0" }
