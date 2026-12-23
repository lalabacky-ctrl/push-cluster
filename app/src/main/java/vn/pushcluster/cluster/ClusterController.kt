package vn.pushcluster.cluster

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo

/** Giữ chỉ dẫn hiện tại, chọn đường đẩy và phát nhịp cho tới khi hết dẫn đường. Chỉ dùng trên main thread. */
class ClusterController(private val prefs: Prefs, private val ecarx: ClusterSink, private val sunray: ClusterSink) {
    constructor(context: Context, prefs: Prefs) : this(prefs, EcarxDimSink(context, prefs), SunraySink(context, prefs))

    private val handler = Handler(Looper.getMainLooper())
    private var live: NavInfo? = null
    private var test: NavInfo? = null
    private var startedAt = 0L

    val sinks: List<ClusterSink> = listOf(ecarx, sunray)

    /** Đường đang thực sự đẩy. */
    var active: ClusterSink? = null
        private set

    /** Thứ đang được đưa lên cluster; lệnh thử được ưu tiên hơn dẫn đường thật. */
    val shown: NavInfo? get() = test ?: live.takeIf { prefs.enabled }

    /** Giao diện đăng ký để vẽ lại khi có thay đổi. */
    var onChange: (() -> Unit)? = null

    fun show(info: NavInfo) {
        live = info
        refresh()
    }

    fun clear() {
        live = null
        refresh()
    }

    /** Vẽ thử lên cluster trong [TEST_MS] rồi tự trả lại trạng thái cũ. */
    fun test(info: NavInfo) {
        test = info
        handler.removeCallbacks(endTest)
        handler.postDelayed(endTest, TEST_MS)
        refresh()
    }

    /** Áp dụng ngay chỉ dẫn hoặc tuỳ chọn mới. */
    fun refresh() {
        handler.removeCallbacks(tick)
        tick.run()
        onChange?.invoke()
    }

    private val endTest = Runnable { test = null; refresh() }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val info = shown
            val now = SystemClock.elapsedRealtime()
            if (info == null) startedAt = 0 else if (startedAt == 0L) startedAt = now
            val sink = if (info == null) null else pick(waited = now - startedAt)
            if (sink !== active) {
                active?.clear()
                active = sink
                Diag.log(if (sink != null) "Đang đẩy: ${sink.title}" else "Ngừng đẩy")
                onChange?.invoke()
            }
            if (info == null) return
            sink?.show(info)
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Đường ưu tiên được chờ kết nối vài giây trước khi chuyển sang đường dự phòng. */
    private fun pick(waited: Long): ClusterSink? {
        val order = when (prefs.route) {
            Prefs.Route.ECARX -> listOf(ecarx)
            Prefs.Route.SUNRAY -> listOf(sunray)
            // Không có uid hệ thống thì ECARX có thể lặng lẽ bỏ qua dữ liệu, nên thử Sunray trước.
            Prefs.Route.AUTO -> if (BuildConfig.SYSTEM_UID) listOf(ecarx, sunray) else listOf(sunray, ecarx)
        }
        for (sink in order) {
            if (sink.state == ClusterSink.State.MISSING) continue
            sink.connect()
            if (sink.state == ClusterSink.State.READY) return sink
            if (waited < PREFERRED_WAIT_MS) return null
        }
        return null
    }

    companion object {
        /** Bằng nhịp chữ chạy của Sunray. */
        const val TICK_MS = 500L
        const val TEST_MS = 10_000L
        private const val PREFERRED_WAIT_MS = 3_000L
    }
}
