package vn.pushcluster.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongPacketTest {
    private fun hex(title: String, artist: String) = SongPacket.encode(title, artist).joinToString(" ") { "%02x".format(it) }

    /** Các gói mẫu do chính thư viện ECARX của IHU689G dựng ra. Khối từ 4 chữ trở lên giống hệt gói thật ghi được trên IHU629G. */
    @Test fun bytesMatchTheLibraryOfTheCar() {
        assertEquals(
            "01 30 00 07 20 41 00 42 00 43 00 10 44 00 41 00 00 00 00 07 32 41 00 42 00 43 00 10 44 00 45 00 46 00 de 07 24 20 00 20 00 20 00 10 20 00 bb 00 00 00 00",
            hex("ABCD", "ABCDEF"),
        )
        assertEquals(
            "01 38 00 07 38 90 21 20 00 38 00 10 34 00 30 00 20 00 6d 20 00 69 00 00 00 00 00 07 32 4b 00 49 00 45 00 10 55 00 20 00 38 00 cf 07 24 20 00 20 00 20 00 10 20 00 bb 00 00 00 00",
            hex("← 840 m", "KIEU 8"),
        )
        assertEquals(
            "chữ quá ngắn thì thêm dấu cách cho đủ bốn",
            "01 30 00 07 20 41 00 20 00 20 00 10 20 00 d8 00 00 00 00 07 22 42 00 20 00 20 00 10 20 00 db 00 00 00 00 07 24 20 00 20 00 20 00 10 20 00 bb 00 00 00 00",
            hex("A", "B"),
        )
    }

    @Test fun longTextIsCutToWhatTheCarSends() {
        val packet = SongPacket.encode("t".repeat(40), "a".repeat(40))
        assertEquals(listOf("t".repeat(31), "a".repeat(19), "    "), readSong(packet))
        assertEquals("cả ba khối không quá 54 chữ", 54, readSong(packet).sumOf(String::length))
        assertEquals(listOf("ngắn", "a".repeat(31), "    "), readSong(SongPacket.encode("ngắn", "a".repeat(40))))
        assertEquals("không chẻ đôi một chữ", "t".repeat(30), readSong(SongPacket.encode("t".repeat(30) + "😀", ""))[0])
    }

    @Test fun nothingIsEverEmpty() {
        assertEquals(listOf("    ", "    ", "    "), readSong(SongPacket.encode("", "")))
        for (length in 0..31) assertTrue(readSong(SongPacket.encode("x".repeat(length), "Lê Lợi"))[1] == "Lê Lợi")
    }
}

/** Đọc gói như cluster: tên bài, ca sĩ, album. Sai độ dài, số thứ tự khung hay tổng kiểm tra là hỏng. */
internal fun readSong(packet: ByteArray): List<String> {
    assertEquals(1, packet[0].toInt())
    assertEquals(packet.size - 3, (packet[1].toInt() and 0xff) + (packet[2].toInt() and 0xff) * 256)
    val frames = packet.drop(3).chunked(8)
    val starts = frames.indices.filter { frames[it][0].toInt() == 7 }
    assertEquals("đúng ba khối", 3, starts.size)
    return starts.mapIndexed { kind, start ->
        val head = frames[start][1].toInt() and 0xff
        assertEquals(kind, head and 7 shr 1)
        readFrames(frames.subList(start, starts.getOrElse(kind + 1) { frames.size }).flatten(), 2, head shr 3)
    }
}
