package vn.pushcluster.cluster

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/** Giữ chỉ dẫn hiện tại, chọn đường đẩy và phát nhịp cho tới khi hết dẫn đường. Chỉ dùng trên main thread. */
class ClusterController(
    private val prefs: Prefs,
    private val ecarx: ClusterSink,
    private val sunray: ClusterSink,
    private val display: ClusterSink,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var live: NavInfo? = null
    private var test: NavInfo? = null
    private var testStartedAt = 0L
    private var startedAt = 0L

    val sinks: List<ClusterSink> = listOf(ecarx, sunray, display)

    /** Đường đang thực sự đẩy. */
    var active: ClusterSink? = null
        private set

    /** Thứ đang được đưa lên cluster; lệnh thử được ưu tiên hơn dẫn đường thật. */
    val shown: NavInfo?
        get() = when {
            paused -> null
            test != null -> test?.approaching(SystemClock.elapsedRealtime() - testStartedAt)
            else -> live.takeIf { prefs.enabled }
        }

    /** Mũi tên đang được vẽ thử. */
    val testing: Maneuver? get() = test?.maneuver

    /** Nhường cluster cho [ClusterProbe]. */
    var paused = false
        set(value) { field = value; refresh() }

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

    /** Vẽ thử lên cluster cho tới khi gọi lại với null, lâu nhất là [TEST_MS]. */
    fun test(info: NavInfo?) {
        test = info
        testStartedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(endTest)
        if (info != null) handler.postDelayed(endTest, TEST_MS)
        refresh()
    }

    /** Áp dụng ngay chỉ dẫn hoặc tuỳ chọn mới. */
    fun refresh() {
        handler.removeCallbacks(tick)
        tick.run()
        onChange?.invoke()
    }

    private val endTest = Runnable { test(null) }

    /** Đến gần điểm rẽ dần dần như khi xe đang chạy, phòng khi cluster chỉ vẽ lúc dữ liệu thay đổi. */
    private fun NavInfo.approaching(elapsed: Long): NavInfo {
        val start = distanceMeters ?: return this
        val driven = (elapsed / 1_000 * TEST_SPEED % start).toInt()
        return copy(distanceMeters = start - driven, remainingMeters = remainingMeters?.minus(driven))
    }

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
            // Màn hình phụ chỉ có mặt khi người dùng đã chọn nó lúc dò, tức là đã thấy tận mắt. Không có uid
            // hệ thống thì ECARX có thể lặng lẽ bỏ qua dữ liệu, nên thử Sunray trước.
            Prefs.Route.AUTO -> listOf(display) + if (BuildConfig.SYSTEM_UID) listOf(ecarx, sunray) else listOf(sunray, ecarx)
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

        /** Đủ lâu để lật hết các trang của cluster. */
        const val TEST_MS = 60_000L

        /** Mét mỗi giây. */
        private const val TEST_SPEED = 10
        private const val PREFERRED_WAIT_MS = 3_000L
    }
}
