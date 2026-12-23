package vn.pushcluster.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongPacketTest {
    private fun hex(title: String, artist: String) = SongPacket.encode(title, artist).joinToString(" ") { "%02x".format(it) }

    /** Các gói mẫu do một đoạn mã khác dựng ra, đoạn mã đó dựng lại đúng từng byte gói thật ghi được trên xe. */
    @Test fun bytesMatchTheFormatOfTheCar() {
        assertEquals("01 18 00 07 08 41 00 50 00 00 00 07 0a 42 00 53 00 00 00 07 0c 20 00 33 00 00 00", hex("A", "B"))
        assertEquals(
            "tổng kiểm tra rơi vào khung mới thì khung đó vẫn có số thứ tự",
            "01 28 00 07 18 41 00 42 00 43 00 10 f5 00 00 00 00 00 00 07 32 41 00 42 00 43 00 10 44 00 45 00 46 00 de 07 0c 20 00 33 00 00 00",
            hex("ABC", "ABCDEF"),
        )
        assertEquals(
            "01 30 00 07 38 90 21 20 00 38 00 10 34 00 30 00 20 00 6d 20 00 69 00 00 00 00 00 07 32 4b 00 49 00 45 00 10 55 00 20 00 38 00 cf 07 0c 20 00 33 00 00 00",
            hex("← 840 m", "KIEU 8"),
        )
    }

    @Test fun longTextIsCutToWhatTheCarSends() {
        val packet = SongPacket.encode("t".repeat(40), "a".repeat(40))
        assertEquals(listOf("t".repeat(31), "a".repeat(23), " "), readSong(packet))
        assertEquals("gói dài nhất app nhạc của xe từng gửi", 3 + 18 * 8, packet.size)
        assertEquals(listOf("ngắn", "a".repeat(31), " "), readSong(SongPacket.encode("ngắn", "a".repeat(40))))
        assertEquals("không chẻ đôi một chữ", "t".repeat(30), readSong(SongPacket.encode("t".repeat(30) + "😀", ""))[0])
    }

    @Test fun nothingIsEverEmpty() {
        assertEquals(listOf(" ", " ", " "), readSong(SongPacket.encode("", "")))
        for (length in 0..31) assertTrue(readSong(SongPacket.encode("x".repeat(length), "Lê Lợi"))[1] == "Lê Lợi")
    }
}

/** Đọc gói như cluster: tên bài, ca sĩ, album. Sai độ dài, số thứ tự khung hay tổng kiểm tra là hỏng. */
internal fun readSong(packet: ByteArray): List<String> {
    fun Byte.value() = toInt() and 0xff
    assertEquals(1, packet[0].value())
    assertEquals(packet.size - 3, packet[1].value() + packet[2].value() * 256)
    val frames = packet.drop(3).chunked(8)
    return List(3) { kind ->
        val start = frames.withIndex().filter { (_, frame) -> frame[0].value() == 7 }[kind].index
        val length = frames[start][1].value() shr 3
        assertEquals(kind, frames[start][1].value() and 7 shr 1)
        val block = frames.drop(start).take(1 + (2 * length + 1) / 7)
        block.drop(1).forEachIndexed { i, frame -> assertEquals(i + 1 shl 4, frame[0].value()) }
        val data = block.flatMapIndexed { i, frame -> frame.drop(if (i == 0) 2 else 1) }
        val sum = block.flatten().sumOf { it.value() } - data.drop(2 * length).sumOf { it.value() }
        assertEquals("tổng kiểm tra", sum and 0xff, data[2 * length].value())
        assertTrue(data.drop(2 * length + 1).all { it.value() == 0 })
        String(data.take(2 * length).toByteArray(), Charsets.UTF_16LE)
    }
}
