package vn.pushcluster.gmaps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.Maneuver.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ArrowClassifierTest {
    private val official = load("src/main/assets/maneuvers")
    private val unseen = load("src/test/resources/icons")
    private val classifier = ArrowClassifier(official.mapValues { it.value.toPixels() })

    private enum class Style { WHITE, BLACK, WHITE_ON_CIRCLE, GREY_ON_SQUARE, OFF_CENTRE }

    @Test fun officialIconsInAnyStyleAndSize() {
        val expected = mapOf(
            "turn_left" to LEFT, "turn_right" to RIGHT, "turn_slight_left" to SLIGHT_LEFT, "turn_slight_right" to SLIGHT_RIGHT,
            "turn_sharp_left" to SHARP_LEFT, "turn_sharp_right" to SHARP_RIGHT, "turn_u_turn_counterclockwise" to UTURN_LEFT,
            "turn_u_turn_clockwise" to UTURN_RIGHT, "straight" to STRAIGHT, "destination" to ARRIVE,
            "fork_left" to SLIGHT_LEFT, "fork_right" to SLIGHT_RIGHT, "merge_left" to SLIGHT_LEFT, "merge_right" to SLIGHT_RIGHT,
        ) + official.keys.filter { it.startsWith("roundabout") }.associateWith { ROUNDABOUT }
        for ((name, maneuver) in expected) check(official.getValue(name), name, maneuver)
    }

    /** Bộ Material Symbols có nét mảnh, đầu chữ V, khác hẳn bộ mẫu. */
    @Test fun iconsInAnUnseenStyle() {
        val expected = mapOf(
            "turn_left" to LEFT, "turn_right" to RIGHT, "turn_slight_left" to SLIGHT_LEFT, "turn_slight_right" to SLIGHT_RIGHT,
            "u_turn_left" to UTURN_LEFT, "u_turn_right" to UTURN_RIGHT, "straight" to STRAIGHT, "location_on" to ARRIVE,
            "roundabout_left" to ROUNDABOUT, "roundabout_right" to ROUNDABOUT,
        )
        for ((name, maneuver) in expected) check(unseen.getValue(name), name, maneuver)
    }

    @Test fun iconsThatAreNotArrows() {
        for (name in listOf("chat", "close", "cloud_download", "directions_car")) {
            for (style in Style.entries) assertNull("$name $style", classifier.classify(paint(unseen.getValue(name), 96, style)))
        }
        assertNull("trong suốt", classifier.classify(PixelImage(IntArray(64 * 64), 64, 64)))
        assertNull("một màu", classifier.classify(PixelImage(IntArray(64 * 64) { -1 }, 64, 64)))
        assertNull("1 điểm ảnh", classifier.classify(PixelImage(intArrayOf(-1), 1, 1)))
    }

    private fun check(icon: Bitmap, name: String, expected: Maneuver) {
        for (style in Style.entries) for (size in listOf(48, 96, 192)) {
            assertEquals("$name $style $size px", expected, classifier.classify(paint(icon, size, style))?.maneuver)
        }
    }

    /** Vẽ lại biểu tượng theo kiểu khác; nhánh phụ màu xám của bộ mẫu thành nét mờ hơn. */
    private fun paint(icon: Bitmap, size: Int, style: Style): PixelImage {
        val glyph = if (style == Style.WHITE || style == Style.BLACK) size * 9 / 10 else size * 62 / 100
        val scaled = Bitmap.createScaledBitmap(icon, glyph, glyph, true).copy(Bitmap.Config.ARGB_8888, true)
        val ink = when (style) { Style.BLACK -> Color.BLACK; Style.GREY_ON_SQUARE -> 0x3C4043; else -> Color.WHITE } and 0xFFFFFF
        for (y in 0 until glyph) for (x in 0 until glyph) {
            val c = scaled.getPixel(x, y)
            val secondary = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 >= 64
            scaled.setPixel(x, y, (Color.alpha(c) / (if (secondary) 2 else 1) shl 24) or ink)
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).run {
            val half = size / 2f
            if (style == Style.WHITE_ON_CIRCLE) drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A73E8.toInt() })
            if (style == Style.GREY_ON_SQUARE) drawColor(0xFFE8EAED.toInt())
            val left = if (style == Style.OFF_CENTRE) 0 else (size - glyph) / 2
            drawBitmap(scaled, left.toFloat(), (size - glyph - left).toFloat(), null)
        }
        return out.toPixels()
    }

    private fun load(dir: String) = File(dir).listFiles { f -> f.extension == "png" }!!.associate { it.nameWithoutExtension to BitmapFactory.decodeFile(it.path)!! }
}
