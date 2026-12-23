package vn.pushcluster.gmaps

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.app
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.io.File

/** Cả chuỗi: thông báo Android thật → listener → parser → bộ điều phối → lệnh gửi tới ECARX giả. */
@RunWith(RobolectricTestRunner::class)
class GoogleMapsListenerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val app = context.app
    private val listener = Robolectric.setupService(GoogleMapsListener::class.java)

    @Before fun reset() {
        DimInteraction.calls.clear()
        app.prefs.route = Prefs.Route.ECARX
    }

    private fun icon(name: String): Bitmap = BitmapFactory.decodeFile(File("src/main/assets/maneuvers/$name.png").path)

    private fun builder(vararg lines: String) = Notification.Builder(context, "nav").setSmallIcon(android.R.drawable.ic_menu_directions).setOngoing(true).apply {
        lines.getOrNull(0)?.let(::setContentTitle)
        lines.getOrNull(1)?.let(::setContentText)
        lines.getOrNull(2)?.let(::setSubText)
    }

    @Suppress("DEPRECATION")
    private fun sbn(n: Notification, pkg: String = GoogleMapsListener.GOOGLE_MAPS, id: Int = 1) =
        StatusBarNotification(pkg, pkg, id, null, 10_001, 1, 0, n, Process.myUserHandle(), 0)

    @Test fun guidanceReachesTheClusterAndIsCleared() {
        val posted = sbn(builder("200 m", "Nguyễn Trãi về phía Lê Lợi", "12 phút · 3,4 km · 14:12").setLargeIcon(icon("turn_left")).build())
        listener.onNotificationPosted(posted)
        assertEquals(NavInfo(Maneuver.LEFT, 200, "Nguyễn Trãi", 3400, 720), app.controller.shown)
        assertEquals("updateNavigationInfo(status=2, turn=102, 200 m, còn 3400 m, 720 s, \"Nguyen\")", DimInteraction.calls[1])

        listener.onNotificationPosted(sbn(builder("Đang định tuyến lại…").build()))
        assertEquals("câu trạng thái của đúng thông báo dẫn đường vẫn hiện", "Đang định tuyến lại…", app.controller.shown?.text)

        listener.onNotificationRemoved(posted)
        assertNull(app.controller.shown)
        assertEquals("updateAddresses(3, [])", DimInteraction.calls.last())
    }

    @Test fun olderMapsWithCustomLayout() {
        val views = RemoteViews(context.packageName, android.R.layout.activity_list_item).apply {
            setImageViewBitmap(android.R.id.icon, icon("turn_slight_right"))
            setTextViewText(android.R.id.text1, "1,2 km - Võ Văn Kiệt\n25 phút · 18 km")
        }
        listener.onNotificationPosted(sbn(builder().setCustomContentView(views).build()))
        assertEquals(NavInfo(Maneuver.SLIGHT_RIGHT, 1200, "Võ Văn Kiệt", 18_000, 1500), app.controller.shown)
    }

    @Test fun otherNotificationsAreIgnored() {
        val guidance = builder("200 m", "Rẽ phải vào Lê Lợi").build()
        listener.onNotificationPosted(sbn(guidance, pkg = "com.example.chat"))
        listener.onNotificationPosted(sbn(builder("200 m", "Rẽ phải vào Lê Lợi").setOngoing(false).build()))
        listener.onNotificationPosted(sbn(builder("Đang chia sẻ vị trí của bạn", "Nhấn để xem").setLargeIcon(icon("destination")).build()))
        assertNull(app.controller.shown)

        listener.onNotificationPosted(sbn(guidance, id = 1))
        listener.onNotificationPosted(sbn(builder("Đang chia sẻ vị trí của bạn", "Nhấn để xem").build(), id = 2))
        listener.onNotificationRemoved(sbn(builder("Đang chia sẻ vị trí của bạn").build(), id = 2))
        assertEquals("thông báo khác của Google Maps không chen ngang", Maneuver.RIGHT, app.controller.shown?.maneuver)
    }

    @Test fun staleGuidanceIsClearedWhenTheNextUpdateCannotBeShown() {
        val guidance = builder("200 m", "Rẽ phải vào Lê Lợi")
        val unreadable = object : CharSequence by "" {
            override fun toString(): String = throw IllegalStateException("hỏng")
        }
        val updates = mapOf(
            "chỉ còn tóm tắt chuyến đi" to builder("12 phút · 3,4 km · 14:12"),
            "không còn là thông báo thường trực" to builder("100 m", "Lê Lợi").setOngoing(false),
            "đọc bị lỗi" to builder("100 m").setContentText(unreadable),
        )
        for ((what, update) in updates) {
            listener.onNotificationPosted(sbn(guidance.build()))
            assertEquals(Maneuver.RIGHT, app.controller.shown?.maneuver)
            listener.onNotificationPosted(sbn(update.build()))
            assertNull(what, app.controller.shown)
        }
    }

    @Test fun fullStorageDoesNotStopGuidance() {
        File(context.filesDir, "icons").writeText("chiếm chỗ của thư mục")
        listener.onNotificationPosted(sbn(builder("200 m", "Lê Lợi").setLargeIcon(icon("turn_left")).build()))
        assertEquals(NavInfo(Maneuver.LEFT, 200, "Lê Lợi"), app.controller.shown)
        assertEquals(emptyList<IconMemory.Entry>(), app.icons.entries())
    }

    @Test fun userCanCorrectAnIcon() {
        val post = { listener.onNotificationPosted(sbn(builder("200 m", "Lê Lợi").setLargeIcon(icon("turn_left")).build())) }
        post()
        val seen = app.icons.entries().single()
        assertEquals("Rẽ trái", seen.detected)
        app.icons.choose(seen.id, Maneuver.UTURN_LEFT)
        post()
        assertEquals(Maneuver.UTURN_LEFT, app.controller.shown?.maneuver)
        app.icons.choose(seen.id, null)
        post()
        assertEquals(Maneuver.LEFT, app.controller.shown?.maneuver)
    }

    @Test fun unreadableNotificationIsLoggedVerbatim() {
        listener.onNotificationPosted(sbn(builder("Định dạng lạ", "không có khoảng cách").build()))
        assertNull(app.controller.shown)
        assert("[Định dạng lạ, không có khoảng cách]" in Diag.text()) { Diag.text() }
    }
}
