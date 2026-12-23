package vn.pushcluster.cluster

import org.junit.Assert.assertEquals
import org.junit.Test

class ClusterTextTest {
    @Test fun stripsVietnameseDiacritics() {
        assertEquals("Duong Nguyen Trai, Quan Dong Da", ClusterText.stripDiacritics("Đường Nguyễn Trãi, Quận Đống Đa"))
        assertEquals("aeiouy AEIOUY", ClusterText.stripDiacritics("ẵệỉợữỹ ẴỆỈỢỮỸ"))
    }

    @Test fun shortTextStaysStill() {
        val m = Marquee(window = 6)
        repeat(10) { assertEquals("Le Loi", m.next("Le Loi")) }
        assertEquals("", m.next(""))
    }

    @Test fun longTextHoldsScrollsThenRests() {
        val m = Marquee(window = 4, holdTicks = 2, restTicks = 3)
        assertEquals(
            listOf("ABCD", "ABCD", "ABCD", "BCDE", "CDE ", "DE  ", "E   ", "   A", "  AB", " ABC", "ABCD", "ABCD", "ABCD", "ABCD", "BCDE"),
            List(15) { m.next("ABCDE") },
        )
        assertEquals("đổi chữ thì chạy lại từ đầu", "XYZW", m.next("XYZWV"))
    }
}
