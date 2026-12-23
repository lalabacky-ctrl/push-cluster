package vn.pushcluster.cluster

import android.os.SystemClock
import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo

/**
 * Ghi thẳng gói dẫn đường cho cluster, không qua thư viện ECARX. Cluster nhận đúng những byte mà thư viện gửi,
 * nhưng app thường cũng làm được, và không đụng tới tín hiệu nào khác của xe.
 */
class PacketSink internal constructor(private val can: PrivateCan, prefs: Prefs, textWindow: Int) : ClusterSink {
    override val title = Route.PACKET.label
    override val state: ClusterSink.State get() = can.state

    private val road = RoadName(textWindow, prefs)
    private var generation = 0

    /** Gói vừa gửi trong phiên này; null là chưa mở phiên. */
    private var last: ByteArray? = null
    private var sentAt = 0L

    override fun connect() = can.connect()

    override fun show(info: NavInfo) {
        if (generation != can.generation) forget()
        val packet = NaviPacket.guide(info, road.next(info))
        val now = SystemClock.elapsedRealtime()
        if (can.busy(this) || (packet.contentEquals(last) && now - sentAt < HEARTBEAT_MS)) return
        if (last == null) can.send(this, NaviPacket.STARTED, packet) else can.send(this, packet)
        last = packet
        sentAt = now
    }

    /** Đóng phiên đúng như thư viện của xe, kể cả lần báo hết thứ hai. */
    override fun clear() {
        if (last != null && generation == can.generation) {
            can.send(this, NaviPacket.STOPPED, NaviPacket.ENDED, NaviPacket.ENDED, NaviPacket.IDLE)
        }
        forget()
    }

    private fun forget() {
        generation = can.generation
        last = null
    }

    internal companion object {
        /** Không có gì đổi thì vẫn gửi lại, phòng khi cluster chỉ vẽ lúc dữ liệu đến đều đặn. */
        const val HEARTBEAT_MS = 1_000L
    }
}
