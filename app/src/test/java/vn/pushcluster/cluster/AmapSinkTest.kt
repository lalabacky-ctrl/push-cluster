package vn.pushcluster.cluster

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.ComponentName
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class AmapSinkTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val sink = AmapSink(app, Prefs(app))
    private val turn = NavInfo(Maneuver.SLIGHT_LEFT, 200, "Lê Lợi", 3400, 720)

    private fun installListener() = shadowOf(app.packageManager).run {
        val name = ComponentName("com.xe.ipk", "com.xe.ipk.Receiver")
        addOrUpdateReceiver(ActivityInfo().apply {
            packageName = name.packageName
            this.name = name.className
            applicationInfo = ApplicationInfo().apply { packageName = name.packageName }
        })
        addIntentFilterForReceiver(name, IntentFilter(AmapSink.ACTION))
    }

    /** Việc tìm nơi nghe chạy ở luồng nền. */
    private fun search() {
        sink.connect()
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (sink.state == ClusterSink.State.CONNECTING && System.nanoTime() < deadline) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun sent() = shadowOf(app).broadcastIntents.map(::describe).also { shadowOf(app).clearBroadcastIntents() }
    private fun describe(i: Intent) = when (val type = i.getIntExtra("KEY_TYPE", 0)) {
        10019 -> "trạng thái ${i.getIntExtra("EXTRA_STATE", -1)}"
        10001 -> "${i.getIntExtra("ICON", -1)} ${i.getIntExtra("SEG_REMAIN_DIS", -1)} m ${i.getStringExtra("NEXT_ROAD_NAME")}, còn ${i.getIntExtra("ROUTE_REMAIN_DIS", -1)} m ${i.getIntExtra("ROUTE_REMAIN_TIME", -1)} s"
            .also { assertEquals("thiếu trường này thì nơi nghe trên IHU689G bị lỗi", "", i.getStringExtra("endPOIType")) }
        else -> "lạ $type"
    }

    @Test fun silentUnlessSomeoneListens() {
        search()
        assertEquals(ClusterSink.State.MISSING, sink.state)
        installListener()
        search()
        assertEquals("vừa tìm xong thì chưa tìm lại", ClusterSink.State.MISSING, sink.state)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        sink.connect()
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (sink.state != ClusterSink.State.READY && System.nanoTime() < deadline) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(listOf("com.xe.ipk"), sink.listeners)
    }

    @Test fun guidanceIsAnnouncedRepeatedAndEnded() {
        installListener()
        search()
        assertEquals(ClusterSink.State.READY, sink.state)
        sink.clear()
        assertEquals("chưa vẽ gì thì không xoá", emptyList<String>(), sent())

        val guidance = "4 200 m Le Loi, còn 3400 m 720 s"
        sink.show(turn)
        assertEquals(listOf("trạng thái 8", "trạng thái 10", guidance), sent())
        sink.show(turn)
        assertEquals(emptyList<String>(), sent())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        sink.show(turn)
        assertEquals(listOf(guidance), sent())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(8))
        sink.show(turn)
        assertEquals("nơi nghe có thể vừa khởi động lại", listOf("trạng thái 8", "trạng thái 10", guidance), sent())
        sink.show(turn.copy(maneuver = Maneuver.RIGHT))
        assertEquals(3, sent().size)
        sink.show(turn.copy(maneuver = Maneuver.RIGHT, distanceMeters = null))
        assertEquals("chưa rõ khoảng cách thì không vẽ mũi tên", listOf("0 0 m Le Loi, còn 3400 m 720 s"), sent())
        sink.clear()
        assertEquals(listOf("trạng thái 12", "trạng thái 9"), sent())
    }

    @Test fun runningListenersAreReadFromTheSystemDump() {
        val dump = """
          Registered Receivers:
          * ReceiverList{e9aae1c 1844 system/1000/u0 local:78e0b8f}
            app=1844:system/1000 pid=1844 uid=1000 user=0
            Filter #0: BroadcastFilter{e90da25}
              Action: "android.telephony.action.CARRIER_CONFIG_CHANGED"
          * ReceiverList{278f32e 2865 com.xe.ipkserver/10005/u0 remote:da8d1a9}
            Filter #0: BroadcastFilter{b2bbecf}
              Action: "android.intent.action.TIME_SET"
              Action: "AUTONAVI_STANDARD_BROADCAST_SEND"
          * ReceiverList{aa44bad 2103 com.android.phone/1001/u0 remote:6c650c4}
              Action: "android.intent.action.USER_UNLOCKED"
        """.lineSequence()
        assertEquals(listOf("com.xe.ipkserver"), AmapSink.runningListeners(dump))
    }
}
