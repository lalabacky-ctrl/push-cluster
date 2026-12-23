package vn.pushcluster.cluster

import android.car.Car
import android.os.Looper
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.BuildConfig
import vn.pushcluster.Prefs
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class RoutesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)

    private fun auto(model: String) = Routes(context, prefs, Device(model)).auto.map { it.title }

    private fun advance(ms: Int) = repeat(ms / 100) { writePackets(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }

    @Before @After fun reset() {
        Car.available = false
        Car.properties.run { values.clear(); written.clear() }
        DimInteraction.calls.clear()
    }

    @Test fun eachCarStartsWithWhatItIsKnownToAccept() {
        fun order(direct: String) = if (BuildConfig.SYSTEM_UID) listOf(direct, "Nhờ Sunray") else listOf("Nhờ Sunray", direct)
        assertEquals("ghi thẳng gói thì không cần uid hệ thống", listOf("Mũi tên và ô tên bài hát") + order("Trực tiếp"), auto("IHU689G"))
        assertEquals(order("Trực tiếp"), auto("IHU624G"))
        assertEquals(order("Trực tiếp, nhiều cách cùng lúc"), auto("IHU999G"))
        assertEquals("tên của nhà cung cấp trống thì dùng tên máy", true, Device("", "IHU689G").takesPackets)
    }

    /** Trên xe này chỉ được ghi đúng một tín hiệu, và không gọi tới thư viện ECARX. */
    @Test fun thisCarGetsArrowAndSongAndNothingElse() {
        Car.available = true
        Car.properties.values[PrivateCan.SIGNAL_ID] = ByteArray(0)
        val routes = Routes(context, prefs, Device("IHU689G"))
        val controller = ClusterController(prefs, routes.all, routes.auto)
        controller.show(NavInfo(Maneuver.RIGHT, 300, "Đường Nguyễn Trãi", 3400, 720))
        advance(3_000)
        assertEquals("Mũi tên và ô tên bài hát", controller.active?.title)
        val written = Car.properties.written.map { it as ByteArray }
        assertEquals("tên đường gửi nguyên cả câu, không chạy chữ", "mũi tên 3, 300 m, còn 3,4 km 12 phút, 'Duong Nguyen Trai'", written.filter { it[0].toInt() == 3 }.map(::readNavi).distinct().single())
        assertEquals(listOf("→ 300 m Re phai", "Duong Nguyen Trai"), written.filter { it[0].toInt() == 1 }.map(::readSong).distinct().single().take(2))
        assertEquals(emptyList<String>(), DimInteraction.calls)
        controller.clear()
        advance(1_000)
        assertEquals("xoá xong thì không còn gì để lại", null, prefs.drawing)
    }

    /** Máy ảo hay đầu xe lạ không có dịch vụ xe thì vẫn đẩy bằng cách cũ. */
    @Test fun withoutTheCarServiceTheOldWayTakesOver() {
        val routes = Routes(context, prefs, Device("IHU689G"))
        val controller = ClusterController(prefs, routes.all, routes.auto)
        controller.show(NavInfo(Maneuver.RIGHT, 300, "Lê Lợi", 3400, 720))
        advance(1_000)
        assertEquals("Trực tiếp", controller.active?.title)
        controller.clear()
    }
}
