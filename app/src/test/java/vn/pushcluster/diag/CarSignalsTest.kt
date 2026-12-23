package vn.pushcluster.diag

import android.car.Car
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class CarSignalsTest {
    private val signals = CarSignals(RuntimeEnvironment.getApplication())

    @After fun reset() {
        signals.stop()
        Car.available = false
        Car.properties.values.clear()
    }

    private fun advance(ms: Long) {
        val thread = Thread.getAllStackTraces().keys.first { it.name == "car-signals" && it.isAlive } as android.os.HandlerThread
        shadowOf(thread.looper).idleFor(Duration.ofMillis(ms))
    }

    @Test fun changesAreListedFirst() {
        Car.available = true
        Car.properties.values += mapOf(0x2140300c to 0, 0x2140300f to 0, 0x21403011 to "", 0x11600207 to 12.5f)
        signals.start()
        advance(10)
        Car.properties.values[0x2140300f] = 140
        advance(700)
        Car.properties.values[0x2140300f] = 135
        advance(1_400)
        assertEquals(
            "chỉ theo dõi nhóm tín hiệu dẫn đường, tốc độ xe thì không",
            listOf("0x2140300f: 0 → 140 → 135", "Không đổi: 0x2140300c=0 0x21403011=''"), signals.lines(),
        )
    }

    @Test fun otherMachinesAreReportedNotCrashed() {
        signals.start()
        advance(10)
        assertTrue(signals.lines().toString(), signals.lines().single().startsWith("Không đọc được tín hiệu của xe"))
    }
}
