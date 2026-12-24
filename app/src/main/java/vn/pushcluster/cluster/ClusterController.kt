package vn.pushcluster.cluster

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.util.concurrent.CopyOnWriteArraySet

/** Giữ chỉ dẫn hiện tại, chọn đường đẩy và phát nhịp cho tới khi hết dẫn đường. Chỉ dùng trên main thread. */
class ClusterController(private val prefs: Prefs, val routes: Map<Route, ClusterSink>, private val auto: List<ClusterSink>) {
    private val handler = Handler(Looper.getMainLooper())
    private var live: NavInfo? = null
    private var test: NavInfo? = null
    private var testStartedAt = 0L
    private var waitingSince = 0L
    private var closedAt = -TICK_MS
    private var slept = sleepTime()

    /** Đường đang thực sự đẩy. */
    var active: ClusterSink? = null
        private set

    /** Thứ đang được đưa lên cluster; lệnh thử được ưu tiên hơn dẫn đường thật. */
    val shown: NavInfo? get() = current().takeIf { it !== BLANK }

    private fun current(): NavInfo? = when {
        paused -> null
        test != null -> test?.approaching(SystemClock.elapsedRealtime() - testStartedAt)
        live === BLANK -> BLANK
        else -> live.takeIf { prefs.enabled }
    }

    /** Mũi tên đang được vẽ thử. */
    val testing: Maneuver? get() = test?.maneuver

    /** Nhường cluster cho [ClusterProbe]. Lúc nhận lại, bên dò cũng vừa gửi lời kết như khi [close]. */
    var paused = false
        set(value) {
            field = value
            closedAt = SystemClock.elapsedRealtime()
            refresh()
        }

    /** Được gọi mỗi khi chỉ dẫn hoặc đường đẩy thay đổi. */
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun show(info: NavInfo) {
        live = info
        refresh()
    }

    fun clear() {
        live = null
        refresh()
        eraseLeftover()
    }

    /**
     * Xoá chỉ dẫn cũ còn nằm trên cluster vì lúc cần xoá thì app đã bị dừng hoặc mất kết nối: mở một phiên
     * trống trên đúng đường đã vẽ rồi đóng lại như thường.
     */
    fun eraseLeftover() {
        val painter = painter()
        if (live != null || painter == null) return
        Diag.log("Xoá chỉ dẫn cũ còn sót: ${painter.title}")
        live = BLANK
        handler.postDelayed({ if (live === BLANK) { live = null; refresh() } }, ERASE_LIMIT_MS)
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
        changed()
    }

    /** Mở lại phiên dẫn đường từ đầu: xe vừa tắt rồi mở lại thì cụm đồng hồ đã quên phiên cũ. */
    fun restart() {
        close()
        refresh()
    }

    /** Đóng phiên đang vẽ. Lời kết được gửi dần tới cluster, nên phiên sau phải chờ một nhịp kẻo bị nó đóng mất. */
    private fun close() {
        val sink = active ?: return
        sink.clear()
        closedAt = SystemClock.elapsedRealtime()
    }

    private fun changed() = listeners.forEach { it() }

    private val endTest = Runnable { test(null) }

    /** Đến gần điểm rẽ dần dần như khi xe đang chạy, phòng khi cluster chỉ vẽ lúc dữ liệu thay đổi. */
    private fun NavInfo.approaching(elapsed: Long): NavInfo {
        val start = distanceMeters ?: return this
        val driven = (elapsed / 1_000 * TEST_SPEED % start).toInt()
        return copy(distanceMeters = start - driven, remainingMeters = remainingMeters?.minus(driven))
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            val info = current()
            val now = SystemClock.elapsedRealtime()
            if (sleepTime() - slept > NAP_MS) close()
            slept = sleepTime()
            if (info == null) waitingSince = 0 else if (waitingSince == 0L) waitingSince = now
            val sink = when {
                info == null -> null
                info === BLANK -> painter()?.takeIf { it.connect(); it.state == ClusterSink.State.READY }
                else -> pick(now)
            }
            if (sink !== active) {
                switchTo(sink)
                Diag.log(if (sink != null) "Đang đẩy: ${sink.title}" else "Ngừng đẩy")
                changed()
            }
            if (info == null) return
            if (sink != null && now - closedAt >= TICK_MS) {
                sink.show(info)
                if (info === BLANK) live = null // nhịp sau sẽ đóng phiên trống này
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Ghi lại là đang vẽ bằng đường nào; chỉ coi là đã xoá nếu lúc xoá còn kết nối. */
    private fun switchTo(sink: ClusterSink?) {
        active?.let {
            val reachable = it.state == ClusterSink.State.READY
            close()
            if (reachable) note(null)
        }
        active = sink
        if (sink != null) note(sink)
    }

    /** Đường đang vẽ. App có bị tắt ngang thì lần chạy sau nhờ đó mà biết xoá, xem [eraseLeftover]. */
    fun note(sink: ClusterSink?) { prefs.drawing = sink?.title }

    /** Đường đã vẽ chỉ dẫn còn sót. */
    private fun painter() = (auto + routes.values).firstOrNull { it.title == prefs.drawing }

    /** Đường ưu tiên chưa kết nối, hoặc vừa mất kết nối, thì chờ nó một lúc rồi mới chuyển sang đường dự phòng. */
    private fun pick(now: Long): ClusterSink? {
        var preferred = true
        for (sink in routes[prefs.route]?.let(::listOf) ?: auto) {
            sink.connect()
            if (sink.state == ClusterSink.State.MISSING) continue
            if (sink.state == ClusterSink.State.READY) {
                if (preferred) waitingSince = now
                return sink
            }
            if (now - waitingSince < PREFERRED_WAIT_MS) return null
            preferred = false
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

        /** Lúc xe vừa mở, máy bận nên dịch vụ xe trả lời chậm. */
        private const val PREFERRED_WAIT_MS = 10_000L

        /** Chờ cluster kết nối chừng này để xoá chỉ dẫn cũ, quá thì để lần mở app sau. */
        private const val ERASE_LIMIT_MS = 60_000L
        private val BLANK = NavInfo(Maneuver.UNKNOWN, null, "")

        /** Ngủ lâu hơn chừng này thì coi như xe đã tắt. */
        private const val NAP_MS = 1_000L

        /** Tổng thời gian máy đã ngủ kể từ khi khởi động. */
        private fun sleepTime() = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
    }
}
