package vn.pushcluster.gmaps

import android.app.Notification
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.Diag
import vn.pushcluster.app
import vn.pushcluster.cluster.Route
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
        app.prefs.route = Route.CARD
    }

    private fun icon(name: String): Bitmap = BitmapFactory.decodeFile(File("src/main/assets/maneuvers/$name.png").path)

    private fun builder(vararg lines: String) = Notification.Builder(context, "nav").setSmallIcon(android.R.drawable.ic_menu_directions).setOngoing(true).apply {
        lines.getOrNull(0)?.let(::setContentTitle)
        lines.getOrNull(1)?.let(::setContentText)
        lines.getOrNull(2)?.let(::setSubText)
    }

    @Suppress("DEPRECATION")
    private fun sbn(n: Notification, pkg: String = MapsApps.OFFICIAL, id: Int = 1) =
        StatusBarNotification(pkg, pkg, id, null, 10_001, 1, 0, n, Process.myUserHandle(), 0)

    @Test fun guidanceReachesTheClusterAndIsCleared() {
        val posted = sbn(builder("200 m", "Nguyễn Trãi về phía Lê Lợi", "12 phút · 3,4 km · 14:12").setLargeIcon(icon("turn_left")).build())
        listener.onNotificationPosted(posted)
        assertEquals(NavInfo(Maneuver.LEFT, 200, "Nguyễn Trãi", 3400, 720), app.controller.shown)
        assertTrue("updateNavigationInfo(status=2, turn=102, 200 m, còn 3400 m, 720 s, \"Nguyen\")" in DimInteraction.calls)

        listener.onNotificationPosted(sbn(builder("", "Đang chờ vị trí…", "12 phút · 3,4 km · 14:12").setLargeIcon(icon("turn_left")).build()))
        assertTrue("mất định vị thì không vẽ mũi tên kèm 0 m", "updateNavigationInfo(status=2, turn=-1, 0 m, còn 3400 m, 720 s, \"Dang c\")" in DimInteraction.calls)

        listener.onNotificationPosted(sbn(builder("", "Đang định tuyến lại…").build()))
        assertEquals("câu trạng thái của đúng thông báo dẫn đường vẫn hiện", "Đang định tuyến lại…", app.controller.shown?.text)

        listener.onNotificationRemoved(posted)
        assertNull(app.controller.shown)
        assertEquals("updateAddresses(3, [])", DimInteraction.calls.last())
    }

    /** Vừa bấm Bắt đầu, xe còn đỗ: Google Maps chỉ ghi hướng xuất phát và giờ đến. */
    @Test fun startOfTheTripHasNoDistanceYet() {
        listener.onNotificationPosted(sbn(builder("về hướng Bến Thành", "5:20 CH").setLargeIcon(icon("straight")).build()))
        val shown = app.controller.shown!!
        assertEquals(NavInfo(Maneuver.STRAIGHT, null, "Bến Thành", null, shown.remainingSeconds), shown)
    }

    /** Hết chuyến rồi chạy tiếp không có điểm đến: vẫn đúng thông báo đó, chỉ còn tên đường đang đi ở tiêu đề. */
    @Test fun freeDrivingIsNotGuidance() {
        val free = sbn(builder("Nguyễn Trãi").build())
        listener.onNotificationPosted(free)
        assertNull(app.controller.shown)
        listener.onNotificationPosted(sbn(builder("200 m", "Lê Lợi").setLargeIcon(icon("turn_left")).build()))
        assertEquals("Lê Lợi", app.controller.shown?.text)
        listener.onNotificationPosted(free)
        assertNull(app.controller.shown)
    }

    @Test fun roundaboutExitIsReadFromTheIcon() {
        listener.onNotificationPosted(sbn(builder("300 m", "Điện Biên Phủ").setLargeIcon(icon("roundabout_right_counterclockwise")).build()))
        assertEquals(NavInfo(Maneuver.ROUNDABOUT, 300, "Rẽ phải · Điện Biên Phủ", exitSide = Maneuver.RIGHT), app.controller.shown)
    }

    @Test fun mapsUnderAnotherPackageName() {
        val packages = shadowOf(context.packageManager)
        val renamed = PackageInfo().apply {
            packageName = "vn.xe.bando"
            activities = arrayOf(ActivityInfo().apply { packageName = "vn.xe.bando"; name = "com.google.android.maps.MapsActivity" })
        }
        packages.installPackage(renamed)
        val guidance = builder("200 m", "Rẽ phải vào Lê Lợi").setCategory(Notification.CATEGORY_NAVIGATION).build()
        listener.onNotificationPosted(sbn(guidance, pkg = "vn.app.khac"))
        assertNull("app dẫn đường khác thì chỉ ghi lại", app.controller.shown)
        assertTrue("Bỏ qua thông báo dẫn đường của vn.app.khac" in Diag.text())
        listener.onNotificationPosted(sbn(guidance, pkg = "vn.xe.bando"))
        assertEquals(Maneuver.RIGHT, app.controller.shown?.maneuver)
    }

    @Test fun choosingAnotherAppDropsTheOldGuidance() {
        val posted = sbn(builder("200 m", "Lê Lợi").setLargeIcon(icon("turn_left")).build())
        shadowOf(listener).addActiveNotification(posted)
        listener.rescan()
        assertEquals("Lê Lợi", app.controller.shown?.text)

        app.prefs.mapsPackage = "app.khac"
        listener.rescan()
        assertNull(app.controller.shown)
        app.prefs.mapsPackage = null
        listener.rescan()
        assertEquals("Lê Lợi", app.controller.shown?.text)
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
