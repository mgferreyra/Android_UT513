package ar.com.sotec.ut513

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.ByteArrayOutputStream

/**
 * Lee el cable UNI-T (WCH CH9325, USB HID) con la API USB host de Android.
 *
 *  - Configura la UART del CH9325 con un HID SET_REPORT (Feature, ID 0): [baud lo, baud hi, 0, 0, 0x03]
 *  - Cada reporte IN de 8 bytes: byte0 = 0xF0 | n, seguido de n bytes útiles (n <= 7)
 *  - Arma tramas cortando en CR LF y entrega solo las de 22 bytes.
 */
class Ut513UsbReader(
    private val usbManager: UsbManager,
    private val device: UsbDevice,
    private val baud: Int = 2400,
    private val onFrame: (ByteArray, Long) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    companion object {
        const val VID = 0x1A86
        const val PID = 0xE008
        fun matches(d: UsbDevice) = d.vendorId == VID && d.productId == PID
    }

    @Volatile private var running = false
    private var thread: Thread? = null
    private var connection: UsbDeviceConnection? = null
    private var intf: UsbInterface? = null

    fun start(): Boolean {
        val conn = usbManager.openDevice(device) ?: run { onStatus("No se pudo abrir el USB"); return false }
        val i = device.getInterface(0)
        if (!conn.claimInterface(i, true)) {
            conn.close(); onStatus("No se pudo tomar la interfaz HID"); return false
        }
        var epIn: UsbEndpoint? = null
        for (k in 0 until i.endpointCount) {
            val ep = i.getEndpoint(k)
            if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
        }
        if (epIn == null) { conn.close(); onStatus("Sin endpoint IN"); return false }

        val report = byteArrayOf((baud and 0xFF).toByte(), ((baud shr 8) and 0xFF).toByte(), 0, 0, 0x03)
        // bmRequestType 0x21 (class, interface, host->device), SET_REPORT 0x09, wValue 0x0300 (Feature, ID 0)
        val r = conn.controlTransfer(0x21, 0x09, 0x0300, i.id, report, report.size, 1000)
        if (r < 0) onStatus("Aviso: no se confirmó la velocidad (${baud} bps)")

        connection = conn; intf = i; running = true
        val ep = epIn
        thread = Thread({ loop(conn, ep) }, "ut513-usb").apply { isDaemon = true; start() }
        onStatus("Conectado al UT513A · $baud bps")
        return true
    }

    private fun loop(conn: UsbDeviceConnection, ep: UsbEndpoint) {
        val buf = ByteArray(maxOf(8, ep.maxPacketSize))
        val acc = ByteArrayOutputStream()
        var prev = -1
        while (running) {
            val n = conn.bulkTransfer(ep, buf, buf.size, 500)   // funciona también con endpoints interrupt
            if (n <= 0) continue
            val count = minOf(buf[0].toInt() and 0x0F, 7, n - 1)
            for (k in 1..count) {
                val b = buf[k].toInt() and 0xFF
                acc.write(b)
                if (prev == 0x0D && b == 0x0A) {
                    val frame = acc.toByteArray()
                    acc.reset()
                    if (frame.size == Ut513Protocol.FRAME_LEN) onFrame(frame, System.currentTimeMillis())
                }
                prev = b
                if (acc.size() > 64) acc.reset()  // basura sin CR LF
            }
        }
    }

    fun stop() {
        running = false
        thread?.join(800)
        try { intf?.let { connection?.releaseInterface(it) } } catch (_: Exception) {}
        connection?.close()
        connection = null
        onStatus("Desconectado")
    }
}
