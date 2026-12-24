package vn.pushcluster.gmaps

import vn.pushcluster.nav.Maneuver
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Ảnh ARGB thô, để phần nhận diện không phụ thuộc Android. */
class PixelImage(val argb: IntArray, val width: Int, val height: Int)

/**
 * Nhận hướng rẽ từ biểu tượng mũi tên bằng cách so hình bóng của nó với các mẫu.
 *
 * Google Maps đã đổi bộ hình ít nhất một lần nên có hai nguồn mẫu: bộ biểu tượng Google công bố, giống các bản
 * Maps cũ, và các mũi tên tự vẽ ([ArrowShapes]). Màu và nền cũng không đoán trước được (nét trắng hay đen, nền
 * trong suốt hay ô màu), nên thử mọi cách tách nét rồi lấy cách giống mẫu nhất.
 */
class ArrowClassifier(icons: Map<String, PixelImage>) {
    /** [exit] là hướng ra khỏi vòng xuyến, nếu hình vẽ rõ. */
    data class Match(val maneuver: Maneuver, val score: Float, val exit: Maneuver? = null)

    private class Template(val maneuver: Maneuver, val exit: Maneuver?, val outline: FloatArray)

    private val templates: List<Template> = buildList {
        for ((name, image) in icons) {
            val maneuver = maneuverOf(name) ?: continue
            // Giữ cả nhánh phụ màu xám: vòng xuyến hay nhập làn mà bỏ nhánh phụ thì giống hệt mũi tên rẽ.
            val mask = BooleanArray(image.argb.size) { image.argb[it] ushr 24 >= 128 }
            outline(mask, image.width, image.height)?.let { add(Template(maneuver, exitOf(name), it)) }
        }
        for (shape in ArrowShapes.draw()) {
            outline(shape.mask, ArrowShapes.SIZE, ArrowShapes.SIZE)?.let { add(Template(shape.maneuver, shape.exit, it)) }
        }
    }

    /** Null nếu không đủ giống mẫu nào, hoặc hai hướng giống ngang nhau: thà không biết còn hơn chỉ sai đường. */
    fun classify(image: PixelImage): Match? {
        val scores = FloatArray(Maneuver.entries.size)
        val exits = FloatArray(Maneuver.entries.size) // UNKNOWN là vòng xuyến không vẽ rõ hướng ra
        for (mask in strokes(image)) {
            val outline = outline(mask, image.width, image.height) ?: continue
            for (t in templates) {
                val score = similarity(outline, t.outline)
                scores[t.maneuver.ordinal] = max(scores[t.maneuver.ordinal], score)
                val exit = if (t.maneuver == Maneuver.ROUNDABOUT) t.exit ?: Maneuver.UNKNOWN else continue
                exits[exit.ordinal] = max(exits[exit.ordinal], score)
            }
        }
        val best = clearWinner(scores) ?: return null
        val exit = if (best == Maneuver.ROUNDABOUT) clearWinner(exits).takeIf { it != Maneuver.UNKNOWN } else null
        return Match(best, scores[best.ordinal], exit)
    }

    private fun clearWinner(scores: FloatArray): Maneuver? {
        val (best, second) = Maneuver.entries.sortedByDescending { scores[it.ordinal] }
        val score = scores[best.ordinal]
        return best.takeIf { score >= SURE || score >= LIKELY && score - scores[second.ordinal] >= LEAD }
    }

    private fun strokes(image: PixelImage): List<BooleanArray> {
        val argb = image.argb
        val maxAlpha = argb.maxOfOrNull { it ushr 24 } ?: 0
        if (maxAlpha < 40) return emptyList()
        val solid = BooleanArray(argb.size) { (argb[it] ushr 24) * 4 >= maxAlpha * 3 }
        val masks = mutableListOf(BooleanArray(argb.size) { (argb[it] ushr 24) * 4 >= maxAlpha }, solid)

        val background = rimLuma(image, solid)
        val contrast = IntArray(argb.size) { if (solid[it]) abs(luma(argb[it]) - background) else -1 }
        val strongest = contrast.max()
        if (strongest >= MIN_CONTRAST) {
            masks += BooleanArray(argb.size) { contrast[it] * 4 >= strongest }
            masks += BooleanArray(argb.size) { contrast[it] * 4 >= strongest * 3 }
            masks += BooleanArray(argb.size) { contrast[it] >= 0 && contrast[it] * 4 < strongest }
        }
        return masks
    }

    /** Độ sáng ở viền ngoài của vùng đặc: màu nền nếu mũi tên nằm trong ô, màu mũi tên nếu không có ô. */
    private fun rimLuma(image: PixelImage, solid: BooleanArray): Int {
        val rim = mutableListOf<Int>()
        for (y in 0 until image.height) {
            val row = y * image.width
            for (xs in listOf(0 until image.width, image.width - 1 downTo 0)) {
                xs.firstOrNull { solid[row + it] }?.let { rim += luma(image.argb[row + it]) }
            }
        }
        return if (rim.isEmpty()) 0 else rim.sorted()[rim.size / 2]
    }

    private companion object {
        // Đo trên mọi mũi tên của Google Maps từ bản 9.77 tới 25.36, tám cỡ: đúng hết, kể cả hướng ra khỏi vòng
        // xuyến. Trên sáu bộ biểu tượng khác (Material Symbols, MDI, Tabler, Phosphor, Bootstrap, Mapbox), nhiều
        // cỡ và nền: khoảng 85% nhận đúng, còn lại để trống, không sai hướng.
        const val LIKELY = .88f
        const val LEAD = .02f
        const val SURE = .985f

        const val MIN_CONTRAST = 48
        const val N = 16

        /** Mũi tên không bao giờ phủ kín ô vuông; vùng đặc hơn mức này là nền. */
        const val MAX_FILL = .66f

        fun luma(c: Int) = ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000

        fun maneuverOf(name: String): Maneuver? = when {
            name.startsWith("roundabout") -> Maneuver.ROUNDABOUT
            name.startsWith("destination") -> Maneuver.ARRIVE
            name == "turn_left" -> Maneuver.LEFT
            name == "turn_right" -> Maneuver.RIGHT
            name == "turn_sharp_left" -> Maneuver.SHARP_LEFT
            name == "turn_sharp_right" -> Maneuver.SHARP_RIGHT
            name == "turn_u_turn_counterclockwise" -> Maneuver.UTURN_LEFT
            name == "turn_u_turn_clockwise" -> Maneuver.UTURN_RIGHT
            name in setOf("turn_slight_left", "fork_left", "merge_left") -> Maneuver.SLIGHT_LEFT
            name in setOf("turn_slight_right", "fork_right", "merge_right") -> Maneuver.SLIGHT_RIGHT
            name in setOf("straight", "depart", "merge") -> Maneuver.STRAIGHT
            else -> null // phà: cluster không có mũi tên phù hợp
        }

        fun exitOf(name: String): Maneuver? = when (name.removePrefix("roundabout_").substringBeforeLast('_')) {
            "sharp_left" -> Maneuver.SHARP_LEFT
            "left" -> Maneuver.LEFT
            "slight_left" -> Maneuver.SLIGHT_LEFT
            "straight" -> Maneuver.STRAIGHT
            "slight_right" -> Maneuver.SLIGHT_RIGHT
            "right" -> Maneuver.RIGHT
            "sharp_right" -> Maneuver.SHARP_RIGHT
            "u_turn" -> if (name.endsWith("_counterclockwise")) Maneuver.UTURN_LEFT else Maneuver.UTURN_RIGHT
            else -> null
        }

        /**
         * Hình bóng thu nhỏ: cắt sát hình, canh giữa ô vuông, chia lưới N×N theo tỉ lệ phủ, làm nhoè
         * nhẹ để nét lệch nhau một chút vẫn khớp, rồi chuẩn hoá để [similarity] cho kết quả 0–1.
         */
        fun outline(mask: BooleanArray, w: Int, h: Int): FloatArray? {
            var x0 = w; var x1 = -1; var y0 = h; var y1 = -1; var count = 0
            val sums = IntArray((w + 1) * (h + 1))
            for (y in 0 until h) {
                var row = 0
                for (x in 0 until w) {
                    if (mask[y * w + x]) {
                        row++; count++
                        x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = y
                    }
                    sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
                }
            }
            val side = max(x1 - x0, y1 - y0) + 1f
            if (count < 24 || side <= 6 || count > side * side * MAX_FILL) return null

            val left = (x0 + x1 + 1 - side) / 2
            val top = (y0 + y1 + 1 - side) / 2
            val cell = side / N
            val grid = FloatArray(N * N) { i ->
                val cx = i % N; val cy = i / N
                val xa = (left + cx * cell).roundToInt(); val xb = max((left + (cx + 1) * cell).roundToInt(), xa + 1)
                val ya = (top + cy * cell).roundToInt(); val yb = max((top + (cy + 1) * cell).roundToInt(), ya + 1)
                val a = xa.coerceIn(0, w); val b = xb.coerceIn(0, w)
                val c = ya.coerceIn(0, h); val d = yb.coerceIn(0, h)
                val on = sums[d * (w + 1) + b] - sums[c * (w + 1) + b] - sums[d * (w + 1) + a] + sums[c * (w + 1) + a]
                on.toFloat() / ((xb - xa) * (yb - ya))
            }
            return normalize(blur(grid))
        }

        fun blur(g: FloatArray) = FloatArray(N * N) { i ->
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) {
                val x = i % N + dx
                val y = i / N + dy
                if (x in 0 until N && y in 0 until N) sum += g[y * N + x] * (2 - abs(dx)) * (2 - abs(dy))
            }
            sum / 16
        }

        fun normalize(g: FloatArray): FloatArray {
            val length = sqrt(similarity(g, g))
            return FloatArray(g.size) { g[it] / length }
        }

        fun similarity(a: FloatArray, b: FloatArray): Float {
            var sum = 0f
            for (i in a.indices) sum += a[i] * b[i]
            return sum
        }
    }
}
