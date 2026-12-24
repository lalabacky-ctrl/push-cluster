package vn.pushcluster.cluster

import android.car.Car
import android.os.Looper
import android.os.SystemClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class PacketSinkTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)
    private val can = PrivateCan(context)
    private val sink = PacketSink(can, prefs, textWindow = 6)
    private val song = SongSink(context, can, prefs)
    private val turn = NavInfo(Maneuver.LEFT, 200, "Lê Lợi", 3400, 720)
    private val drawn = "mũi tên 2, 200 m, còn 3,4 km 12 phút, 'Le Loi'"
    private val closed = listOf("trạng thái 4", "hết, cờ 2", "hết, cờ 2", "trạng thái 0")

    @Before fun car() {
        Car.available = true
        Car.properties.values[PrivateCan.SIGNAL_ID] = ByteArray(0)
    }

    @After fun reset() {
        Car.available = false
        Car.silent = false
        Car.unprepared = false
        Car.properties.run { values.clear(); written.clear(); failure = null }
    }

    private fun advance(ms: Long) {
        repeat((ms / 10).toInt() + 1) {
            writePackets()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        }
    }

    private fun connected() = sink.apply { connect(); advance(10); assertEquals(State.READY, state) }

    private fun sent(): List<String> {
        advance(PrivateCan.GAP_MS * 5)
        return Car.properties.written.map { read(it as ByteArray) }.also { Car.properties.written.clear() }
    }

    private fun read(packet: ByteArray) = if (packet[0].toInt() == 1) "bài '${readSong(packet)[0]}'" else readNavi(packet)

    @Test fun oneSessionIsOpenedDrawnAndClosed() {
        connected().clear()
        assertEquals("chưa vẽ gì thì không xoá", emptyList<String>(), sent())
        sink.show(turn)
        assertEquals(listOf("trạng thái 8", drawn), sent())
        sink.show(turn.copy(distanceMeters = 190))
        assertEquals(listOf(drawn.replace("200", "190")), sent())
        sink.clear()
        assertEquals(closed, sent())
        sink.clear()
        assertEquals(emptyList<String>(), sent())
        sink.show(turn)
        assertEquals("mở lại phiên mới", listOf("trạng thái 8", drawn), sent())
    }

    @Test fun unchangedGuidanceIsRepeatedEverySecond() {
        connected()
        val times = mutableListOf<Int>()
        for (tick in 0..6) {
            val before = Car.properties.written.size
            sink.show(turn)
            advance(490)
            if (Car.properties.written.size > before) times += tick
        }
        assertEquals(listOf(0, 2, 4, 6), times)
    }

    @Test fun longRoadNamesScrollUnlessTheDriverWantsThemWhole() {
        connected()
        fun names(ticks: Int) = List(ticks) { sink.show(turn.copy(text = "Đường Nguyễn Trãi")); sent() }.flatten().map { it.substringAfter("phút, ") }.drop(1)
        val scrolled = names(12)
        assertEquals("'Duong '", scrolled.first())
        assertTrue("$scrolled", scrolled.containsAll(listOf("'uong N'", "'ong Ng'", "'ng Ngu'")))
        prefs.fullText = true
        sink.show(turn.copy(text = "Đường Nguyễn Trãi"))
        assertEquals(listOf("'Duong Nguyen Trai'"), sent().map { it.substringAfter("phút, ") })
        sink.show(turn.copy(text = "Đường dẫn cao tốc Hà Nội - Hải Phòng"))
        assertEquals("'Duong dan cao toc Ha Noi - H...'", sent().last().substringAfter("phút, "))
    }

    /** Hai thứ dùng chung một đường tới cluster: không gói nào chen quá sát gói nào, và không thứ nào bị bỏ đói. */
    @Test fun arrowAndSongShareTheLine() {
        connected()
        val both = Together("cả hai", listOf(sink, song))
        assertEquals("gợi ý lấy từ ô tên bài hát", song.hint, both.hint)
        val times = mutableListOf<Long>()
        val kinds = mutableListOf<String>()
        repeat(12) { tick ->
            both.show(turn.copy(distanceMeters = 200 - tick))
            repeat(50) {
                advance(0)
                val written = Car.properties.written
                assertTrue("mỗi lúc chỉ một gói", written.size <= 1)
                if (written.isNotEmpty()) { times += SystemClock.uptimeMillis(); kinds += read(written.single() as ByteArray).substringBefore(' ') }
                written.clear()
            }
        }
        assertEquals("nhịp nào cũng có mũi tên", 12, kinds.count { it == "mũi" })
        assertEquals("chữ thì 2 giây một lần", 3, kinds.count { it == "bài" })
        assertTrue("$times", times.zipWithNext { a, b -> b - a }.all { it >= PrivateCan.GAP_MS - 10 })
        both.clear()
        assertEquals(closed + "bài '    '", sent())
    }

    /** Dịch vụ xe đứng lâu thì bỏ bớt nhịp, không dồn lại thành một loạt gói cũ. */
    @Test fun nothingPilesUpWhenTheCarIsSlow() {
        connected()
        writers().forEach { it.pause() }
        repeat(20) {
            sink.show(turn.copy(distanceMeters = 200 - it))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        }
        writers().forEach { it.unPause() }
        assertEquals(listOf("trạng thái 8", drawn), sent())
        sink.show(turn.copy(distanceMeters = 80))
        assertEquals(listOf(drawn.replace("200", "80")), sent())
    }

    @Test fun newSessionAfterTheCarServiceRestarts() {
        connected().show(turn)
        sent()
        Car.last.onServiceDisconnected(null)
        advance(10)
        assertEquals(State.CONNECTING, sink.state)
        sink.clear()
        assertEquals("mất kết nối thì không gửi gì", emptyList<String>(), sent())
        advance(PrivateCan.RETRY_MS)
        connected().show(turn)
        assertEquals(listOf("trạng thái 8", drawn), sent())
    }

    /** Gói còn đang chờ lúc mất kết nối không được làm hỏng kết nối mới. */
    @Test fun leftoverPacketsOfAnOldConnectionAreHarmless() {
        connected().show(turn) // gói thứ hai còn phải chờ thêm một lát
        Car.last.onServiceDisconnected(null)
        advance(0)
        assertEquals(State.CONNECTING, sink.state)
        ShadowSystemClock.advanceBy(Duration.ofMillis(PrivateCan.RETRY_MS))
        writePackets() // gói cũ hỏng, nhưng app nối lại trước khi kịp nghe tin đó
        connected()
        advance(PrivateCan.GAP_MS * 2)
        assertEquals(State.READY, sink.state)
    }

    /** Lúc xe vừa mở, dịch vụ xe có thể nhận lời nối rồi im lặng, hoặc chưa có phần tín hiệu. */
    @Test fun aCarServiceThatIsNotReadyIsAskedAgain() {
        fun secondsToConnect(): Int {
            var seconds = 0
            while (sink.state != State.READY && seconds < 60) { sink.connect(); advance(1_000); seconds++ }
            return seconds
        }
        Car.unprepared = true
        sink.connect()
        advance(10)
        assertEquals(State.CONNECTING, sink.state)
        Car.unprepared = false
        assertTrue(secondsToConnect() <= 6)

        Car.last.onServiceDisconnected(null)
        val signals = Car.properties.values.toMap()
        Car.properties.values.clear()
        advance(PrivateCan.RETRY_MS)
        sink.connect()
        advance(10)
        assertEquals("danh sách còn trống thì chưa kết luận được gì", State.CONNECTING, sink.state)
        Car.properties.values += signals
        assertTrue(secondsToConnect() <= 6)

        Car.last.onServiceDisconnected(null)
        advance(PrivateCan.RETRY_MS)
        Car.silent = true
        sink.connect()
        advance(10)
        Car.silent = false
        assertTrue(secondsToConnect() in 25..32)
        sink.show(turn)
        assertEquals(listOf("trạng thái 8", drawn), sent())
    }

    @Test fun refusalTurnsBothOff() {
        connected()
        Car.properties.failure = SecurityException("cấm ghi")
        sink.show(turn)
        advance(200)
        assertEquals(State.MISSING, sink.state)
        assertEquals(State.MISSING, song.state)
        assertEquals("chỉ ghi nhật ký một lần", 1, Regex("cấm ghi").findAll(Diag.text()).count())
    }
}
