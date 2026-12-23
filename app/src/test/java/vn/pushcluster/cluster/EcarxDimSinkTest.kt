package vn.pushcluster.cluster

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import com.ecarx.xui.adaptapi.util.PlatformFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/** Chạy với ECARX giả; trình tự lệnh mong đợi là trình tự của Sunray 1.4.7 (a2.a, c2.p, c2.s). */
@RunWith(RobolectricTestRunner::class)
class EcarxDimSinkTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)
    private val turn = NavInfo(Maneuver.RIGHT, 200, "Lê Lợi", 3400, 720)

    @Before fun reset() {
        DimInteraction.calls.clear()
        DimInteraction.available = true
        DimInteraction.failing = null
        PlatformFeature.hudUtf8 = false
    }

    private fun sink(model: String = "IHU624G") = EcarxDimSink(context, prefs, Device(model))
    private fun calls() = DimInteraction.calls.toList().also { DimInteraction.calls.clear() }

    @Test fun showThenClearSendsTheSunraySequence() {
        val sink = sink()
        sink.show(turn)
        assertEquals(
            listOf(
                "notifyNavigationStatus(2)",
                "updateNavigationInfo(status=2, turn=103, 200 m, còn 3400 m, 720 s, \"Le Loi\")",
                "updateDriveDirection(0)",
            ),
            calls(),
        )
        assertEquals(ClusterSink.State.READY, sink.state)

        sink.show(turn)
        assertEquals("không đổi thì không gửi lại", emptyList<String>(), calls())

        sink.show(turn.copy(distanceMeters = 150))
        assertEquals(listOf("updateNavigationInfo(status=2, turn=103, 150 m, còn 3400 m, 720 s, \"Le Loi\")", "updateDriveDirection(0)"), calls())

        sink.clear()
        val cleared = listOf(
            "updateNavigationInfo(status=0, turn=0, 0 m, còn 0 m, 0 s, \"\")",
            "notifyTurnByTurnStopped()", "notifyNavigationStatus(0)", "updateAddresses(3, [])",
        )
        assertEquals(cleared, calls())
        sink.clear()
        assertEquals("chưa vẽ gì thì không xoá", emptyList<String>(), calls())
    }

    @Test fun unchangedGuidanceIsRepeated() {
        val sink = sink()
        sink.show(turn)
        val first = calls()
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 1_900)
        sink.show(turn)
        assertEquals(emptyList<String>(), calls())
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 200)
        sink.show(turn)
        assertEquals("cluster có thể bỏ lỡ lần đầu", first.drop(1), calls())
    }

    @Test fun recordsWhatTheClusterActuallyReads() {
        val sink = sink()
        assertTrue(sink.fieldsRead.isEmpty())
        sink.show(turn)
        assertTrue(sink.fieldsRead.containsAll(listOf("getNavigationTurnId", "getDistanceToNextGuidancePoint", "getLaneInfo")))
    }

    /** Xe của người dùng đầu tiên là IHU689G, Sunray 1.4.7 chưa biết đời này. */
    @Test fun unknownModelsGetEveryKindOfCommand() {
        sink("IHU689G").show(turn)
        assertEquals(
            listOf(
                "notifyNavigationStatus(2)",
                "notifyTurnByTurnStarted()",
                "updateNavigationInfo(status=2, turn=103, 200 m, còn 3400 m, 720 s, \"Le Loi\")",
                "updateTurnByTurnArrow(103)", "updateDistanceToNextGuidancePoint(200)", "updateNextGuidancePointName(Le Loi)",
                "updateDriveDirection(0)",
            ),
            calls(),
        )
    }

    @Test fun probeSendsOneKindAtATime() {
        val sink = sink("IHU689G")
        sink.push(card = turn, hud = null)
        assertFalse(calls().any { "updateTurnByTurnArrow" in it })
        sink.push(card = null, hud = turn.copy(maneuver = Maneuver.LEFT))
        assertEquals(
            listOf("updateTurnByTurnArrow(102)", "updateDistanceToNextGuidancePoint(200)", "updateNextGuidancePointName(Le Loi)", "updateDriveDirection(0)"),
            calls(),
        )
    }

    @Test fun headUpDisplayOnlyOnIhu623gAmongKnownModels() {
        for (model in listOf("IHU624G", "IHU628G", "IHU634G")) {
            sink(model).show(turn)
            assertFalse(model, calls().any { "updateTurnByTurnArrow" in it || "notifyTurnByTurnStarted" in it })
        }

        val sink = sink("IHU623G")
        sink.show(turn)
        assertEquals(
            listOf("updateTurnByTurnArrow(103)", "updateDistanceToNextGuidancePoint(200)", "updateNextGuidancePointName(Le Loi)"),
            calls().drop(2).dropLast(1),
        )
        prefs.hud = false
        sink.show(turn)
        assertEquals(
            "tắt HUD thì xoá phần đã vẽ",
            listOf("updateTurnByTurnArrow(0)", "updateDistanceToNextGuidancePoint(0)", "updateNextGuidancePointName()"),
            calls().drop(1).dropLast(1),
        )
    }

    @Test fun headUpDisplayTextFollowsPlatformEncoding() {
        prefs.stripDiacritics = false
        PlatformFeature.hudUtf8 = true
        sink("IHU623G").show(turn)
        assertTrue("updateNextGuidancePointName(Lê Lợi)" in calls())
        PlatformFeature.hudUtf8 = false
        sink("IHU623G").show(turn)
        assertTrue("HUD chỉ hiểu GBK thì luôn bỏ dấu", "updateNextGuidancePointName(Le Loi)" in calls())
    }

    @Test fun longNamesScrollOrAreShortened() {
        val long = turn.copy(text = "Đường Nguyễn Thị Minh Khai nối dài")
        val sink = sink()
        val frames = List(6) { sink.show(long); calls().firstOrNull { it.startsWith("updateNavigationInfo") }?.substringAfter('"')?.dropLast(2) }
        assertEquals(listOf("Duong ", null, null, null, null, "uong N"), frames)

        val wide = sink("IHU634G")
        wide.show(long)
        assertTrue(calls().any { "\"Duong Nguyen \"" in it })

        prefs.fullText = true
        sink.show(long)
        assertTrue(calls().any { "\"Duong Nguyen Thi Minh Khai n...\"" in it })
    }

    @Test fun unknownValuesAreSentLikeSunray() {
        sink("IHU623G").show(NavInfo(Maneuver.UNKNOWN, null, ""))
        val calls = calls()
        assertTrue("updateNavigationInfo(status=2, turn=-1, 0 m, còn 1 m, 0 s, \" \")" in calls)
        assertTrue("updateTurnByTurnArrow(0)" in calls)
    }

    @Test fun reconnectsAfterTheDimServiceRestarts() {
        val sink = sink()
        sink.show(turn)
        calls()
        DimInteraction.last.watcher.onDisConnected()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(ClusterSink.State.CONNECTING, sink.state)
        sink.show(turn)
        assertEquals("nối lại thì mở phiên mới", "notifyNavigationStatus(2)", calls().first())
        assertEquals(ClusterSink.State.READY, sink.state)
    }

    @Test fun waitsUntilTheDimServiceIsReady() {
        DimInteraction.available = false
        val sink = sink()
        sink.show(turn)
        assertEquals(ClusterSink.State.CONNECTING, sink.state)
        assertEquals(emptyList<String>(), calls())
        DimInteraction.available = true
        sink.show(turn)
        assertEquals(3, calls().size)
    }

    @Test fun oneFailingCommandDoesNotLeaveTheArrowStuck() {
        val sink = sink("IHU623G")
        sink.show(turn)
        calls()
        DimInteraction.failing = "updateTurnByTurnArrow"
        sink.clear()
        assertTrue(calls().containsAll(listOf("notifyTurnByTurnStopped()", "notifyNavigationStatus(0)")))

        DimInteraction.failing = "updateNavigationInfo"
        sink.show(turn)
        assertEquals("lệnh chính lỗi thì coi như mất kết nối", ClusterSink.State.CONNECTING, sink.state)
        DimInteraction.failing = null
        calls()
        sink.show(turn)
        assertEquals("notifyNavigationStatus(2)", calls().first())
    }
}
