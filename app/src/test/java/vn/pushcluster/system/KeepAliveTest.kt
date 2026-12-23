package vn.pushcluster.system

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.BuildConfig
import vn.pushcluster.ListenerAccess
import vn.pushcluster.app
import vn.pushcluster.gmaps.GoogleMapsListener
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class KeepAliveTest {
    private val context = RuntimeEnvironment.getApplication()
    private val app = context.app
    private val listener = ComponentName(context, GoogleMapsListener::class.java)

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun allowListener() = shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, true)

    @Test fun startsWithTheAppAndStopsOnlyWhenTurnedOff() {
        assertEquals(1, app.prefs.starts.size)
        assertEquals(GuardService::class.java.name, shadowOf(context).nextStartedService?.component?.className)

        app.prefs.keepAlive = false
        KeepAlive.apply(context)
        assertEquals(GuardService::class.java.name, shadowOf(context).nextStoppedService?.component?.className)
        assertNull(shadowOf(context).nextStartedService)
    }

    /** Bản hệ thống chung uid với Android: số của việc phải là số riêng, và chỉ được huỷ đúng việc của mình. */
    @Test fun androidWakesTheAppEvenAfterARestart() {
        val jobs = context.getSystemService(JobScheduler::class.java)
        val others = JobInfo.Builder(808, ComponentName("android", "com.android.server.MountServiceIdler")).setMinimumLatency(1).build()
        jobs.schedule(others)
        KeepAlive.apply(context)
        val job = jobs.getPendingJob(WakeJob.ID)!!
        assertEquals(WakeJob::class.java.name, job.service.className)
        assertTrue("còn sau khi tắt mở máy", job.isPersisted)
        assertEquals(15 * 60_000L, job.intervalMillis)
        KeepAlive.apply(context)
        assertEquals("gọi lại không đặt thêm lần nữa", 2, jobs.allPendingJobs.size)

        app.prefs.keepAlive = false
        KeepAlive.apply(context)
        assertEquals("tắt thì chỉ bỏ việc của app", listOf(808), jobs.allPendingJobs.map { it.id })
    }

    @Test fun notificationTellsWhatTheAppIsDoing() {
        val service = Robolectric.setupService(GuardService::class.java)
        service.onStartCommand(null, 0, 1)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        fun text() = (manager.allNotifications.lastOrNull() ?: shadowOf(service).lastForegroundNotification).extras.getString(Notification.EXTRA_TEXT)!!
        assertTrue(text(), "Chưa có quyền" in text())
        allowListener()
        app.controller.clear()
        assertTrue(text(), "chờ Google Maps" in text())
        app.controller.test(NavInfo(Maneuver.LEFT, 100, "Lê Lợi"))
        assertTrue(text(), "Đang đẩy lên cluster" in text())
        service.onDestroy()
        app.controller.test(null)
        assertTrue("đã dừng thì không đăng lại thông báo", manager.allNotifications.isEmpty())
    }

    /** Android có thể thôi khởi động phần đọc thông báo sau khi app chết mấy lần liền. */
    @Test fun silentListenerIsConnectedAgain() {
        allowListener()
        val states = mutableListOf<Int>()
        val service = Robolectric.setupService(GuardService::class.java)
        repeat(8) { advance(10_000); states += context.packageManager.getComponentEnabledSetting(listener) }
        val healedAt = states.indexOf(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        assertTrue("$states", healedAt in 5..7)
        service.onDestroy()
    }

    /** Gỡ app rồi cài lại ngay: Android nối phần đọc thông báo theo hẹn cũ, dù quyền đã bị xoá. */
    @Test fun connectedListenerWithoutPermissionGetsItBack() {
        val reader = Robolectric.setupService(GoogleMapsListener::class.java).apply { onListenerConnected() }
        val service = Robolectric.setupService(GuardService::class.java)
        assertFalse(ListenerAccess.granted(context))
        advance(20_000)
        assertEquals("chỉ bản hệ thống tự cấp được", BuildConfig.SYSTEM_UID, ListenerAccess.granted(context))
        reader.onListenerDisconnected()
        service.onDestroy()
    }

    @Test fun wakingUpReopensTheGuidance() {
        val turn = NavInfo(Maneuver.LEFT, 100, "Lê Lợi")
        app.controller.show(turn)
        val before = app.controller.active
        WakeReceiver().onReceive(context, Intent("android.intent.action.ACTION_BOOT_HU"))
        assertEquals(turn, app.controller.shown)
        assertEquals(before, app.controller.active)
        app.controller.clear()
    }
}
