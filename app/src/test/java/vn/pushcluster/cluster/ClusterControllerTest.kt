package vn.pushcluster.cluster

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.BuildConfig
import vn.pushcluster.Prefs
import vn.pushcluster.cluster.ClusterSink.State
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ClusterControllerTest {
    private val prefs = Prefs(RuntimeEnvironment.getApplication())
    private val ecarx = FakeSink("ecarx")
    private val sunray = FakeSink("sunray")
    private val display = FakeSink("display", State.MISSING)
    private val controller = ClusterController(prefs, ecarx, sunray, display)
    private val preferred = if (BuildConfig.SYSTEM_UID) ecarx else sunray
    private val fallback = if (BuildConfig.SYSTEM_UID) sunray else ecarx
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
        advance(2_500)
        assertNull("chờ đường ưu tiên kết nối", controller.active)
        advance(1_000)
        assertSame(fallback, controller.active)

        preferred.state = State.READY
        advance(500)
        assertSame("đường ưu tiên sống lại thì quay về", preferred, controller.active)
        assertEquals("đường cũ phải tự xoá phần đã vẽ", 1, fallback.clears)

        preferred.state = State.MISSING
        controller.refresh()
        assertSame("không có thì chuyển ngay", fallback, controller.active)
    }

    @Test fun chosenRouteIsNeverReplaced() {
        for ((route, chosen, other) in listOf(Triple(Prefs.Route.ECARX, ecarx, sunray), Triple(Prefs.Route.SUNRAY, sunray, ecarx))) {
            prefs.route = route
            chosen.state = State.MISSING
            controller.show(turn)
            advance(5_000)
            assertNull(controller.active)
            chosen.state = State.READY
            advance(500)
            assertSame(chosen, controller.active)
            controller.clear()
            assertEquals(emptyList<NavInfo>(), other.shown.also { chosen.shown.clear() })
        }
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
        assertEquals(90, preferred.shown.last().distanceMeters)
    }

    @Test fun spotChosenByTheUserWins() {
        display.state = State.READY
        controller.show(turn)
        assertSame(display, controller.active)
        prefs.route = Prefs.Route.ECARX
        controller.refresh()
        assertSame("trừ khi người dùng ép một đường khác", ecarx, controller.active)
    }

    private fun <T> List<T>.distinctUntilChanged() = filterIndexed { i, value -> i == 0 || this[i - 1] != value }

    private class FakeSink(override val title: String, override var state: State = State.READY) : ClusterSink {
        val shown = mutableListOf<NavInfo>()
        var clears = 0
        override fun connect() = Unit
        override fun show(info: NavInfo) { shown += info }
        override fun clear() { clears++ }
        override fun disconnect() = Unit
    }
}
