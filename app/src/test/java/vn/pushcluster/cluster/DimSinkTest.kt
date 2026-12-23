package vn.pushcluster.cluster

import android.content.Context
import android.os.Looper
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import com.ecarx.xui.adaptapi.util.PlatformFeature
import com.geely.os.diminteraction.GlyDimInteraction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

/** Chạy với ECARX giả; ở đời xe Sunray đã biết, trình tự lệnh mong đợi là của Sunray 1.4.7 (a2.a, c2.p, c2.s). */
@RunWith(RobolectricTestRunner::class)
class DimSinkTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)
    private val turn = NavInfo(Maneuver.RIGHT, 200, "Lê Lợi", 3400, 720)

    @Before fun reset() {
        DimInteraction.calls.clear()
        DimInteraction.available = true
        DimInteraction.failing = null
        PlatformFeature.hudUtf8 = false
    }

    @After fun asBefore() {
        GlyDimInteraction.available = false
        DimInteraction.naviMode = 2
    }

    private fun routes(model: String = "IHU624G") = Routes(context, prefs, Device(model))

    /** Cách đẩy thẳng khi người dùng để tự động. */
    private fun direct(model: String = "IHU624G") = routes(model).run { auto.first { it !== sunray } }.apply { connect() }
    private fun route(route: Route, model: String = UNKNOWN) = routes(model).all.getValue(route)
    private fun calls() = DimInteraction.calls.toList().also { DimInteraction.calls.clear() }
    private fun advance(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))

    private val sunrayStart = listOf(
        "notifyNavigationStatus(2)",
        "updateNavigationInfo(status=2, turn=103, 200 m, còn 3400 m, 720 s, \"Le Loi\")",
        "updateDriveDirection(0)",
    )
    private val sunrayEnd = listOf(
        "updateNavigationInfo(status=0, turn=0, 0 m, còn 0 m, 0 s, \"\")",
        "notifyTurnByTurnStopped()", "notifyNavigationStatus(0)", "updateAddresses(3, [])",
    )
    private val parts = listOf("updateTurnByTurnArrow(103)", "updateDistanceToNextGuidancePoint(200)", "updateNextGuidancePointName(Le Loi)")
    private val noParts = listOf("updateTurnByTurnArrow(0)", "updateDistanceToNextGuidancePoint(0)", "updateNextGuidancePointName()")
    private val trip = listOf("updateDistanceToDestination(3400)", "updateTotalDistanceToDestination(3400)", "updateETA(720)")

    @Test fun showThenClearSendsTheSunraySequence() {
        val sink = direct()
        sink.show(turn)
        assertEquals(sunrayStart, calls())
        assertEquals(ClusterSink.State.READY, sink.state)

        sink.show(turn)
        assertEquals("không đổi thì không gửi lại", emptyList<String>(), calls())

        sink.show(turn.copy(distanceMeters = 150))
        assertEquals(listOf("updateNavigationInfo(status=2, turn=103, 150 m, còn 3400 m, 720 s, \"Le Loi\")", "updateDriveDirection(0)"), calls())

        sink.clear()
        assertEquals(sunrayEnd, calls())
        sink.clear()
        assertEquals("chưa vẽ gì thì không xoá", emptyList<String>(), calls())
    }

    @Test fun unchangedGuidanceIsRepeated() {
        val sink = direct()
        sink.show(turn)
        calls()
        advance(900)
        sink.show(turn)
        assertEquals(emptyList<String>(), calls())
        advance(200)
        sink.show(turn)
        assertEquals("cluster có thể bỏ lỡ lần đầu", sunrayStart.drop(1), calls())
    }

    @Test fun recordsWhatTheClusterActuallyReads() {
        val routes = routes()
        assertTrue(routes.ecarx.fieldsRead.isEmpty())
        routes.all.getValue(Route.CARD).show(turn)
        assertTrue(routes.ecarx.fieldsRead.containsAll(listOf("getNavigationTurnId", "getDistanceToNextGuidancePoint", "getLaneInfo")))
    }

    @Test fun unknownModelsGetEveryKindOfCommand() {
        val sink = direct(UNKNOWN)
        sink.show(turn)
        assertEquals(listOf("notifyTurnByTurnStarted()") + sunrayStart.take(2) + trip + parts + "updateDriveDirection(0)", calls())
        sink.clear()
        assertEquals(noParts + sunrayEnd.take(2) + "notifyNavigationStatus(3)" + sunrayEnd.drop(2), calls())
    }

    @Test fun eachRouteSendsOnlyItsOwnCommands() {
        route(Route.CARD).show(turn)
        assertEquals("đúng như Sunray, dù là đời lạ", sunrayStart, calls())

        val rest = route(Route.PARTS)
        rest.show(turn)
        assertEquals(listOf("notifyNavigationStatus(2)") + parts + "updateDriveDirection(0)", calls())
        rest.clear()
        assertEquals(noParts + sunrayEnd.drop(1), calls())
    }

    /** Lynk & Co và Geely nền FX11 chờ trạng thái 2 lúc bắt đầu, sau đó là 1. */
    @Test fun sessionAnnouncesTheStartOnce() {
        val sink = route(Route.SESSION)
        sink.show(turn)
        assertEquals(listOf("notifyTurnByTurnStarted()") + sunrayStart.take(2) + trip + parts + "updateDriveDirection(0)", calls())
        val guiding = listOf("updateNavigationInfo(status=1, turn=103, 200 m, còn 3400 m, 720 s, \"Le Loi\")") + trip + parts + "updateDriveDirection(0)"
        sink.show(turn)
        assertEquals("đổi trạng thái ngay ở nhịp sau, dù chỉ dẫn chưa đổi", listOf("notifyNavigationStatus(1)") + guiding, calls())
        sink.show(turn)
        assertEquals(emptyList<String>(), calls())
        advance(1_000)
        sink.show(turn)
        assertEquals(guiding, calls())
    }

    @Test fun navigationIsTurnedOnOnlyWhereItIsOff() {
        DimInteraction.naviMode = 1
        val sink = direct(UNKNOWN)
        sink.show(turn)
        assertEquals("đang tắt thì bật lên trước", listOf("switchNaviMode(2)", "notifyTurnByTurnStarted()"), calls().take(2))
        sink.clear()
        calls()
        DimInteraction.naviMode = 3
        sink.show(turn)
        assertEquals("người lái đã chọn mức khác thì để nguyên", "notifyTurnByTurnStarted()", calls().first())

        DimInteraction.naviMode = 1
        direct("IHU624G").show(turn)
        assertEquals("đời xe Sunray đã biết thì làm đúng như Sunray", sunrayStart, calls())
    }

    @Test fun geelyLibraryIsUsedWhereItExists() {
        route(Route.GEELY).show(turn)
        assertEquals(emptyList<String>(), calls())
        GlyDimInteraction.available = true
        route(Route.GEELY).show(turn)
        assertEquals("notifyTurnByTurnStarted()", calls().first())
        direct(UNKNOWN).show(turn)
        assertEquals("tự động thì gửi qua cả hai thư viện", 2, calls().count { it == "notifyTurnByTurnStarted()" })
    }

    @Test fun headUpDisplayOnlyOnIhu623gAmongKnownModels() {
        for (model in listOf("IHU624G", "IHU628G", "IHU634G")) {
            direct(model).show(turn)
            assertFalse(model, calls().any { "updateTurnByTurnArrow" in it || "notifyTurnByTurnStarted" in it })
        }

        val sink = direct("IHU623G")
        sink.show(turn)
        assertEquals(parts, calls().drop(2).dropLast(1))
        prefs.hud = false
        sink.show(turn)
        assertEquals("tắt HUD thì xoá phần đã vẽ", noParts, calls().drop(1).dropLast(1))
    }

    @Test fun headUpDisplayTextFollowsPlatformEncoding() {
        prefs.stripDiacritics = false
        PlatformFeature.hudUtf8 = true
        direct("IHU623G").show(turn)
        assertTrue("updateNextGuidancePointName(Lê Lợi)" in calls())
        PlatformFeature.hudUtf8 = false
        direct("IHU623G").show(turn)
        assertTrue("HUD chỉ hiểu GBK thì luôn bỏ dấu", "updateNextGuidancePointName(Le Loi)" in calls())
    }

    @Test fun longNamesScrollOrAreShortened() {
        val long = turn.copy(text = "Đường Nguyễn Thị Minh Khai nối dài")
        val sink = direct()
        val frames = List(6) { sink.show(long); calls().firstOrNull { it.startsWith("updateNavigationInfo") }?.substringAfter('"')?.dropLast(2) }
        assertEquals(listOf("Duong ", null, null, null, null, "uong N"), frames)

        direct("IHU634G").show(long)
        assertTrue(calls().any { "\"Duong Nguyen \"" in it })

        prefs.fullText = true
        sink.show(long)
        assertTrue(calls().any { "\"Duong Nguyen Thi Minh Khai n...\"" in it })
    }

    @Test fun unknownValuesAreSentLikeSunray() {
        direct("IHU623G").show(NavInfo(Maneuver.UNKNOWN, null, ""))
        val calls = calls()
        assertTrue("updateNavigationInfo(status=2, turn=-1, 0 m, còn 1 m, 0 s, \" \")" in calls)
        assertTrue("updateTurnByTurnArrow(0)" in calls)
    }

    @Test fun reconnectsAfterTheDimServiceRestarts() {
        val sink = direct()
        sink.show(turn)
        calls()
        DimInteraction.last.watcher.onDisConnected()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(ClusterSink.State.CONNECTING, sink.state)
        sink.clear()
        assertEquals("phiên cũ đã mất, không còn gì để xoá", emptyList<String>(), calls())
        sink.show(turn)
        assertEquals("nối lại thì mở phiên mới", sunrayStart, calls())
        assertEquals(ClusterSink.State.READY, sink.state)
    }

    @Test fun waitsUntilTheDimServiceIsReady() {
        DimInteraction.available = false
        val sink = direct()
        sink.show(turn)
        assertEquals(ClusterSink.State.CONNECTING, sink.state)
        assertEquals(emptyList<String>(), calls())
        DimInteraction.available = true
        sink.show(turn)
        assertEquals(3, calls().size)
    }

    @Test fun oneFailingCommandDoesNotLeaveTheArrowStuck() {
        val sink = direct("IHU623G")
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

    @Test fun whatTheClusterAsksIsLoggedOnlyWhileListening() {
        val link = routes().ecarx
        link.listen(true)
        link.connect()
        val dim = DimInteraction.last
        dim.callback.onDoInteractionAction(35, null)
        assertTrue(Diag.text(), "Cluster gọi: onDoInteractionAction(35)" in Diag.text())
        link.listen(false)
        assertNull(dim.callback)
    }

    private companion object {
        /** Đời xe không có trong mã của app. */
        const val UNKNOWN = "IHU999G"
    }
}
