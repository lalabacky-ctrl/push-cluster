package vn.pushcluster.cluster

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.diag.SystemLog
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/**
 * Dò xem cluster nghe theo kiểu nào. Mỗi kiểu mang một dấu hiệu riêng, nhìn cluster là biết:
 *
 * - rẽ phải, 1xx m: gói dẫn đường, cách Sunray dùng cho cluster;
 * - rẽ trái, 2xx m: ba lệnh rời, cách Sunray dùng cho HUD;
 * - chữ "1A"…"1I": cluster là một màn hình phụ của Android.
 */
class ClusterProbe(private val controller: ClusterController, private val ecarx: EcarxDimSink, private val display: DisplaySink) {
    private val handler = Handler(Looper.getMainLooper())
    private val log = SystemLog()
    private var startedAt = 0L

    val running: Boolean get() = startedAt != 0L

    /** Số màn hình phụ đang có chữ thử. */
    var screens = 0
        private set

    /** Điều người dùng nói đã thấy trên cluster. */
    var answer: String? = null
        set(value) { field = value; Diag.log("Kết quả dò: $value") }

    /** Nhật ký hệ thống liên quan, ghi trong lần dò gần nhất. */
    val systemLog: List<String> get() = log.lines()

    fun start() {
        if (running) return
        Diag.log("Bắt đầu dò cluster")
        controller.paused = true
        startedAt = SystemClock.elapsedRealtime()
        log.start()
        step.run()
    }

    fun stop() {
        if (!running) return
        startedAt = 0
        handler.removeCallbacks(step)
        ecarx.clear()
        display.hideGrid()
        log.stop()
        controller.paused = false
        Diag.log("Ngừng dò cluster")
    }

    private val step: Runnable = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (elapsed >= LIMIT_MS) return stop()
            // Số giảm dần như khi xe đang chạy, phòng khi cluster chỉ vẽ lúc dữ liệu thay đổi.
            val meters = 99 - (elapsed / STEP_MS % 100).toInt()
            // Hai kiểu có thể dùng chung một ô trên cluster, nên luân phiên thay vì gửi chồng lên nhau.
            if (elapsed / TURN_MS % 2 == 0L) ecarx.push(card = pattern(Maneuver.RIGHT, 100 + meters, "KIEU 1"), hud = null)
            else ecarx.push(card = null, hud = pattern(Maneuver.LEFT, 200 + meters, "KIEU 2"))
            screens = display.showGrid()
            handler.postDelayed(this, STEP_MS)
        }
    }

    private fun pattern(maneuver: Maneuver, meters: Int, text: String) = NavInfo(maneuver, meters, text, 12_500, 25 * 60)

    companion object {
        const val STEP_MS = 1_000L
        const val TURN_MS = 6_000L

        /** Tự dừng, phòng khi người dùng bỏ quên. */
        const val LIMIT_MS = 5 * 60_000L
    }
}
