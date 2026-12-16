package ar.com.sotec.ut513

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    companion object {
        private const val ACTION_USB_PERMISSION = "ar.com.sotec.ut513.USB_PERMISSION"
        private const val PREFS = "ut513"
    }

    private lateinit var usbManager: UsbManager
    private var reader: Ut513UsbReader? = null
    private lateinit var uploader: OdooUploader

    private lateinit var tvValue: TextView
    private lateinit var tvSub: TextView
    private lateinit var tvUsb: TextView
    private lateinit var tvOdoo: TextView
    private lateinit var etUrl: EditText
    private lateinit var etToken: EditText
    private var frames = 0L

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val dev = intent.usbDevice()
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && dev != null) open(dev)
                    else setUsb("Permiso USB denegado")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (intent.usbDevice()?.let { Ut513UsbReader.matches(it) } == true) closeReader()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        buildUi()

        uploader = OdooUploader(
            baseUrl = { prefs.getString("url", "") ?: "" },
            token = { prefs.getString("token", "") ?: "" },
            onResult = { ok, msg, pending, sent ->
                runOnUiThread {
                    tvOdoo.text = "$msg · enviadas $sent · en cola $pending"
                    tvOdoo.setTextColor(if (ok) Color.parseColor("#3FB950") else Color.parseColor("#F85149"))
                }
            },
        )
        uploader.start()

        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(usbReceiver, filter)

        connectUsb()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) connectUsb()
    }

    override fun onDestroy() {
        closeReader()
        uploader.stop()
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }

    // ---------------- USB ----------------

    private fun connectUsb() {
        if (reader != null) return
        val dev = usbManager.deviceList.values.firstOrNull { Ut513UsbReader.matches(it) }
        if (dev == null) { setUsb("Conectá el cable del UT513A (OTG)"); return }
        if (usbManager.hasPermission(dev)) { open(dev); return }
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION).setPackage(packageName), flags)
        usbManager.requestPermission(dev, pi)
        setUsb("Esperando permiso USB…")
    }

    private fun open(dev: UsbDevice) {
        if (reader != null) return
        val r = Ut513UsbReader(usbManager, dev,
            onFrame = { frame, t -> onFrame(frame, t) },
            onStatus = { s -> runOnUiThread { setUsb(s) } })
        if (r.start()) reader = r
    }

    private fun closeReader() {
        reader?.stop()
        reader = null
        runOnUiThread { tvValue.text = "— — —"; tvSub.text = "" }
    }

    private fun onFrame(frame: ByteArray, t: Long) {
        uploader.offer(frame, t)
        frames++
        val r = Ut513Protocol.parse(frame) ?: return
        runOnUiThread {
            tvValue.text = if (r.display.isEmpty()) "— — —" else "${r.display} ${r.unit ?: ""}".trim()
            tvValue.setTextColor(if (r.measuring) Color.parseColor("#F5A524") else Color.WHITE)
            val st = when { r.measuring -> "⚡ MIDIENDO"; r.testing -> "Resultado retenido"; else -> "Reposo" }
            tvSub.text = "${r.testVoltage ?: "?"} V   ·   ⏱ ${r.timer ?: "--"}   ·   $st"
            tvUsb.text = "USB OK · tramas $frames"
        }
    }

    // ---------------- UI ----------------

    private fun setUsb(s: String) { tvUsb.text = s }

    private fun buildUi() {
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt() }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(Color.parseColor("#0F1418"))
        }
        fun label(size: Float, color: String = "#E6EDF3", bold: Boolean = false) = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(Color.parseColor(color))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(label(16f, "#8B9AA7").apply { text = "SOTEC · UNI-T UT513A" })
        tvValue = label(64f, bold = true).apply {
            typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER; text = "— — —"
            setPadding(0, dp(24), 0, dp(8))
        }
        root.addView(tvValue)
        tvSub = label(20f).apply { gravity = Gravity.CENTER }
        root.addView(tvSub)
        tvUsb = label(14f, "#8B9AA7").apply { setPadding(0, dp(24), 0, 0) }
        root.addView(tvUsb)
        tvOdoo = label(14f, "#8B9AA7").apply { text = "Odoo: sin configurar" }
        root.addView(tvOdoo)

        root.addView(label(14f, "#8B9AA7").apply { text = "URL de Odoo"; setPadding(0, dp(28), 0, 0) })
        etUrl = EditText(this).apply {
            setText(prefs.getString("url", "https://"))
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setTextColor(Color.WHITE)
        }
        root.addView(etUrl)
        root.addView(label(14f, "#8B9AA7").apply { text = "Token del megóhmetro (Odoo › Megóhmetro › Configuración)" })
        etToken = EditText(this).apply {
            setText(prefs.getString("token", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE)
        }
        root.addView(etToken)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "Guardar y probar"
            setOnClickListener { saveAndPing() }
        })
        row.addView(Button(this).apply {
            text = "Reconectar USB"
            setOnClickListener { closeReader(); connectUsb() }
        })
        root.addView(row)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun saveAndPing() {
        prefs.edit()
            .putString("url", etUrl.text.toString().trim())
            .putString("token", etToken.text.toString().trim())
            .apply()
        tvOdoo.text = "Probando conexión…"
        Thread {
            val msg = try { "Conectado a Odoo · equipo ${uploader.ping()}" } catch (e: Exception) { "Error: ${e.message}" }
            runOnUiThread { tvOdoo.text = msg }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun Intent.usbDevice(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        else getParcelableExtra(UsbManager.EXTRA_DEVICE)
}
