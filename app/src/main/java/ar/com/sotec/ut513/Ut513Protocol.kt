package ar.com.sotec.ut513

/**
 * Decodificador de tramas del UNI-T UT513A. Espejo de sotec_ut513/lib/protocol.py
 * (la fuente de verdad es el de Odoo; la app decodifica solo para mostrar en pantalla).
 * Kotlin puro: se prueba en la JVM sin Android.
 */
object Ut513Protocol {
    const val FRAME_LEN = 22

    private val SEG = mapOf(
        0x7D to "0", 0x60 to "1", 0x3E to "2", 0x7A to "3", 0x63 to "4",
        0x5B to "5", 0x5F to "6", 0x70 to "7", 0x7F to "8", 0x7B to "9",
        0x00 to "", 0x02 to "-", 0x0D to "L",
    )

    data class Reading(
        val display: String,
        val unit: String?,
        val valueOhm: Double?,
        val overRange: Boolean,
        val testVoltage: Int?,
        val timer: String?,
        val elapsedS: Int?,
        val testing: Boolean,
        val held: Boolean,
    ) {
        val measuring get() = testing && !held
    }

    private fun u(b: Byte) = b.toInt() and 0xFF
    private fun swap(b: Int) = ((b shl 4) or (b shr 4)) and 0xFF
    private fun digit(code: Int, extra: Map<Int, String> = emptyMap()) =
        extra[code and 0x7F] ?: SEG[code and 0x7F]

    fun isValid(f: ByteArray) = f.size == FRAME_LEN && u(f[20]) == 0x0D && u(f[21]) == 0x0A

    fun parse(f: ByteArray): Reading? {
        if (!isValid(f)) return null
        val p = IntArray(20) { u(f[it]) }

        // Valor principal: bytes 9..13, nibbles invertidos
        val sb = StringBuilder()
        for (i in 9..13) {
            val b = swap(p[i])
            sb.append(digit(b) ?: "?")
            if (b and 0x80 != 0) sb.append('.')
        }
        var display = sb.toString().trimEnd('.')
        if (display.startsWith("0L") || display.startsWith("0.L")) display = "OL"
        val overRange = display == "OL"

        val unit = when {
            p[14] and 0x80 != 0 -> "GΩ"
            p[14] and 0x40 != 0 -> "MΩ"
            else -> null
        }
        val factor = when (unit) { "GΩ" -> 1e9; "MΩ" -> 1e6; else -> null }
        val value = if (overRange || display.isEmpty() || display.contains('?')) null else display.toDoubleOrNull()

        // Cronómetro: bytes 8,7,6 : 5,4
        val td = listOf(8, 7, 6, 5, 4).map { digit(p[it]) }
        var timer: String? = null
        var elapsed: Int? = null
        if (td.all { it != null }) {
            val d = td.map { if (it!!.isEmpty()) "0" else it }
            timer = d.subList(0, 3).joinToString("") + ":" + d.subList(3, 5).joinToString("")
            val m = d.subList(0, 3).joinToString("").toIntOrNull()
            val s = d.subList(3, 5).joinToString("").toIntOrNull()
            if (m != null && s != null) elapsed = m * 60 + s
        }

        // Tensión de prueba: bytes 14..18, dígitos cruzando nibbles
        val lead = digit(((p[14] and 0x0F) shl 4) or (p[15] shr 4), mapOf(0x05 to "1"))
        val vd = listOf(15 to 16, 16 to 17, 17 to 18).map { (a, b) -> digit(((p[a] and 0x0F) shl 4) or (p[b] shr 4)) }
        val voltage = if (lead != null && vd.all { it != null })
            (lead + vd.joinToString("")).trim().ifEmpty { "0" }.toIntOrNull() else null

        return Reading(
            display = display,
            unit = unit,
            valueOhm = if (value != null && factor != null) value * factor else null,
            overRange = overRange,
            testVoltage = voltage,
            timer = timer,
            elapsedS = elapsed,
            testing = p[19] and 0x80 != 0,
            held = p[19] and 0x08 != 0,
        )
    }

    fun toHex(f: ByteArray) = f.joinToString(" ") { "%02X".format(u(it)) }
    fun fromHex(s: String) = s.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()
}
