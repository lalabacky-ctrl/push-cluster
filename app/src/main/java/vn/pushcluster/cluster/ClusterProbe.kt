package vn.pushcluster.cluster

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.diag.CarSignals
import vn.pushcluster.diag.SystemLog
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/**
 * Dò xem cluster nghe theo cách nào: phát lần lượt từng [Route] dùng được, số mét luôn bắt đầu bằng số của
 * cách đó. Cùng lúc, mọi màn hình phụ của Android hiện chữ "1A"…"1I", phòng khi cluster là một màn hình như vậy.
 */
class ClusterProbe internal constructor(private val controller: ClusterController, private val routes: Routes, private val signals: CarSignals) {
    private val handler = Handler(Looper.getMainLooper())
    private val log = SystemLog()
    private var startedAt = 0L
    private var turnAt = 0L

    val running: Boolean get() = startedAt != 0L

    /** Cách đang phát; null khi chưa cách nào dùng được. */
    var current: Route? = null
        private set

    /** Số màn hình phụ đang có chữ thử. */
    var screens = 0
        private set

    /** Điều người dùng nói đã thấy trên cluster. */
    var answer: String? = null
        set(value) { field = value; Diag.log("Kết quả dò: $value") }

    /** Nhật ký hệ thống liên quan, ghi trong lần dò gần nhất. */
    val systemLog: List<String> get() = log.lines()

    /** Tín hiệu dẫn đường của xe trong lần dò gần nhất. */
    val carSignals: List<String> get() = signals.lines()

    /** Những cách dùng được trên xe này, trừ vẽ lên màn hình phụ vì cách đó dò bằng chữ. */
    fun ready(): List<Route> = routes.all.filter { (route, sink) ->
        sink.connect()
        route != Route.SCREEN && sink.state == ClusterSink.State.READY
    }.keys.sorted()

    fun start() {
        if (running) return
        Diag.log("Bắt đầu dò cluster")
        controller.paused = true
        startedAt = SystemClock.elapsedRealtime()
        log.start()
        signals.start()
        routes.ecarx.listen(true)
        step.run()
    }

    fun stop() {
        if (!running) return
        startedAt = 0
        handler.removeCallbacks(step)
        switchTo(null)
        routes.display.hideGrid()
        routes.ecarx.listen(false)
        signals.stop()
        log.stop()
        controller.paused = false
        Diag.log("Ngừng dò cluster")
    }

    private val step: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now - startedAt >= LIMIT_MS) return stop()
            val last = current
            if (last == null || now - turnAt >= TURN_MS) {
                val ready = ready()
                switchTo(ready.firstOrNull { last == null || it > last } ?: ready.firstOrNull())
                turnAt = now
            }
            // Nhịp đầu để trống, chờ cách trước gửi nốt lời kết.
            val step = ((now - turnAt) / STEP_MS).toInt()
            if (step > 0) current?.let { routes.all.getValue(it).show(pattern(it, step)) }
            screens = routes.display.showGrid()
            handler.postDelayed(this, STEP_MS)
        }
    }

    private fun switchTo(route: Route?) {
        current?.let { routes.all.getValue(it).clear() }
        current = route
        controller.note(route?.let(routes.all::getValue))
    }

    /** Số mét giảm dần như khi xe đang chạy, nhưng cluster có làm tròn thì chữ số đầu vẫn không đổi. */
    private fun pattern(route: Route, step: Int) = NavInfo(
        maneuver = if (route.number % 2 == 1) Maneuver.RIGHT else Maneuver.LEFT,
        distanceMeters = route.number * 100 + 40 - 5 * step,
        text = "KIEU ${route.number}",
        remainingMeters = 12_500,
        remainingSeconds = 25 * 60,
    )

    companion object {
        const val STEP_MS = 1_000L

        /** Một nhịp trống, rồi 5 giây để cluster kịp chuyển cảnh và người ngồi trong xe kịp đọc số. */
        const val TURN_MS = 6_000L

        /** Tự dừng, phòng khi người dùng bỏ quên. */
        const val LIMIT_MS = 5 * 60_000L
    }
}
