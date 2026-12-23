package vn.pushcluster.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarConfigTest {
    private fun table(vararg bytes: Pair<Int, Int>) = ByteArray(40).also { for ((at, value) in bytes) it[at] = value.toByte() }.joinToString("") { "%02X".format(it) }

    @Test fun flagsAreReadFromTheirBits() {
        val config = CarConfig(table(1 to 4, 16 to 0x81))
        assertTrue(config.known)
        assertTrue(config.clusterLinked)
        assertTrue(config.toString(), config.toString().startsWith("bộ số 4, cluster hiện dẫn đường: không, cluster nối đường riêng: có, dẫn đường qua đường riêng: không, kính lái: không, 0004"))
        val other = CarConfig(table(5 to 0x04, 15 to 0x01, 16 to 0xfe, 20 to 0x40)).toString()
        assertTrue(other, "bộ số 0, cluster hiện dẫn đường: có, cluster nối đường riêng: không, dẫn đường qua đường riêng: có, kính lái: có" in other)
    }

    /** Lúc xe vừa mở, bảng có thể chưa về hoặc toàn số 0: khi đó không được kết luận gì. */
    @Test fun missingTableSaysNothing() {
        for (hex in listOf("", table(), "0C01", "không phải số")) {
            val config = CarConfig(hex)
            assertFalse(hex, config.known || config.clusterLinked)
            assertEquals("chưa đọc được", config.toString())
        }
    }
}
