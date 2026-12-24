package vn.pushcluster.cluster

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import vn.pushcluster.Prefs
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ClusterControllerTest {
    private val prefs = Prefs(RuntimeEnvironment.getApplication())
    private val preferred = FakeSink("đẩy thẳng")
    private val fallback = FakeSink("Sunray")
    private val card = FakeSink("gói dẫn đường")
    private val controller = ClusterController(prefs, mapOf(Route.CARD to card, Route.SUNRAY to fallback), listOf(preferred, fallback))
    private val turn = NavInfo(Maneuver.LEFT, 100, "Lê Lợi")

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun ticksWhileGuidingAndStopsAfterwards() {
        controller.show(turn)
        advance(2_000)
        assertSame(preferred, controller.active)
        assertEquals("một lần ngay lập tức rồi mỗi nửa giây", 5, preferred.shown.size)
        assertEquals(emptyList<NavInfo>(), fallback.shown)

        controller.clear()
        assertNull(controller.active)
        assertEquals(1, preferred.clears)
        advance(5_000)
        assertEquals("hết dẫn đường thì ngừng nhịp", 5, preferred.shown.size)
    }

    @Test fun fallsBackWhenThePreferredSinkIsMissingOrTooSlow() {
        preferred.state = State.CONNECTING
        controller.show(turn)
        advance(9_500)
        assertNull("chờ đường ưu tiên kết nối", controller.active)
        advance(500)
        assertSame(fallback, controller.active)

        preferred.state = State.READY
        advance(500)
        assertSame("đường ưu tiên sống lại thì quay về", preferred, controller.active)
        assertEquals("đường cũ phải tự xoá phần đã vẽ", 1, fallback.clears)

        preferred.state = State.MISSING
        controller.refresh()
        assertSame("không có thì chuyển ngay", fallback, controller.active)
    }

    /** Dịch vụ xe khởi động lại thì mọi đường qua nó đều hỏng vài giây, nên đổi đường cũng vô ích. */
    @Test fun aLostRouteIsGivenTimeToComeBack() {
        controller.show(turn)
        advance(60_000)
        preferred.state = State.CONNECTING
        advance(9_000)
        assertNull(controller.active)
        assertEquals(emptyList<NavInfo>(), fallback.shown)
        preferred.state = State.READY
        advance(500)
        assertSame(preferred, controller.active)

        preferred.state = State.CONNECTING
        advance(10_500)
        assertSame("mất hẳn thì mới đổi", fallback, controller.active)
        advance(30_000)
        assertSame(fallback, controller.active)
    }

    @Test fun chosenRouteIsNeverReplaced() {
        for ((route, chosen) in listOf(Route.CARD to card, Route.SUNRAY to fallback)) {
            prefs.route = route
            chosen.state = State.MISSING
            controller.show(turn)
            advance(5_000)
            assertNull(controller.active)
            chosen.state = State.READY
            advance(500)
            assertSame(chosen, controller.active)
            controller.clear()
        }
        assertEquals(emptyList<NavInfo>(), preferred.shown)
    }

    @Test fun guidanceIsReopenedAfterTheCarSlept() {
        controller.show(turn)
        advance(2_000)
        assertEquals(0, preferred.clears)
        ShadowSystemClock.simulateDeepSleep(Duration.ofHours(8))
        advance(500)
        assertEquals("cụm đồng hồ đã quên phiên cũ", 1, preferred.clears)
        assertSame(preferred, controller.active)
        val sent = preferred.shown.size
        advance(500)
        assertEquals("chỉ mở lại một lần", 1, preferred.clears)
        assertEquals(sent + 1, preferred.shown.size)

        controller.restart()
        assertEquals("xe báo vừa mở", 2, preferred.clears)
        advance(500)
        assertEquals(sent + 2, preferred.shown.size)
    }

    /** Lời kết của phiên cũ được gửi dần; phiên mới mở ngay thì bị lời kết đó đóng mất. */
    @Test fun newSessionWaitsForTheOldOneToClose() {
        preferred.state = State.MISSING
        controller.show(turn)
        assertEquals("chưa có gì để chờ", 1, fallback.shown.size)
        preferred.state = State.READY
        controller.refresh()
        assertEquals(1, fallback.clears)
        controller.show(turn.copy(distanceMeters = 90))
        assertEquals("vừa đổi đường", emptyList<NavInfo>(), preferred.shown)
        advance(500)
        assertEquals(listOf(90), preferred.shown.map { it.distanceMeters })

        controller.clear()
        controller.show(turn.copy(distanceMeters = 80))
        assertEquals("vừa hết dẫn đường đã có chuyến mới", 1, preferred.shown.size)
        advance(500)
        assertEquals(80, preferred.shown.last().distanceMeters)
    }

    @Test fun guidanceLeftBehindByACrashIsErasedAtTheNextStart() {
        controller.show(turn)
        assertEquals("app chết ở đây thì mũi tên còn nằm trên cluster", preferred.title, prefs.drawing)

        val sink = FakeSink(preferred.title, State.CONNECTING)
        val next = ClusterController(prefs, emptyMap(), listOf(sink))
        next.eraseLeftover()
        advance(2_000)
        assertEquals("chờ cluster kết nối", emptyList<NavInfo>(), sink.shown)
        sink.state = State.READY
        advance(1_000)
        assertEquals(listOf(null), sink.shown.map { it.distanceMeters })
        assertEquals(1, sink.clears)
        assertNull(next.active)
        assertNull(prefs.drawing)

        next.eraseLeftover()
        advance(1_000)
        assertEquals("xoá rồi thì thôi", 1, sink.shown.size)
    }

    @Test fun leftoverNeverHidesRealGuidance() {
        prefs.drawing = preferred.title
        preferred.state = State.CONNECTING
        controller.eraseLeftover()
        assertNull("màn hình của app không hiện chỉ dẫn trống", controller.shown)
        controller.show(turn)
        preferred.state = State.READY
        advance(70_000)
        assertEquals(setOf(turn), preferred.shown.toSet())
        assertSame(preferred, controller.active)
    }

    @Test fun guidanceThatEndsWhileDisconnectedIsErasedLater() {
        controller.show(turn)
        preferred.state = State.CONNECTING
        controller.clear()
        val sent = preferred.shown.size
        advance(5_000)
        assertEquals(sent, preferred.shown.size)
        assertEquals("đường khác không xoá hộ được", emptyList<NavInfo>(), fallback.shown)
        preferred.state = State.READY
        advance(1_000)
        assertEquals("nối lại được thì mở phiên trống rồi đóng", sent + 1, preferred.shown.size)
        assertEquals(2, preferred.clears)
        assertNull(prefs.drawing)
    }

    @Test fun leftoverOfARemovedRouteIsIgnored() {
        prefs.drawing = "đường của bản cũ"
        controller.eraseLeftover()
        advance(5_000)
        assertEquals(emptyList<NavInfo>(), preferred.shown + fallback.shown)
    }

    @Test fun listenersHearAboutEveryChange() {
        var heard = 0
        val listener: () -> Unit = { heard++ }
        controller.listeners += listener
        controller.show(turn)
        assertTrue(heard > 0)
        controller.listeners -= listener
        heard = 0
        controller.clear()
        assertEquals(0, heard)
    }

    @Test fun testPatternOverridesGuidanceForAWhile() {
        val pattern = NavInfo(Maneuver.ARRIVE, 250, "Thử")
        prefs.enabled = false
        controller.show(turn)
        assertNull("đang tắt thì không đẩy", controller.active)

        controller.test(pattern)
        assertEquals("nút thử vẫn chạy khi đang tắt", pattern, preferred.shown.last())
        assertEquals(Maneuver.ARRIVE, controller.testing)
        advance(ClusterController.TEST_MS)
        assertNull(controller.active)
        assertNull(controller.testing)
        assertEquals(1, preferred.clears)

        prefs.enabled = true
        controller.refresh()
        advance(500)
        assertEquals("bật lại thì đẩy tiếp chỉ dẫn hiện tại", turn, preferred.shown.last())
    }

    @Test fun testPatternMovesLikeARealTripAndCanBeStopped() {
        controller.test(NavInfo(Maneuver.LEFT, 30, "Thử", remainingMeters = 1000))
        advance(3_500)
        assertEquals("đến nơi rẽ thì bắt đầu lại", listOf(30, 20, 10, 30), preferred.shown.map { it.distanceMeters }.distinctUntilChanged())
        assertEquals(1000 - 20, preferred.shown.minOf { it.remainingMeters!! })
        controller.test(null)
        assertNull(controller.active)
        val sent = preferred.shown.size
        advance(ClusterController.TEST_MS)
        assertEquals(sent, preferred.shown.size)
    }

    @Test fun probeTakesTheClusterOverAndGivesItBack() {
        controller.show(turn)
        controller.paused = true
        assertNull(controller.active)
        assertEquals("nhường thì phải xoá phần đã vẽ", 1, preferred.clears)
        controller.show(turn.copy(distanceMeters = 90))
        assertNull("chỉ dẫn mới không chen vào lúc đang dò", controller.active)
        controller.paused = false
        assertEquals("chờ bên dò đóng xong", 100, preferred.shown.last().distanceMeters)
        advance(500)
        assertEquals(90, preferred.shown.last().distanceMeters)
    }

    private fun <T> List<T>.distinctUntilChanged() = filterIndexed { i, value -> i == 0 || this[i - 1] != value }

    private class FakeSink(override val title: String, override var state: State = State.READY) : ClusterSink {
        val shown = mutableListOf<NavInfo>()
        var clears = 0
        override fun connect() = Unit
        override fun show(info: NavInfo) { shown += info }
        override fun clear() { clears++ }
    }
}
