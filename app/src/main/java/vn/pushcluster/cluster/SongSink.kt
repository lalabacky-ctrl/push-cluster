package vn.pushcluster.cluster

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.os.SystemClock
import vn.pushcluster.Prefs
import vn.pushcluster.R
import vn.pushcluster.gmaps.GoogleMapsListener
import vn.pushcluster.nav.Format
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/**
 * Viết chỉ dẫn vào chỗ cluster hiện tên bài hát, cho xe mà cluster không chịu vẽ mũi tên.
 *
 * App nhạc của đầu xe gửi tên bài thẳng cho cluster qua [PrivateCan]; ở đây gửi một [SongPacket] cùng kiểu. Dự án
 * Drive Assist đã đưa được chữ của mình lên cluster bằng cách này trên IHU629G.
 */
class SongSink internal constructor(private val context: Context, private val can: PrivateCan, private val prefs: Prefs) : ClusterSink {
    override val title = Route.SONG.label
    override val hint: String get() = context.getString(R.string.song_hint)
    override val state: ClusterSink.State get() = can.state

    private var generation = 0

    /** Tên bài và ca sĩ app vừa viết đè lên; null là không có gì của app trên cluster. */
    private var sent: Pair<String, String>? = null
    private var sentAt = 0L

    override fun connect() = can.connect()

    override fun show(info: NavInfo) {
        if (generation != can.generation) forget()
        val lines = lines(info)
        // App nhạc của xe viết lại tên bài mỗi khi đổi bài, nên chỉ dẫn không đổi cũng phải nhắc lại.
        val wait = if (lines == sent) REPEAT_MS else GAP_MS
        val now = SystemClock.elapsedRealtime()
        if (can.busy(this) || (sent != null && now - sentAt < wait)) return
        send(lines)
        sent = lines
        sentAt = now
    }

    /** Trả lại tên bài đang phát. Không biết là bài nào thì để trống, còn hơn để lại chỉ dẫn cũ. */
    override fun clear() {
        if (sent != null && generation == can.generation) send(playing() ?: Pair("", ""))
        forget()
    }

    private fun forget() {
        generation = can.generation
        sent = null
    }

    private fun send(lines: Pair<String, String>) = can.send(this, SongPacket.encode(lines.first, lines.second))

    /** Dòng tên bài: mũi tên (khi font cluster vẽ được), số mét rồi hướng rẽ, để cluster cắt bớt thì vẫn còn phần cần nhất. */
    private fun lines(info: NavInfo): Pair<String, String> {
        val turn = info.maneuver.takeIf { it != Maneuver.UNKNOWN }
        val exit = info.exit?.let { "lối $it" } ?: info.exitSide?.label?.lowercase()
        // Cluster bỏ dấu (như IHU689G) cũng thiếu phần lớn mũi tên, hiện thành "*", nên lúc đó bỏ ký hiệu và để chữ nói hướng.
        val sign = turn?.takeUnless { prefs.stripDiacritics }?.let(::signOf)
        val step = listOfNotNull(sign, info.distanceMeters?.let(Format::distance), turn?.label, exit).joinToString(" ")
        val road = info.clusterText(prefs)
        return if (step.isEmpty()) Pair(road, "") else Pair(if (prefs.stripDiacritics) ClusterText.stripDiacritics(step) else step, road)
    }

    private fun playing(): Pair<String, String>? = try {
        context.getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(context, GoogleMapsListener::class.java)).firstNotNullOfOrNull { it.metadata }
            ?.run { Pair(getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()) }
    } catch (_: SecurityException) { null }

    internal companion object {
        /** Gửi dày hơn thì cluster cũng không vẽ kịp. */
        const val GAP_MS = 2_000L
        const val REPEAT_MS = 5_000L

        /** Mũi tên cho cluster/HUD đọc được Unicode đầy đủ. Cluster IHU689G thiếu các mũi tên chéo nên chế độ bỏ dấu không gọi hàm này. */
        fun signOf(maneuver: Maneuver): String = when (maneuver) {
            Maneuver.UNKNOWN -> ""
            Maneuver.LEFT -> "←"
            Maneuver.RIGHT -> "→"
            Maneuver.SLIGHT_LEFT -> "↖"
            Maneuver.SLIGHT_RIGHT -> "↗"
            Maneuver.SHARP_LEFT -> "↙"
            Maneuver.SHARP_RIGHT -> "↘"
            Maneuver.UTURN_LEFT, Maneuver.UTURN_RIGHT -> "↓"
            Maneuver.STRAIGHT -> "↑"
            Maneuver.ROUNDABOUT -> "○"
            Maneuver.ARRIVE -> "●"
        }
    }
}
