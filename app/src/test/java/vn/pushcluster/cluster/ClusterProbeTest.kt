package vn.pushcluster.cluster

import android.os.Looper
import android.view.Display
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDisplayManager
import vn.pushcluster.app
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ClusterProbeTest {
    private val app = RuntimeEnvironment.getApplication().app

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun calls() = DimInteraction.calls.toList().also { DimInteraction.calls.clear() }

    @Before fun reset() = DimInteraction.calls.clear()
    @After fun stop() = app.probe.stop()

    @Test fun eachRouteTakesItsTurnWithItsOwnFirstDigit() {
        app.probe.start()
        assertEquals("chỉ có ECARX thì dò ba cách", listOf(Route.CARD, Route.PARTS, Route.SESSION), app.probe.ready())
        for (route in listOf(Route.CARD, Route.PARTS, Route.SESSION, Route.CARD)) {
            assertEquals(route, app.probe.current)
            assertFalse("nhịp đầu chỉ để cách trước đóng xong", calls().any { "KIEU" in it })
            advance(ClusterProbe.TURN_MS - 1)
            val calls = calls()
            val meters = calls.filter { "updateNavigationInfo(status=2" in it || "updateNavigationInfo(status=1" in it || "NextGuidancePoint(" in it }
                .mapNotNull { Regex("""(\d+) m|Point\((\d+)\)""").find(it)?.groupValues?.drop(1)?.first(String::isNotEmpty)?.toInt() }.filter { it > 0 }
            assertTrue("$route: $meters", meters.size >= 5 && meters.toSet().size == 5)
            assertTrue("$route: $meters", meters.all { it.toString().first().digitToInt() == route.number })
            assertTrue("$route", calls.any { "KIEU ${route.number}" in it })
            assertEquals("số lẻ rẽ phải, số chẵn rẽ trái", route.number % 2 == 1, calls.any { "103" in it })
            advance(1)
        }
        advance(ClusterProbe.STEP_MS)
        calls()

        app.probe.stop()
        assertNull(app.probe.current)
        assertTrue("dừng thì xoá sạch", calls().containsAll(listOf("notifyTurnByTurnStopped()", "notifyNavigationStatus(0)")))
        advance(10_000)
        assertEquals(emptyList<String>(), calls())
    }

    @Test fun aProbeCutShortIsErasedAtTheNextStart() {
        app.probe.start()
        advance(ClusterProbe.TURN_MS + ClusterProbe.STEP_MS)
        assertEquals(Route.PARTS, app.probe.current)
        val left = app.prefs.drawing
        app.probe.stop()
        assertNull("dừng bình thường thì không còn gì để xoá", app.prefs.drawing)
        calls()

        app.prefs.drawing = left // như khi app bị tắt ngang lúc đang dò
        ClusterController(app.prefs, app.routes.all, app.routes.auto).eraseLeftover()
        advance(2_000)
        assertTrue(calls().contains("notifyNavigationStatus(0)"))
        assertNull(app.prefs.drawing)
    }

    @Test fun stopsByItselfWhenForgotten() {
        val turn = NavInfo(Maneuver.LEFT, 100, "Lê Lợi")
        app.controller.show(turn)
        app.probe.start()
        assertNull(app.controller.shown)
        advance(ClusterProbe.LIMIT_MS)
        assertFalse(app.probe.running)
        assertEquals("trả cluster lại cho dẫn đường thật", turn, app.controller.shown)
    }

    @Test fun nothingToTryUntilTheClusterConnects() {
        DimInteraction.available = false
        try {
            app.probe.start()
            assertNull(app.probe.current)
        } finally { DimInteraction.available = true }
        advance(ClusterProbe.STEP_MS)
        assertEquals("nối được thì bắt đầu ngay", Route.CARD, app.probe.current)
    }

    @Test fun lettersCoverEverySecondaryScreen() {
        val display = app.routes.display
        assertEquals(0, display.showGrid())
        ShadowDisplayManager.addDisplay("w1920dp-h720dp-mdpi")
        ShadowDisplayManager.addDisplay("w800dp-h480dp-mdpi")
        app.probe.start()
        assertEquals(2, app.probe.screens)
        assertEquals(2, display.screens().count { it.displayId != Display.DEFAULT_DISPLAY })
        assertEquals(listOf("1A", "1I", "2A", "2I"), display.spots().keys.filter { it.endsWith("A") || it.endsWith("I") })
    }

    @Test fun chosenSpotShowsTheArrow() {
        val display = app.routes.display
        assertEquals(ClusterSink.State.MISSING, display.state)
        ShadowDisplayManager.addDisplay("w1920dp-h720dp-mdpi")
        app.prefs.spot = display.spots().getValue("1F")
        app.prefs.route = Route.SCREEN
        assertEquals(ClusterSink.State.READY, display.state)
        app.controller.show(NavInfo(Maneuver.LEFT, 100, "Lê Lợi"))
        assertSame(display, app.controller.active)
        app.controller.clear()

        app.prefs.spot = DisplaySink.Spot("đã rút", 0)
        assertEquals("màn hình không còn thì chờ", ClusterSink.State.CONNECTING, display.state)
    }
}
