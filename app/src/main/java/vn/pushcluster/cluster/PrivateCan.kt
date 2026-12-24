package vn.pushcluster.cluster

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.cluster.ClusterSink.State
import java.io.ByteArrayOutputStream

/**
 * Đường dữ liệu riêng giữa đầu xe và cluster: mỗi gói ghi vào tín hiệu [SIGNAL] của dịch vụ xe được chuyển nguyên
 * vẹn tới cluster. Trên IHU689G, thư viện ECARX cũng gửi mũi tên và tên bài hát qua đúng tín hiệu này, và dịch vụ
 * xe không đòi quyền gì.
 *
 * Đây là tín hiệu duy nhất của xe mà app tự ghi. Những tín hiệu dẫn đường khác hoặc không ai nhận, hoặc nằm chung
 * khung với dữ liệu của hệ thống hỗ trợ lái, nên không đụng tới.
 */
internal class PrivateCan(private val context: Context) {
    var state = if (CarLink.present) State.CONNECTING else State.MISSING
        private set

    /** Tăng mỗi khi mất kết nối: những gì gửi trước đó coi như chưa gửi. */
    var generation = 0
        private set

    private val main = Handler(Looper.getMainLooper())
    private val background by lazy { Handler(HandlerThread(THREAD).apply { start() }.looper) }
    private var link: CarLink? = null
    private var signal: CarLink.Signal? = null
    private var triedAt = 0L
    private var problem: String? = null
    private val sending = HashSet<Any>()
    private var nextAt = 0L

    /** Dịch vụ xe khởi động lại hoặc im lặng thì lát sau nối lại; máy không có hoặc không cho dùng thì thôi hẳn. */
    fun connect() {
        val now = SystemClock.elapsedRealtime()
        if (state != State.CONNECTING || (triedAt != 0L && now - triedAt < RETRY_MS)) return
        if (link != null) {
            if (now - triedAt < PATIENCE_MS) return
            drop(IllegalStateException("dịch vụ xe không trả lời"))
        }
        triedAt = now
        var mine: CarLink? = null
        mine = CarLink(context, background, ready = { connected ->
            val signals = connected.signals()
            check(signals.isNotEmpty()) { "dịch vụ xe chưa có tín hiệu nào" }
            val signal = signals.filter { it.type == ByteArray::class.java }.firstOrNull { it.name == SIGNAL || it.id == SIGNAL_ID }
            main.post { if (link === mine) found(signal) }
        }, failed = { cause -> main.post { if (link === mine) drop(cause) } })
        link = mine
        mine.connect()
    }

    private fun found(found: CarLink.Signal?) {
        signal = found
        state = if (found == null) State.MISSING else State.READY
    }

    private fun drop(cause: Throwable) {
        if (cause.toString() != problem) Diag.log("Đường riêng tới cluster lỗi: $cause")
        problem = cause.toString()
        link?.disconnect()
        link = null
        signal = null
        sending.clear()
        generation++
        val hopeless = cause is SecurityException || cause is UnsupportedOperationException || cause is ReflectiveOperationException
        state = if (hopeless) State.MISSING else State.CONNECTING
    }

    /** Gói trước của [sender] chưa ghi xong: dịch vụ xe chậm thì bỏ bớt nhịp chứ không xếp hàng. */
    fun busy(sender: Any) = sender in sending

    /** Gửi lần lượt từng gói. Mọi gói, của ai cũng vậy, đều cách nhau ít nhất [GAP_MS]. */
    fun send(sender: Any, vararg packets: ByteArray) {
        val link = link ?: return
        val signal = signal ?: return
        sending += sender
        packets.forEachIndexed { i, packet ->
            nextAt = maxOf(nextAt, SystemClock.uptimeMillis())
            background.postAtTime({
                link.write(signal, packet) { if (i == packets.lastIndex) main.post { if (this.link === link) sending -= sender } }
            }, nextAt)
            nextAt += GAP_MS
        }
    }

    companion object {
        const val SIGNAL = "MCU_CAN_PRIVATE"

        /** Mã của [SIGNAL] trên IHU629G và IHU689G, phòng khi không tra được tên. */
        const val SIGNAL_ID = 0x2170a047
        const val THREAD = "cluster"

        /** Để bộ điều khiển của xe kịp chuyển hết các khung của gói trước. */
        const val GAP_MS = 100L
        const val RETRY_MS = 5_000L
        const val PATIENCE_MS = 30_000L
        private const val FRAME = 8

        /** Một gói: loại gói, độ dài phần còn lại (2 byte, byte thấp trước), rồi [body]. */
        fun packet(type: Int, body: ByteArray) = byteArrayOf(type.toByte(), body.size.toByte(), (body.size shr 8).toByte()) + body

        /**
         * Chữ kèm phần đầu [head], chia thành các khung CAN 8 byte. Từ khung thứ hai, byte đầu là số thứ tự khung.
         * Hết chữ thì tới một byte tổng kiểm tra, rồi lấp bằng số 0 cho tròn khung.
         */
        fun frames(head: ByteArray, text: String): ByteArray {
            val out = ByteArrayOutputStream()
            fun put(byte: Int) {
                if (out.size() % FRAME == 0) out.write(out.size() / FRAME shl 4)
                out.write(byte)
            }
            out.write(head)
            text.toByteArray(Charsets.UTF_16LE).forEach { put(it.toInt()) }
            if (out.size() % FRAME == 0) out.write(out.size() / FRAME shl 4)
            out.write(out.toByteArray().sum())
            while (out.size() % FRAME != 0) out.write(0)
            return out.toByteArray()
        }
    }
}
