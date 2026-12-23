package vn.pushcluster.ui

import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.cluster.ClusterProbe
import vn.pushcluster.cluster.Route
import vn.pushcluster.nav.Maneuver
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ProbeActivityTest {
    private val app = RuntimeEnvironment.getApplication().app
    private val screen = Robolectric.buildActivity(ProbeActivity::class.java).setup()
    private val activity = screen.get()

    private fun text(id: Int) = activity.requireViewById<TextView>(id).text.toString()
    private fun numbers() = activity.requireViewById<LinearLayout>(R.id.numbers).run { List(childCount) { getChildAt(it) as Button } }

    @Test fun tappingTheDigitSettlesTheRoute() {
        assertTrue(app.probe.running)
        assertEquals(listOf("1", "2", "3"), numbers().map { it.text.toString() })
        assertTrue(text(R.id.probe_state), "kiểu 1" in text(R.id.probe_state))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ClusterProbe.TURN_MS))
        assertTrue(text(R.id.probe_state), "kiểu 2" in text(R.id.probe_state))

        numbers()[2].performClick()
        assertEquals(Route.SESSION, app.prefs.route)
        assertFalse("chốt rồi thì thôi phát lần lượt", app.probe.running)
        assertEquals("cho xem thử bằng đúng kiểu đã chốt", app.routes.all[Route.SESSION], app.controller.active)
        assertEquals(Maneuver.RIGHT, app.controller.testing)
        assertTrue(text(R.id.probe_result), "Đã chốt kiểu 3" in text(R.id.probe_result))
        assertTrue(app.probe.answer!!.startsWith("3"))
    }

    @Test fun seeingNothingAsksAboutTheBuiltInMap() {
        activity.requireViewById<Button>(R.id.seen_nothing).performClick()
        ShadowAlertDialog.getLatestAlertDialog().listView.let { it.performItemClick(it.getChildAt(1), 1, 1) }
        assertTrue(text(R.id.probe_result), "đang tắt trong cấu hình xe" in text(R.id.probe_result))
        assertEquals("không thấy gì; bản đồ cài sẵn của xe: Không hiện gì", app.probe.answer)
        assertEquals(Route.AUTO, app.prefs.route)
        assertTrue("vẫn phát để người dùng thử thêm", app.probe.running)
        screen.stop()
        assertFalse("rời trang là ngừng", app.probe.running)
    }
}
