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
import kotlin.math.abs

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

    @Test fun roundaboutPicturesTellWhereToLeave() {
        val sides = listOf("sharp_left" to SHARP_LEFT, "left" to LEFT, "slight_left" to SLIGHT_LEFT, "straight" to STRAIGHT,
            "slight_right" to SLIGHT_RIGHT, "right" to RIGHT, "sharp_right" to SHARP_RIGHT)
        for (size in listOf(48, 96, 192)) {
            for ((i, side) in sides.withIndex()) {
                val (name, exit) = side
                for (turning in listOf("counterclockwise", "clockwise")) {
                    val picture = paint(official.getValue("roundabout_${name}_$turning"), size, Style.WHITE)
                    assertEquals("$name $turning $size px", exit, classifier.classify(picture)?.exit)
                }
                val match = classifier.classify(thinRoundabout(size, 45f * (i - 3)))!!
                assertEquals("nét mảnh, $name $size px", ROUNDABOUT to exit, match.maneuver to match.exit)
            }
            assertEquals(UTURN_LEFT, classifier.classify(paint(official.getValue("roundabout_u_turn_counterclockwise"), size, Style.WHITE))?.exit)
            assertEquals(UTURN_RIGHT, classifier.classify(paint(official.getValue("roundabout_u_turn_clockwise"), size, Style.WHITE))?.exit)
            assertNull("hình chung", classifier.classify(paint(official.getValue("roundabout_counterclockwise"), size, Style.WHITE))!!.exit)
            assertNull("không phải vòng xuyến", classifier.classify(paint(official.getValue("turn_left"), size, Style.WHITE))!!.exit)
        }
    }

    @Test fun thinPinAndMerge() {
        for (size in listOf(48, 96, 192)) {
            val pin = thin(size) { pen ->
                drawArc(6f, 3f, 18f, 15f, 155f, 230f, false, pen)
                drawLines(floatArrayOf(6.6f, 11.5f, 12f, 21f, 12f, 21f, 17.4f, 11.5f), pen)
                drawPoint(12f, 9f, Paint(pen).apply { strokeWidth = 3.5f; strokeCap = Paint.Cap.ROUND })
            }
            assertEquals("ghim $size px", ARRIVE, classifier.classify(pin)?.maneuver)
            val merge = thin(size) { pen ->
                drawLines(floatArrayOf(7f, 21f, 8f, 16f, 8f, 16f, 12f, 12f, 17f, 21f, 16f, 16f, 16f, 16f, 12f, 12f), pen)
                drawHeadedLine(12f, pen)
            }
            assertEquals("nhập làn $size px", STRAIGHT, classifier.classify(merge)?.maneuver)
        }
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

    /** Biểu tượng nét mảnh, đầu chữ V như các bản Google Maps mới, tự vẽ phỏng theo trên khung 24 × 24. */
    private fun thin(size: Int, draw: Canvas.(Paint) -> Unit): PixelImage {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f }
        Canvas(out).apply { scale(size / 24f, size / 24f); draw(pen) }
        return out.toPixels()
    }

    /** Vòng nhỏ với đường ra dài; ra ngang thì đường vào cũng dài. */
    private fun thinRoundabout(size: Int, exit: Float) = thin(size) { pen ->
        val sideways = abs(exit) >= 90
        val ring = if (sideways) 3f else 3.6f
        drawCircle(12f, 12f, ring, pen)
        drawLine(12f, 12 + ring, 12f, if (sideways) 19.5f else 18.3f, pen)
        rotate(exit, 12f, 12f)
        drawHeadedLine(12 - ring, pen)
    }

    /** Mũi tên hướng lên, từ [bottom] tới sát mép trên. */
    private fun Canvas.drawHeadedLine(bottom: Float, pen: Paint) =
        drawLines(floatArrayOf(12f, bottom, 12f, 1.5f, 8.8f, 4.7f, 12f, 1.5f, 15.2f, 4.7f, 12f, 1.5f), pen)

    private fun load(dir: String) = File(dir).listFiles { f -> f.extension == "png" }!!.associate { it.nameWithoutExtension to BitmapFactory.decodeFile(it.path)!! }
}
