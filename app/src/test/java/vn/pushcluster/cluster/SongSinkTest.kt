package vn.pushcluster.cluster

import android.car.Car
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.os.HandlerThread
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

/** Các luồng gửi gói của app. */
internal fun writers() = Thread.getAllStackTraces().keys.filter { it.name == PrivateCan.THREAD && it.isAlive }.map { shadowOf((it as HandlerThread).looper) }

/** Cho các luồng đó làm hết việc đã tới giờ. */
internal fun writePackets() = writers().forEach { it.idle() }

@RunWith(RobolectricTestRunner::class)
class SongSinkTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)
    private val sink = SongSink(context, PrivateCan(context), prefs)
    private val turn = NavInfo(Maneuver.LEFT, 200, "Đường Lê Lợi", 3400, 720)

    @Before fun car() {
        Car.available = true
        Car.properties.values[PrivateCan.SIGNAL_ID] = ByteArray(0)
        Car.properties.values[0x2140300c] = 0
    }

    @After fun reset() {
        Car.available = false
        Car.properties.run { values.clear(); written.clear(); failure = null }
    }

    private fun advance(ms: Long) {
        writePackets()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    private fun connected() = sink.apply { connect(); advance(10); assertEquals(State.READY, state) }

    /** Tên bài và ca sĩ trong những gói vừa gửi. */
    private fun sent(): List<Pair<String, String>> {
        advance(0)
        return Car.properties.written.map { packet -> readSong(packet as ByteArray).let { it[0] to it[1] } }.also { Car.properties.written.clear() }
    }

    @Test fun guidanceReplacesTheSongTitle() {
        connected().show(turn)
        assertEquals("bỏ dấu thì không kèm ký hiệu mũi tên", listOf("200 m Re trai" to "Duong Le Loi"), sent())
        prefs.stripDiacritics = false
        advance(SongSink.GAP_MS)
        sink.show(turn.copy(maneuver = Maneuver.ARRIVE, distanceMeters = 1_200))
        assertEquals(listOf("● 1,2 km Đến nơi" to "Đường Lê Lợi"), sent())
        advance(SongSink.GAP_MS)
        sink.show(NavInfo(Maneuver.ROUNDABOUT, 300, "Lối 2 · Lê Lợi", exit = 2))
        assertEquals(listOf("○ 300 m Vòng xuyến lối 2" to "Lối 2 · Lê Lợi"), sent())
        advance(SongSink.GAP_MS)
        sink.show(NavInfo(Maneuver.ROUNDABOUT, 300, "Rẽ phải · Lê Lợi", exitSide = Maneuver.RIGHT))
        assertEquals(listOf("○ 300 m Vòng xuyến rẽ phải" to "Rẽ phải · Lê Lợi"), sent())
        advance(SongSink.GAP_MS)
        sink.show(NavInfo(Maneuver.RIGHT, null, "Đang chờ vị trí…"))
        assertEquals("không rõ khoảng cách thì chỉ ghi hướng", listOf("→ Rẽ phải" to "Đang chờ vị trí…"), sent())
        advance(SongSink.GAP_MS)
        sink.show(NavInfo(Maneuver.UNKNOWN, null, "Đang định tuyến lại…"))
        assertEquals("chỉ có câu trạng thái thì đưa lên dòng chính", listOf("Đang định tuyến lại…" to "    "), sent())
    }

    @Test fun clusterSafeModeDropsArrowGlyphs() {
        // Font cluster IHU689G thiếu nhiều mũi tên, hiện thành "*"; khi bỏ dấu thì chỉ để lại chữ.
        connected().show(turn.copy(maneuver = Maneuver.SHARP_LEFT))
        assertEquals(listOf("200 m Ngoat trai" to "Duong Le Loi"), sent())
        advance(SongSink.GAP_MS)
        sink.show(turn.copy(maneuver = Maneuver.ARRIVE, distanceMeters = null))
        assertEquals("đến nơi, chưa có số mét: chỉ còn chữ", listOf("Den noi" to "Duong Le Loi"), sent())
    }

    @Test fun writesAreSpacedOutAndRepeated() {
        connected()
        val times = mutableListOf<Int>()
        for (tick in 0..28) { // mỗi nửa giây một nhịp, chỉ dẫn đổi trong 5 giây đầu
            sink.show(turn.copy(distanceMeters = 200 - 10 * minOf(tick / 2, 5)))
            if (sent().isNotEmpty()) times += tick
            advance(500)
        }
        assertEquals("đổi thì cách nhau 2 giây, không đổi thì 5 giây nhắc lại một lần", listOf(0, 4, 8, 12, 22), times)
    }

    @Test fun realSongComesBackWhenGuidanceEnds() {
        connected().clear()
        assertEquals("chưa viết gì thì không trả gì", emptyList<Pair<String, String>>(), sent())

        sink.show(turn)
        sent()
        advance(PrivateCan.GAP_MS)
        sink.clear()
        assertEquals("không biết đang phát bài nào thì để trống", listOf("    " to "    "), sent())

        play("Diễm Xưa", "Khánh Ly")
        advance(SongSink.GAP_MS)
        sink.show(turn)
        sent()
        advance(PrivateCan.GAP_MS)
        sink.clear()
        assertEquals(listOf("Diễm Xưa" to "Khánh Ly"), sent())
    }

    private fun play(title: String, artist: String) {
        val controller = MediaController(context, MediaSession(context, "nhạc").sessionToken)
        shadowOf(controller).setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist).build(),
        )
        shadowOf(context.getSystemService(MediaSessionManager::class.java)).addController(controller)
    }

    @Test fun machinesWithoutTheSignalAreLeftAlone() {
        Car.properties.values[PrivateCan.SIGNAL_ID] = 0 // cùng mã nhưng là tín hiệu khác
        sink.connect()
        advance(10)
        assertEquals(State.MISSING, sink.state)
        sink.show(turn)
        assertEquals(emptyList<Pair<String, String>>(), sent())

        Car.available = false
        val other = SongSink(context, PrivateCan(context), prefs).apply { connect() }
        advance(10)
        assertEquals("không phải ô tô", State.MISSING, other.state)
    }

    @Test fun reconnectsAfterTheCarServiceRestarts() {
        connected().show(turn)
        sent()
        Car.last.onServiceDisconnected(null)
        advance(10)
        assertEquals(State.CONNECTING, sink.state)
        sink.connect()
        advance(10)
        assertEquals("chờ một lát rồi mới nối lại", State.CONNECTING, sink.state)
        advance(PrivateCan.RETRY_MS)
        connected().show(turn)
        assertEquals("nối lại thì viết ngay", 1, sent().size)
    }

    @Test fun refusalIsReportedOnce() {
        connected()
        Car.properties.failure = SecurityException("cấm ghi")
        sink.show(turn)
        advance(10)
        assertEquals(State.MISSING, sink.state)
        assertTrue(Diag.text(), "Đường riêng tới cluster lỗi: java.lang.SecurityException: cấm ghi" in Diag.text())
    }
}
