package vn.pushcluster.diag

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import vn.pushcluster.cluster.CarConfig
import vn.pushcluster.cluster.CarLink

/**
 * Theo dõi các tín hiệu dẫn đường mà đầu xe gửi cho cluster trong lúc dò. Chỉ đọc, không bao giờ ghi.
 *
 * Tín hiệu đổi theo chỉ dẫn thử nghĩa là lệnh của app đã ra tới mạng của xe, cluster vẫn trống là chuyện của
 * cluster. Không tín hiệu nào đổi nghĩa là chính đầu xe đã bỏ lệnh.
 */
internal class CarSignals(private val context: Context) {
    private class Watched(val signal: CarLink.Signal, val values: MutableList<String> = mutableListOf())

    private var signals = emptyList<Watched>()
    private var problem: String? = null
    private var thread: HandlerThread? = null
    private var link: CarLink? = null

    fun start() {
        stop()
        synchronized(this) { signals = emptyList(); problem = null }
        val thread = HandlerThread("car-signals").apply { start() }
        val handler = Handler(thread.looper)
        this.thread = thread
        link = CarLink(context, handler, ready = { watch(it, handler) }, failed = ::fail).apply { connect() }
    }

    fun stop() {
        link?.disconnect()
        link = null
        thread?.quitSafely()
        thread = null
    }

    /** Những tín hiệu đã đổi xếp trước. */
    @Synchronized
    fun lines(): List<String> {
        val (changed, still) = signals.filter { it.values.isNotEmpty() }.partition { it.values.size > 1 }
        return listOfNotNull(problem) + changed.map { "${it.signal.name}: ${it.values.joinToString(" → ")}" } +
            if (still.isEmpty()) emptyList() else listOf("Không đổi: " + still.joinToString(" ") { "${it.signal.name}=${it.values.first()}" })
    }

    private fun watch(link: CarLink, handler: Handler) {
        val found = link.signals().filter { it.id ushr 8 == NAVI_BLOCK || it.id == CarConfig.SIGNAL_ID || relevant.containsMatchIn(it.name) }.sortedBy { it.id }.take(LIMIT).map(::Watched)
        synchronized(this) {
            signals = found
            if (found.isEmpty()) problem = "Xe không có tín hiệu dẫn đường nào trong danh sách."
        }
        object : Runnable {
            override fun run() {
                for (watched in found) {
                    val value = try { valueOf(link.read(watched.signal)) } catch (e: Exception) { fail(e.cause ?: e); "?" }
                    synchronized(this@CarSignals) {
                        if (watched.values.lastOrNull() != value && watched.values.size < HISTORY) watched.values += value
                    }
                }
                handler.postDelayed(this, PERIOD_MS)
            }
        }.run()
    }

    private fun valueOf(value: Any?): String = when (value) {
        is ByteArray -> value.joinToString("", "[", "]", 24) { "%02x".format(it) }
        is Array<*> -> value.joinToString(",", "[", "]", 12)
        else -> value.toString().ifEmpty { "''" }
    }

    @Synchronized
    private fun fail(cause: Throwable) { problem = "Không đọc được tín hiệu của xe: $cause" }

    private companion object {
        /** Các tín hiệu dẫn đường của đầu xe ECARX có mã 0x214030xx. */
        const val NAVI_BLOCK = 0x214030
        const val LIMIT = 80
        const val HISTORY = 8
        const val PERIOD_MS = 700L
        val relevant = Regex("NAVI|CROSSING|ROAD_NAME|IP_DISPLAY|TURN_?BY", RegexOption.IGNORE_CASE)
    }
}
