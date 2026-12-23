package vn.pushcluster.cluster

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Phát bản tin dẫn đường mà bản đồ AMap trên ô tô vẫn phát. Cluster của Coolray đời cũ nhận mũi tên theo cách này.
 *
 * Chỉ phát khi trên máy có nơi nghe: mỗi bản tin loại này gửi từ uid hệ thống đều bị Android ghi một lỗi vào nhật ký.
 */
class AmapSink(private val context: Context, private val prefs: Prefs) : ClusterSink {
    override val title = Route.AMAP.label
    override var state = State.CONNECTING
        private set

    /** Những app đang nghe bản tin này. */
    var listeners = emptyList<String>()
        private set

    private val main = Handler(Looper.getMainLooper())
    private var scanning = false
    private var scannedAt = 0L
    private var last: NavInfo? = null
    private var sentAt = 0L
    private var stateAt = 0L

    /** Nơi nghe có thể khởi động sau app này, nên chưa thấy thì lát sau tìm lại. */
    override fun connect() {
        val now = SystemClock.elapsedRealtime()
        if (scanning || state == State.READY || (scannedAt != 0L && now - scannedAt < RESCAN_MS)) return
        scanning = true
        scannedAt = now
        thread(name = "amap") {
            val found = findListeners()
            main.post {
                scanning = false
                listeners = found
                state = if (found.isEmpty()) State.MISSING else State.READY
                if (found.isNotEmpty()) Diag.log("Nơi nghe bản tin AMap: ${found.joinToString()}")
            }
        }
    }

    private fun findListeners(): List<String> {
        val declared = context.packageManager.queryBroadcastReceivers(Intent(ACTION), 0).map { it.activityInfo.packageName }
        val running = try {
            ProcessBuilder("dumpsys", "activity", "broadcasts").redirectErrorStream(true).start()
                .inputStream.bufferedReader().useLines(::runningListeners)
        } catch (_: IOException) { emptyList() }
        return (declared + running).distinct()
    }

    override fun show(info: NavInfo) {
        val now = SystemClock.elapsedRealtime()
        if (info == last && now - sentAt < HEARTBEAT_MS) return
        // Nơi nghe trên Coolray bỏ qua chỉ dẫn nếu từ lúc nó chạy chưa thấy báo "đang dẫn đường", nên phải nhắc lại.
        if (last?.maneuver != info.maneuver || now - stateAt >= STATE_MS) {
            STARTED.forEach(::sendState)
            stateAt = now
        }
        val icon = iconOf(info.maneuver)
        send(Intent(ACTION).putExtra("KEY_TYPE", GUIDANCE).putExtra("TYPE", 0)
            .putExtra("ICON", icon)
            .putExtra("NEW_ICON", if (info.maneuver == Maneuver.STRAIGHT) 9 else icon)
            .putExtra("SEG_REMAIN_DIS", info.distanceMeters ?: 0)
            .putExtra("ROUTE_REMAIN_DIS", info.remainingMeters ?: 0)
            .putExtra("ROUTE_REMAIN_TIME", info.remainingSeconds ?: 0)
            .putExtra("NEXT_ROAD_NAME", info.clusterText(prefs))
            // Nơi nghe trên IHU689G đọc trường này mà không kiểm tra, thiếu là nó lỗi giữa chừng.
            .putExtra("endPOIType", ""))
        last = info
        sentAt = now
    }

    override fun clear() {
        if (last != null) ENDED.forEach(::sendState)
        last = null
    }

    private fun sendState(state: Int) = send(Intent(ACTION).putExtra("KEY_TYPE", STATE).putExtra("EXTRA_STATE", state))

    private fun send(intent: Intent) = context.sendBroadcast(intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES))

    internal companion object {
        const val ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND"
        private const val GUIDANCE = 10001
        private const val STATE = 10019

        /** 8 và 9 là bắt đầu và kết thúc dẫn đường; 10 và 12 là cặp mà cluster của Coolray đời cũ nhận. */
        private val STARTED = listOf(8, 10)
        private val ENDED = listOf(12, 9)
        private const val HEARTBEAT_MS = 2_000L
        private const val STATE_MS = 10_000L
        private const val RESCAN_MS = 60_000L

        private val receiver = Regex("""ReceiverList\{\S+ \d+ (\S+?)/\d+/""")

        /** Những tiến trình đang đăng ký nghe [ACTION], theo `dumpsys activity broadcasts`. */
        fun runningListeners(dump: Sequence<String>): List<String> {
            var owner: String? = null
            return dump.mapNotNull { line ->
                receiver.find(line)?.let { owner = it.groupValues[1] }
                owner?.takeIf { "Action: \"$ACTION\"" in line }
            }.distinct().toList()
        }

        /** Mã đã thấy cluster của Coolray đời cũ vẽ đúng; đi thẳng ở bản tin đời mới là 9. */
        fun iconOf(maneuver: Maneuver): Int = when (maneuver) {
            Maneuver.UNKNOWN -> 0
            Maneuver.STRAIGHT -> 1
            Maneuver.LEFT -> 2
            Maneuver.RIGHT -> 3
            Maneuver.SLIGHT_LEFT -> 4
            Maneuver.SLIGHT_RIGHT -> 5
            Maneuver.SHARP_LEFT -> 6
            Maneuver.SHARP_RIGHT -> 7
            Maneuver.UTURN_LEFT, Maneuver.UTURN_RIGHT -> 8
            Maneuver.ROUNDABOUT -> 11
            Maneuver.ARRIVE -> 15
        }
    }
}
