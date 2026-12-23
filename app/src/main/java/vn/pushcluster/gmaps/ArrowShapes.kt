package vn.pushcluster.gmaps

import vn.pushcluster.nav.Maneuver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Mũi tên mẫu tự vẽ: mỗi hướng có nhiều độ dày, tỉ lệ và kiểu đầu mũi tên, để nhận ra cả những bộ
 * biểu tượng chưa từng thấy. Toạ độ theo ô vuông đơn vị, y hướng xuống, xe đi từ dưới lên.
 */
internal object ArrowShapes {
    /** Hình vuông [SIZE]×[SIZE]. */
    class Shape(val maneuver: Maneuver, val mask: BooleanArray)

    const val SIZE = 64

    private class P(val x: Double, val y: Double)
    private class Pen(val width: Double, val solidHead: Boolean)

    fun draw(): List<Shape> = buildList {
        for (width in listOf(.10, .16, .24)) for (solidHead in listOf(true, false)) {
            if (width > .2 && !solidHead) continue // nét quá dày thì đầu dạng chữ V thành một khối
            val pen = Pen(width, solidHead)

            for (height in listOf(.6, .8, 1.0)) {
                sides(Maneuver.LEFT, Maneuver.RIGHT, pen, rounded(.2, P(.9, 1.0), P(.9, 1.2 - height), P(.0, 1.2 - height)))
            }
            for (bend in listOf(.45, .65)) for (x in listOf(.6, .9)) {
                sides(Maneuver.SLIGHT_LEFT, Maneuver.SLIGHT_RIGHT, pen, rounded(.15, P(x, 1.0), P(x, bend), P((.9 - x) * .2, max(.0, bend - x))))
            }
            sides(Maneuver.SLIGHT_LEFT, Maneuver.SLIGHT_RIGHT, pen, listOf(P(1.0, 1.0), P(.0, .0)))
            for (y in listOf(.55, .75)) sides(Maneuver.SHARP_LEFT, Maneuver.SHARP_RIGHT, pen, rounded(.1, P(.8, 1.0), P(.8, .1), P(.0, y)))
            sides(Maneuver.SHARP_LEFT, Maneuver.SHARP_RIGHT, pen, listOf(P(1.0, .0), P(.0, 1.0)))
            for (gap in listOf(.55, .75)) for (y in listOf(.7, .95)) {
                sides(Maneuver.UTURN_LEFT, Maneuver.UTURN_RIGHT, pen, listOf(P(gap, 1.0)) + arc(gap / 2, gap / 2, gap / 2, PI, 10) + P(.0, y))
            }
            for (bottom in listOf(1.0, .8)) add(arrow(Maneuver.STRAIGHT, pen, listOf(P(.5, bottom), P(.5, .0))))
            for (radius in listOf(.2, .27)) for (eighth in -3..3) {
                val dx = sin(eighth * PI / 4)
                val dy = -cos(eighth * PI / 4)
                add(arrow(
                    Maneuver.ROUNDABOUT, pen,
                    listOf(P(.5 + dx * radius, .45 + dy * radius), P(.5 + dx * (radius + .42), .45 + dy * (radius + .42))),
                    arc(.5, .45, radius, 2 * PI, 24), listOf(P(.5, .45 + radius), P(.5, 1.1)),
                ))
            }
        }
        for (hole in listOf(.09, .16)) for (radius in listOf(.26, .38)) add(pin(radius, hole))
    }

    private fun MutableList<Shape>.sides(left: Maneuver, right: Maneuver, pen: Pen, path: List<P>) {
        add(arrow(left, pen, path))
        add(arrow(right, pen, path.map { P(1 - it.x, it.y) }))
    }

    /** Đầu mũi tên nằm ở điểm cuối của [path]; [extra] là các nét không có đầu (vòng xuyến). */
    private fun arrow(maneuver: Maneuver, pen: Pen, path: List<P>, vararg extra: List<P>): Shape {
        val tip = path.last()
        val from = path[path.size - 2]
        val length = hypot(tip.x - from.x, tip.y - from.y)
        val ux = (tip.x - from.x) / length
        val uy = (tip.y - from.y) / length
        val headLength = if (pen.solidHead) max(.26, pen.width * 1.55) else .28
        val headHalf = if (pen.solidHead) max(.22, pen.width * 1.25) else .28
        val baseX = tip.x - ux * headLength
        val baseY = tip.y - uy * headLength
        val a = P(baseX - uy * headHalf, baseY + ux * headHalf)
        val b = P(baseX + uy * headHalf, baseY - ux * headHalf)
        // Đầu đặc thì thân dừng trước mũi nhọn, kẻo thân dày thò ra ngoài.
        val body = if (pen.solidHead) path.dropLast(1) + P(tip.x - ux * headLength * .8, tip.y - uy * headLength * .8) else path
        val mask = BooleanArray(SIZE * SIZE)
        for (line in listOf(body, *extra)) mask.stroke(line, pen.width / 2)
        if (pen.solidHead) mask.fill(listOf(a, tip, b), 0.0) { x, y -> inTriangle(x, y, a, tip, b) } else mask.stroke(listOf(a, tip, b), pen.width / 2)
        return Shape(maneuver, mask)
    }

    /** Ghim địa điểm: đầu tròn có lỗ, thu nhọn xuống dưới. */
    private fun pin(radius: Double, hole: Double) = Shape(Maneuver.ARRIVE, BooleanArray(SIZE * SIZE).apply {
        fill(listOf(P(.0, .0), P(1.0, 1.0)), .1) { x, y ->
            val d = hypot(x - .5, y - .36)
            val tail = y > .36 && y < 1 && abs(x - .5) <= radius * .95 * (1 - (y - .36) / .64)
            (d <= radius || tail) && d > hole
        }
    })

    private fun BooleanArray.stroke(line: List<P>, reach: Double) {
        for (i in 1 until line.size) {
            val a = line[i - 1]
            val b = line[i]
            fill(listOf(a, b), reach) { x, y -> squaredDistance(x, y, a, b) <= reach * reach }
        }
    }

    /**
     * Tô những điểm thoả [inside]. Chỉ xét ô chữ nhật quanh [around], nới thêm [margin]: xét cả
     * khung cho từng nét thì đầu xe mất nhiều giây mới vẽ xong bộ mẫu.
     */
    private inline fun BooleanArray.fill(around: List<P>, margin: Double, inside: (Double, Double) -> Boolean) {
        val columns = pixel(around.minOf { it.x } - margin)..pixel(around.maxOf { it.x } + margin)
        for (row in pixel(around.minOf { it.y } - margin)..pixel(around.maxOf { it.y } + margin)) for (column in columns) {
            if (inside(coordinate(column), coordinate(row))) this[row * SIZE + column] = true
        }
    }

    // Khung vẽ phủ từ −0,5 tới 1,5 để nét dày và đầu mũi tên không bị cắt.
    private fun coordinate(pixel: Int) = (pixel + .5) * 2 / SIZE - .5
    private fun pixel(coordinate: Double) = ((coordinate + .5) * SIZE / 2).toInt().coerceIn(0, SIZE - 1)

    /** Nửa vòng hoặc cả vòng tròn, đi ngược chiều kim đồng hồ từ bên phải. */
    private fun arc(cx: Double, cy: Double, r: Double, sweep: Double, steps: Int) =
        (0..steps).map { P(cx + r * cos(sweep * it / steps), cy - r * sin(sweep * it / steps)) }

    /** Đường gấp khúc ba điểm với góc bo tròn. */
    private fun rounded(radius: Double, a: P, corner: P, b: P): List<P> {
        val la = hypot(a.x - corner.x, a.y - corner.y)
        val lb = hypot(b.x - corner.x, b.y - corner.y)
        val r = min(radius, min(la, lb) / 2)
        val s = P(corner.x + (a.x - corner.x) / la * r, corner.y + (a.y - corner.y) / la * r)
        val e = P(corner.x + (b.x - corner.x) / lb * r, corner.y + (b.y - corner.y) / lb * r)
        val bend = (0..6).map {
            val t = it / 6.0
            val u = 1 - t
            P(u * u * s.x + 2 * t * u * corner.x + t * t * e.x, u * u * s.y + 2 * t * u * corner.y + t * t * e.y)
        }
        return listOf(a) + bend + b
    }

    private fun squaredDistance(x: Double, y: Double, a: P, b: P): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l = dx * dx + dy * dy
        val t = if (l == .0) .0 else (((x - a.x) * dx + (y - a.y) * dy) / l).coerceIn(.0, 1.0)
        val ex = a.x + t * dx - x
        val ey = a.y + t * dy - y
        return ex * ex + ey * ey
    }

    private fun inTriangle(x: Double, y: Double, a: P, b: P, c: P): Boolean {
        fun side(p: P, q: P) = (q.x - p.x) * (y - p.y) - (q.y - p.y) * (x - p.x)
        val ab = side(a, b)
        val bc = side(b, c)
        val ca = side(c, a)
        return ab >= 0 && bc >= 0 && ca >= 0 || ab <= 0 && bc <= 0 && ca <= 0
    }
}
