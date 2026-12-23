package vn.pushcluster.cluster

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Binder
import android.os.Looper
import android.os.Parcel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class SunraySinkTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val sunray = FakeSunray()
    private val sink = SunraySink(app, Prefs(app))
    private val turn = NavInfo(Maneuver.RIGHT, 200, "Lê Lợi", 3400, 720)
    private val packet = "đẩy [vn.pushcluster, 6000, 103, null, 1, 200, 3400, 720, null, Le Loi, null, null, null]"

    private fun install() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.dmkcv.sunray" })
        shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(
            Intent("com.dmkcv.sunray.navi.CLIENT").setPackage("com.dmkcv.sunray"),
            ComponentName("com.dmkcv.sunray", "com.dmkcv.sunray.navi.service.NaviService"),
            sunray,
        )
    }

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun pushesKeepsAliveAndClears() {
        assertEquals(ClusterSink.State.MISSING, sink.state)
        install()
        assertEquals(ClusterSink.State.CONNECTING, sink.state)
        sink.connect()
        advance(0)
        assertEquals(ClusterSink.State.READY, sink.state)

        sink.show(turn)
        sink.show(turn)
        assertEquals("gửi một lần khi không đổi", listOf(packet), sunray.log)
        advance(2_000)
        sink.show(turn)
        assertEquals("gửi lại trước khi gói cũ hết hạn", listOf(packet, packet), sunray.log)
        sink.show(turn.copy(distanceMeters = 150))
        assertEquals("đổi thì gửi ngay", packet.replace("200", "150"), sunray.log.last())

        sunray.log.clear()
        sink.clear()
        sink.clear()
        assertEquals(listOf("xoá vn.pushcluster"), sunray.log)
    }

    @Test fun unknownValuesAndRefusal() {
        install()
        sink.connect()
        advance(0)
        sunray.accepts = false
        sink.show(NavInfo(Maneuver.UNKNOWN, null, "Đang định tuyến lại…"))
        assertEquals("đẩy [vn.pushcluster, 6000, -1, null, 1, 0, 0, 0, null, Dang dinh tuyen lai…, null, null, null]", sunray.log.last())
        sink.clear()
        assertEquals("Sunray không nhận thì cũng không có gì để xoá", 1, sunray.log.size)
    }

    /** Đọc gói theo đúng thứ tự trường của Sunray 1.4.7 (b2.a, c2.d). */
    private class FakeSunray : Binder() {
        val log = mutableListOf<String>()
        var accepts = true

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface("com.dmkcv.sunray.navi.INaviMwService")
            when (code) {
                1 -> {
                    check(data.readInt() == 1) { "thiếu đối tượng" }
                    val head = listOf(data.readString()!!, data.readInt(), data.readInt(), data.readString())
                    val numbers = List(4) { data.readInt() }
                    log += "đẩy ${head + numbers + List(5) { data.readString() }}"
                    reply!!.writeNoException()
                    reply.writeInt(if (accepts) 1 else 0)
                }
                2 -> {
                    log += "xoá ${data.readString()}"
                    reply!!.writeNoException()
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
            check(data.dataAvail() == 0) { "thừa ${data.dataAvail()} byte" }
            return true
        }
    }
}
