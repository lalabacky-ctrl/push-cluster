package vn.pushcluster.cluster

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

class NaviPacketTest {
    private fun hex(packet: ByteArray) = packet.joinToString(" ") { "%02x".format(it) }
    private fun guide(maneuver: Maneuver, toTurn: Int?, toEnd: Int?, seconds: Int?, road: String) =
        hex(NaviPacket.guide(NavInfo(maneuver, toTurn, "", toEnd, seconds), road))

    /** Các gói mẫu do chính thư viện ECARX của IHU689G dựng ra. */
    @Test fun bytesMatchTheLibraryOfTheCar() {
        assertEquals("03 18 00 08 40 02 28 fa 00 0c 30 10 44 00 75 00 6f 00 6e 20 00 67 00 20 00 f5 00", guide(Maneuver.LEFT, 200, 3_400, 720, "Duong "))
        assertEquals(
            "03 28 00 0a e0 07 80 01 80 79 60 10 10 01 b0 01 dd 1e 6e 20 00 67 00 20 00 4c 00 30 ea 00 20 00 4c 00 e3 40 1e 69 00 29 00 00 00",
            guide(Maneuver.ARRIVE, 1_200, 12_500, 7_230, "Đường Lê Lợi"),
        )
        assertEquals("03 10 00 0c 92 70 6c e0 c0 01 08 10 41 00 74 00 00 00 00", guide(Maneuver.ROUNDABOUT, 999, 999, 30, "A"))
        assertEquals("lối ra 3", 13, NaviPacket.arrowOf(Maneuver.ROUNDABOUT, 3))
        assertEquals("03 08 00 00 00 00 00 00 00 00 02", hex(NaviPacket.ENDED))
        assertEquals("0e 08 00 00 00 00 08 00 00 00 00", hex(NaviPacket.STARTED))
        assertEquals("0e 08 00 00 00 00 04 00 00 00 00", hex(NaviPacket.STOPPED))
        assertEquals("0e 08 00 00 00 00 00 00 00 00 00", hex(NaviPacket.IDLE))
    }

    @Test fun clusterReadsWhatWasSent() {
        assertEquals("chưa rõ hướng thì không vẽ mũi tên", "mũi tên 0, 80 m, còn 0 m 1 phút, 'Le Loi'", read(Maneuver.UNKNOWN, 80, null, null, "Le Loi"))
        assertEquals("mũi tên 3, 999 m, còn 5,4 km 13 phút, ' '", read(Maneuver.RIGHT, 999, 5_350, 750, " "))
        assertEquals("mũi tên 9, 1,0 km, còn 10,0 km 7199 phút, 'QL1A'", read(Maneuver.STRAIGHT, 1_000, 9_950, 431_940, "QL1A"))
        assertEquals("mũi tên 39, 23,0 km, còn 1500,0 km 120 phút, 'x'", read(Maneuver.UTURN_RIGHT, 23_900, 1_500_400, 432_000, "x"))
        assertEquals("mũi tên 2, 0 m, còn 0 m 1 phút, '${"t".repeat(31)}'", read(Maneuver.LEFT, 0, 0, 0, "t".repeat(50)))
        assertEquals("chưa rõ khoảng cách thì không vẽ mũi tên kèm 0 m", "mũi tên 0, 0 m, còn 3,4 km 12 phút, 'x'", read(Maneuver.RIGHT, null, 3_400, 720, "x"))
        assertEquals("mũi tên 23, 0 m, còn 0 m 1 phút, 'x'", read(Maneuver.ARRIVE, null, null, null, "x"))
        assertEquals("không chẻ đôi một chữ", "mũi tên 2, 0 m, còn 0 m 1 phút, '${"t".repeat(30)}'", read(Maneuver.LEFT, 0, 0, 0, "t".repeat(30) + "😀"))
    }

    @Test fun everyDirectionHasItsOwnArrow() {
        val arrows = Maneuver.entries.associateWith(NaviPacket::arrowOf)
        assertEquals(Maneuver.entries.size, arrows.values.toSet().size)
        assertEquals(0, arrows[Maneuver.UNKNOWN])
        assertEquals((11..20).toList(), (1..10).map { NaviPacket.arrowOf(Maneuver.ROUNDABOUT, it) })
        assertEquals("chỉ có hình cho mười lối", listOf(36, 36, 36), listOf(null, 0, 11).map { NaviPacket.arrowOf(Maneuver.ROUNDABOUT, it) })
        assertEquals("số lối ra không đổi mũi tên khác", 2, NaviPacket.arrowOf(Maneuver.LEFT, 3))
    }

    private fun read(maneuver: Maneuver, toTurn: Int?, toEnd: Int?, seconds: Int?, road: String) =
        readNavi(NaviPacket.guide(NavInfo(maneuver, toTurn, "", toEnd, seconds), road))
}

/** Đọc gói dẫn đường như cluster. Sai độ dài, số thứ tự khung hay tổng kiểm tra là hỏng. */
internal fun readNavi(packet: ByteArray): String {
    val type = packet[0].toInt()
    assertEquals(packet.size - 3, (packet[1].toInt() and 0xff) + (packet[2].toInt() and 0xff) * 256)
    val body = packet.drop(3)
    if (type == 14) return "trạng thái ${body[3]}"
    assertEquals(3, type)
    val bits = body.take(8).joinToString("") { (it.toInt() and 0xff).toString(2).padStart(8, '0') }
    fun field(from: Int, size: Int) = bits.substring(from, from + size).toInt(2)
    assertEquals(0, field(0, 4))
    if (field(4, 1) == 0) return "hết, cờ ${body[7]}".also { assertEquals(8, body.size) }
    fun distance(meters: Int, tenths: Int) = if (meters == 1) "${tenths / 10} m".also { assertEquals(0, tenths % 10) } else "${tenths / 10},${tenths % 10} km"
    val length = field(56, 5)
    return "mũi tên ${field(5, 6)}, ${distance(field(28, 1), field(29, 14))}, còn ${distance(field(11, 1), field(12, 16))} ${field(43, 13)} phút, '${readFrames(body, 8, length)}'"
}

/** Chữ trong một khối gồm nhiều khung 8 byte, phần đầu của khối dài [head] byte. */
internal fun readFrames(block: List<Byte>, head: Int, length: Int): String {
    fun Byte.value() = toInt() and 0xff
    val frames = block.chunked(8)
    frames.drop(1).forEachIndexed { i, frame -> assertEquals("số thứ tự khung", i + 1 shl 4, frame[0].value()) }
    val data = frames.flatMapIndexed { i, frame -> if (i == 0) frame.drop(head) else frame.drop(1) }
    assertEquals("đủ khung, không thừa", (2 * length + 1 - (8 - head) + 6) / 7 + 1, frames.size)
    val sum = block.sumOf { it.value() } - data.drop(2 * length).sumOf { it.value() }
    assertEquals("tổng kiểm tra", sum and 0xff, data[2 * length].value())
    assertEquals("phần thừa là số 0", 0, data.drop(2 * length + 1).sumOf { it.value() })
    return String(data.take(2 * length).toByteArray(), Charsets.UTF_16LE)
}
