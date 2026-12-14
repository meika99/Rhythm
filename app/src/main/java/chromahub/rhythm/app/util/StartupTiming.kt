package chromahub.rhythm.app.util

import android.os.Process
import android.os.SystemClock

/**
 * Medicion TEMPORAL del arranque (marcas en ms desde que arranco el proceso).
 * Poner SHOW_TOAST = false para quitar el recuadro con los tiempos.
 */
object StartupTiming {
    const val SHOW_TOAST = false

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

    /** Una linea por marca, en orden de tiempo: nombre, ms desde la marca anterior y ms desde el arranque. */
    @Synchronized
    fun summary(): String {
        val sorted = marks.entries.sortedBy { it.value }
        val sb = StringBuilder()
        val total = sorted.lastOrNull()?.value ?: 0L
        sb.append("ARRANQUE ").append(total).append(" ms\n")
        var prev = 0L
        for ((name, t) in sorted) {
            sb.append(name).append(" +").append(t - prev).append("  (").append(t).append(")\n")
            prev = t
        }
        return sb.toString().trimEnd()
    }
}
