package vn.pushcluster.cluster

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.R
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.gmaps.GoogleMapsListener
import vn.pushcluster.nav.Format
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/**
 * Viết chỉ dẫn vào chỗ cluster hiện tên bài hát, cho xe mà cluster không chịu vẽ mũi tên.
 *
 * App nhạc của đầu xe gửi tên bài thẳng cho cluster qua tín hiệu [SIGNAL]; ở đây gửi một [SongPacket] cùng
 * kiểu. Dự án Drive Assist đã đưa được chữ của mình lên cluster bằng cách này trên IHU629G.
 */
class SongSink(private val context: Context, private val prefs: Prefs) : ClusterSink {
    override val title = Route.SONG.label
    override val hint: String get() = context.getString(R.string.song_hint)
    override var state = if (CarLink.present) State.CONNECTING else State.MISSING
        private set

    private val main = Handler(Looper.getMainLooper())
    private val background by lazy { Handler(HandlerThread("song").apply { start() }.looper) }
    private var link: CarLink? = null
    private var signal: CarLink.Signal? = null
    private var triedAt = 0L
    private var problem: String? = null

    /** Tên bài và ca sĩ app vừa viết đè lên; null là không có gì của app trên cluster. */
    private var sent: Pair<String, String>? = null
    private var sentAt = 0L

    /** Lần ghi trước chưa xong: dịch vụ xe chậm thì bỏ bớt nhịp chứ không xếp hàng. */
    private var busy = false

    override fun connect() {
        val now = SystemClock.elapsedRealtime()
        if (state != State.CONNECTING || link != null || (triedAt != 0L && now - triedAt < RETRY_MS)) return
        triedAt = now
        link = CarLink(context, background, ::found) { cause -> main.post { drop(cause) } }.apply { connect() }
    }

    private fun found(link: CarLink) {
        val found = link.signals().filter { it.type == ByteArray::class.java }.firstOrNull { it.name == SIGNAL || it.id == SIGNAL_ID }
        main.post {
            signal = found
            state = if (found == null) State.MISSING else State.READY
        }
    }

    /** Dịch vụ xe khởi động lại thì lát sau nối lại; máy không có hoặc không cho dùng thì thôi hẳn. */
    private fun drop(cause: Throwable) {
        if (cause.toString() != problem) Diag.log("$title lỗi: $cause")
        problem = cause.toString()
        link?.disconnect()
        link = null
        signal = null
        sent = null
        busy = false
        val hopeless = cause is SecurityException || cause is UnsupportedOperationException || cause is ReflectiveOperationException
        state = if (hopeless) State.MISSING else State.CONNECTING
    }

    override fun show(info: NavInfo) {
        val lines = lines(info)
        // App nhạc của xe viết lại tên bài mỗi khi đổi bài, nên chỉ dẫn không đổi cũng phải nhắc lại.
        val wait = if (lines == sent) REPEAT_MS else GAP_MS
        val now = SystemClock.elapsedRealtime()
        if (busy || (sent != null && now - sentAt < wait)) return
        send(lines)
        sent = lines
        sentAt = now
    }

    /** Trả lại tên bài đang phát. Không biết là bài nào thì để trống, còn hơn để lại chỉ dẫn cũ. */
    override fun clear() {
        if (sent == null) return
        sent = null
        send(playing() ?: Pair("", ""))
    }

    private fun send(lines: Pair<String, String>) {
        val signal = signal ?: return
        busy = true
        link?.write(signal, SongPacket.encode(lines.first, lines.second)) { main.post { busy = false } }
    }

    /** Dòng tên bài là mũi tên, số mét rồi hướng rẽ, để cluster có cắt bớt thì vẫn còn phần cần nhất. */
    private fun lines(info: NavInfo): Pair<String, String> {
        val turn = info.maneuver.takeIf { it != Maneuver.UNKNOWN }
        val step = listOfNotNull(turn?.let(::signOf), info.distanceMeters?.let(Format::distance), turn?.label).joinToString(" ")
        val road = info.clusterText(prefs)
        return if (step.isEmpty()) Pair(road, "") else Pair(if (prefs.stripDiacritics) ClusterText.stripDiacritics(step) else step, road)
    }

    private fun playing(): Pair<String, String>? = try {
        context.getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(context, GoogleMapsListener::class.java)).firstNotNullOfOrNull { it.metadata }
            ?.run { Pair(getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()) }
    } catch (_: SecurityException) { null }

    internal companion object {
        const val SIGNAL = "MCU_CAN_PRIVATE"

        /** Mã của [SIGNAL] trên IHU629G, phòng khi không tra được tên. */
        const val SIGNAL_ID = 0x2170a047

        /** Gửi dày hơn thì cluster cũng không vẽ kịp. */
        const val GAP_MS = 2_000L
        const val REPEAT_MS = 5_000L
        const val RETRY_MS = 5_000L

        /** Font của cluster là font Trung Quốc, nên chỉ dùng những ký hiệu có trong bảng mã GBK. */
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
