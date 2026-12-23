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

    @Test fun eachKindOfSignalHasItsOwnNumbers() {
        app.probe.start()
        advance(ClusterProbe.TURN_MS - 1)
        val card = calls()
        assertTrue(card.contains("updateNavigationInfo(status=2, turn=103, 199 m, còn 12500 m, 1500 s, \"KIEU 1\")"))
        assertTrue(card.contains("updateNavigationInfo(status=2, turn=103, 194 m, còn 12500 m, 1500 s, \"KIEU 1\")"))
        assertFalse(card.any { "updateTurnByTurnArrow" in it })

        advance(ClusterProbe.TURN_MS)
        val hud = calls()
        assertTrue(hud.containsAll(listOf("updateTurnByTurnArrow(102)", "updateDistanceToNextGuidancePoint(293)", "updateNextGuidancePointName(KIEU 2)")))
        assertFalse(hud.any { "updateNavigationInfo" in it })

        app.probe.stop()
        assertTrue("dừng thì xoá sạch", calls().containsAll(listOf("notifyTurnByTurnStopped()", "notifyNavigationStatus(0)")))
        advance(10_000)
        assertEquals(emptyList<String>(), calls())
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

    @Test fun lettersCoverEverySecondaryScreen() {
        assertEquals(0, app.display.showGrid())
        ShadowDisplayManager.addDisplay("w1920dp-h720dp-mdpi")
        ShadowDisplayManager.addDisplay("w800dp-h480dp-mdpi")
        app.probe.start()
        assertEquals(2, app.probe.screens)
        assertEquals(2, app.display.screens().count { it.displayId != Display.DEFAULT_DISPLAY })
        assertEquals(listOf("1A", "1I", "2A", "2I"), app.display.spots().keys.filter { it.endsWith("A") || it.endsWith("I") })
    }

    @Test fun chosenSpotShowsTheArrow() {
        assertEquals(ClusterSink.State.MISSING, app.display.state)
        ShadowDisplayManager.addDisplay("w1920dp-h720dp-mdpi")
        app.prefs.spot = app.display.spots().getValue("1F")
        assertEquals(ClusterSink.State.READY, app.display.state)
        app.controller.show(NavInfo(Maneuver.LEFT, 100, "Lê Lợi"))
        assertSame(app.display, app.controller.active)
        app.controller.clear()

        app.prefs.spot = DisplaySink.Spot("đã rút", 0)
        assertEquals("màn hình không còn thì chờ", ClusterSink.State.CONNECTING, app.display.state)
    }
}
