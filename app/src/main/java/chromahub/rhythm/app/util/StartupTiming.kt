package chromahub.rhythm.app.util

import android.os.Process
import android.os.SystemClock

/**
 * Medicion TEMPORAL del arranque (marcas en ms desde que arranco el proceso).
 * Poner SHOW_TOAST = false para quitar el aviso con los tiempos.
 */
object StartupTiming {
    const val SHOW_TOAST = true

    private val marks = LinkedHashMap<String, Long>()
    private var toastClaimed = false

    private fun nowMs(): Long = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

    @Synchronized
    fun mark(name: String) {
        if (!marks.containsKey(name)) marks[name] = nowMs()
    }

    /** true solo la primera vez por proceso */
    @Synchronized
    fun claimToast(): Boolean {
        if (toastClaimed) return false
        toastClaimed = true
        return true
    }

    @Synchronized
    fun summary(): String {
        val order = listOf("vm" to "hasta VM", "datos" to "datos", "ajustes" to "ajustes", "cola" to "cola", "listas" to "listas", "pantalla" to "pantalla")
        val sb = StringBuilder()
        var prev = 0L
        var total = 0L
        for ((key, label) in order) {
            val t = marks[key] ?: continue
            sb.append(if (key == "vm") "$label ${t}" else "$label +${t - prev}").append(" | ")
            prev = t
            total = t
        }
        return "Arranque ${total} ms\n" + sb.toString().trimEnd(' ', '|') + " (ms)"
    }
}
