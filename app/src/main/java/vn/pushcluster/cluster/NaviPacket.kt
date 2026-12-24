package vn.pushcluster.cluster

import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.nio.ByteBuffer

/**
 * Các gói mà thư viện ECARX của IHU689G gửi cho cluster khi có app dẫn đường, dựng lại độc lập theo cách tính
 * của thư viện đó và đã so khớp từng byte với nó.
 */
internal object NaviPacket {
    private const val GUIDANCE = 3
    private const val STATUS = 14

    /** Hết dẫn đường: gói không có mũi tên, chỉ có cờ "đã xong". */
    val ENDED = PrivateCan.packet(GUIDANCE, ByteArray(7) + 2)

    /** Gói báo tình trạng, gửi kèm mỗi khi dẫn đường bắt đầu hoặc kết thúc. Ba byte đầu là thời gian cuộc gọi. */
    val STARTED = status(8)
    val STOPPED = status(4)
    val IDLE = status(0)

    private fun status(flags: Int) = PrivateCan.packet(STATUS, byteArrayOf(0, 0, 0, flags.toByte(), 0, 0, 0, 0))

    /** Mũi tên, số mét tới điểm rẽ, quãng đường và thời gian còn lại, và tên đường [road]. */
    fun guide(info: NavInfo, road: String): ByteArray {
        val name = road.fit(MAX_CHARS)
        val toEnd = info.remainingMeters ?: 0
        val toTurn = info.distanceMeters ?: 0
        val head = Bits()
            .add(4, 0) // số thứ tự khung
            .add(1, 1) // đang dẫn đường
            .add(6, arrowOf(info.maneuver, info.exit))
            .add(1, if (toEnd < 1_000) 1 else 0).add(16, tenths(toEnd))
            .add(1, if (toTurn < 1_000) 1 else 0).add(14, tenths(toTurn))
            .add(13, timeOf(info.remainingSeconds ?: 0))
            .add(5, name.length)
            .add(3, 0) // các cờ, đều là "chưa xong"
        return PrivateCan.packet(GUIDANCE, PrivateCan.frames(head.bytes(), name))
    }

    /** Một phần mười của mét khi dưới 1 km, từ đó trở lên là một phần mười của km; từ 10 km thì bỏ phần lẻ. */
    private fun tenths(meters: Int) = when {
        meters < 1_000 -> meters * 10
        meters < 10_000 -> (meters + 50) / 100
        else -> meters / 1_000 * 10
    }

    /** Số phút; quá 5 ngày thì là số giờ. */
    private fun timeOf(seconds: Int) = when {
        seconds <= 60 -> 1
        seconds < 5 * 24 * 3_600 -> (seconds + 30) / 60
        else -> seconds / 3_600
    }

    /**
     * Số thứ tự hình mũi tên trên cluster. Nghĩa của từng số suy từ thư viện của IHU689G: nó dịch mỗi mã rẽ ra
     * số hình cho cluster, và cũng mã đó ra một hướng có tên cho kính lái ("270 độ", "lối ra 2 của vòng xuyến"…).
     */
    fun arrowOf(maneuver: Maneuver, exit: Int? = null): Int = when (maneuver) {
        Maneuver.UNKNOWN -> 0 // không vẽ mũi tên
        Maneuver.LEFT -> 2
        Maneuver.RIGHT -> 3
        Maneuver.SLIGHT_LEFT -> 4
        Maneuver.SLIGHT_RIGHT -> 5
        Maneuver.SHARP_LEFT -> 6
        Maneuver.SHARP_RIGHT -> 7
        Maneuver.UTURN_LEFT -> 8
        Maneuver.STRAIGHT -> 9
        Maneuver.ROUNDABOUT -> if (exit in 1..10) 10 + exit!! else 36 // mỗi lối ra một hình, không rõ lối thì hình chung
        Maneuver.ARRIVE -> 23
        Maneuver.UTURN_RIGHT -> 39
    }

    const val MAX_CHARS = 31

    /** Ghép các trường, trường nào cũng tính bằng bit, thành 8 byte. */
    private class Bits {
        private var value = 0L
        fun add(bits: Int, field: Int) = apply { value = (value shl bits) or (field.toLong() and (1L shl bits) - 1) }
        fun bytes(): ByteArray = ByteBuffer.allocate(8).putLong(value).array()
    }
}
