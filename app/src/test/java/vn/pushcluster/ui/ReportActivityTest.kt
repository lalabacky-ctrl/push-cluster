package vn.pushcluster.ui

import android.os.Looper
import android.widget.TextView
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import com.geely.os.diminteraction.GlyDimInteraction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.R
import java.time.Duration

/** Mở báo cáo ngay sau khi mở app, lúc chưa có gì được nối. */
@RunWith(RobolectricTestRunner::class)
class ReportActivityTest {
    private val main = shadowOf(Looper.getMainLooper())

    @Before fun notConnectedYet() { DimInteraction.available = false; GlyDimInteraction.available = true }
    @After fun reset() { DimInteraction.available = true; GlyDimInteraction.available = false }

    private fun open() = Robolectric.buildActivity(ReportActivity::class.java).setup().get().requireViewById<TextView>(R.id.report_text)

    /** Báo cáo được gom ở luồng khác. */
    private fun TextView.await(): String {
        val deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos()
        while (text.isEmpty() && System.nanoTime() < deadline) { Thread.sleep(20); main.idle() }
        return text.toString()
    }

    @Test fun waitsForTheClusterToConnect() {
        val report = open()
        main.idleFor(Duration.ofSeconds(1))
        Thread.sleep(300)
        main.idle()
        assertEquals("chưa nối thì chưa gom", "", report.text.toString())
        DimInteraction.available = true
        main.idleFor(Duration.ofMillis(300))
        val text = report.await()
        assertTrue(text, "\nECARX: đã kết nối" in text)
    }

    @Test fun stillReportsWhenTheClusterNeverAnswers() {
        val report = open()
        main.idleFor(Duration.ofSeconds(4))
        val text = report.await()
        assertTrue(text, "\nECARX: có sẵn, chưa kết nối" in text)
    }
}
