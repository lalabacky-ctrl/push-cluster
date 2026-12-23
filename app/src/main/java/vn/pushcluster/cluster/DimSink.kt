package vn.pushcluster.cluster

import android.os.SystemClock
import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo
import java.nio.charset.Charset

/**
 * Đẩy thẳng lên cụm đồng hồ qua thư viện của xe, theo một [Style].
 *
 * Đây là phần "đẩy lên cluster" của Sunray, viết lại độc lập theo đúng trình tự gọi quan sát được, cộng với
 * những trình tự đã chạy trên các xe Geely khác (xem docs/PHAN-TICH-SUNRAY.md).
 */
class DimSink internal constructor(
    private val link: DimLink,
    private val prefs: Prefs,
    private val style: Style,
    textWindow: Int,
    override val title: String,
) : ClusterSink {
    /**
     * @param card gửi gói dẫn đường gộp
     * @param parts gửi mũi tên, số mét và tên đường bằng lệnh rời
     * @param full báo đủ các mốc của một phiên dẫn đường và cả các con số của chuyến đi
     * @param status trạng thái cluster chờ trong lúc dẫn đường; các hãng dùng khác nhau
     */
    internal class Style(val card: Boolean = false, val parts: () -> Boolean = { false }, val full: Boolean = false, val status: Int = STARTED)

    private data class Frame(val turnId: Int, val distance: Int, val remaining: Int, val seconds: Int, val cardText: String, val partText: String, val parts: Boolean)

    override val state: ClusterSink.State get() = link.state

    private val marquee = Marquee(textWindow)
    private var generation = 0

    /** Số lần đã gửi trong phiên này; 0 là chưa mở phiên. */
    private var beats = 0
    private var partsShown = false
    private var last: Frame? = null
    private var sentAt = 0L

    override fun connect() { link.connect() }

    override fun show(info: NavInfo) {
        if (!link.connect()) return
        if (generation != link.generation) forget()
        val frame = frameOf(info)
        // Không có gì đổi thì vẫn gửi lại, phòng khi cluster chỉ vẽ lúc dữ liệu đến đều đặn.
        val now = SystemClock.elapsedRealtime()
        val settled = beats > if (style.status == STARTED) 0 else 1
        if (settled && frame == last && now - sentAt < HEARTBEAT_MS) return

        // Nhịp đầu báo bắt đầu, các nhịp sau báo đang dẫn đường.
        val status = if (beats == 0) STARTED else style.status
        if (beats == 0 && style.full) {
            link.enableNavigation()
            link.callIfPresent("notifyTurnByTurnStarted")
        }
        if (beats == 0 || (beats == 1 && status != STARTED)) link.call("notifyNavigationStatus", status)
        beats++

        if (style.card && !link.updateNavigationInfo(frame.card(status))) return
        if (style.full) {
            link.callIfPresent("updateDistanceToDestination", frame.remaining)
            link.callIfPresent("updateTotalDistanceToDestination", frame.remaining)
            link.callIfPresent("updateETA", frame.seconds)
        }
        if (frame.parts) sendParts(frame.turnId, frame.distance, frame.partText) else clearParts()
        partsShown = frame.parts
        link.call("updateDriveDirection", 0)
        last = frame
        sentAt = now
    }

    private fun frameOf(info: NavInfo): Frame {
        val text = info.clusterText(prefs)
        return Frame(
            turnId = info.maneuver.turnId,
            distance = info.distanceMeters ?: 0,
            remaining = maxOf(info.remainingMeters ?: 0, 1),
            seconds = info.remainingSeconds ?: 0,
            cardText = (if (prefs.fullText) ellipsize(text) else marquee.next(text)).ifBlank { " " },
            partText = text.ifBlank { " " },
            parts = style.parts(),
        )
    }

    private fun Frame.card(status: Int) = mapOf(
        "getNavigationStatus" to status,
        "getNavigationTurnId" to turnId,
        "getDistanceToNextGuidancePoint" to distance,
        "getDistanceToDestination" to remaining,
        "getETA" to seconds,
        "getNextGuidancePointName" to cardText,
    )

    override fun clear() {
        if (beats > 0 && generation == link.generation) {
            clearParts()
            if (style.card) link.updateNavigationInfo(emptyMap())
            link.call("notifyTurnByTurnStopped")
            if (style.full) link.call("notifyNavigationStatus", ENDED)
            link.call("notifyNavigationStatus", NONE)
            link.call("updateAddresses", 3, emptyList<Any>())
        }
        forget()
    }

    private fun forget() {
        generation = link.generation
        beats = 0
        partsShown = false
        last = null
    }

    private fun clearParts() {
        if (partsShown) sendParts(0, 0, "")
        partsShown = false
    }

    private fun sendParts(turnId: Int, distance: Int, text: String) {
        link.call("updateTurnByTurnArrow", maxOf(turnId, 0)) // 0 là không có mũi tên
        link.call("updateDistanceToNextGuidancePoint", distance)
        link.call("updateNextGuidancePointName", if (utf8) text else gbk(ClusterText.stripDiacritics(text)))
    }

    private val utf8: Boolean by lazy {
        runCatching { Class.forName(PLATFORM_FEATURE).getMethod("isHudSupportUTF8").invoke(null) == true }.getOrDefault(false)
    }

    internal companion object {
        const val NONE = 0
        const val GUIDING = 1

        /** Trạng thái duy nhất Sunray dùng, cả lúc bắt đầu lẫn trong khi dẫn đường. */
        const val STARTED = 2
        const val ENDED = 3
        private const val PLATFORM_FEATURE = "com.ecarx.xui.adaptapi.util.PlatformFeature"
        private const val FULL_TEXT_LIMIT = 31
        private const val HEARTBEAT_MS = 1_000L

        private fun ellipsize(s: String) = if (s.length <= FULL_TEXT_LIMIT) s else s.take(FULL_TEXT_LIMIT - 3) + "..."

        private fun gbk(s: String) = String(s.toByteArray(Charset.forName("GBK")), Charsets.ISO_8859_1)
    }
}
