package vn.pushcluster.gmaps

import org.junit.Assert.assertEquals
import org.junit.Test

class QuantitiesTest {
    private fun <T> check(expected: Map<String, T>, actual: (String) -> T) =
        expected.forEach { (text, value) -> assertEquals("\"$text\"", value, actual(text)) }

    @Test fun distance() = check(
        mapOf(
            "200 m" to 200, "200m" to 200, "0 m" to 0, "Trong 200 m" to 200, "In 200 m" to 200, "50 mét nữa" to 50,
            "1,2 km" to 1200, "1.2 km" to 1200, "12 km" to 12_000, "1.200 m" to 1200, "1,200 m" to 1200,
            "1.200 km" to 1200, "1.234,5 km" to 1_234_500, "1,234.5 km" to 1_234_500,
            "0.3 mi" to 483, "500 ft" to 152, "100 yd" to 91, "2 dặm" to 3219,
            "5 phút" to null, "3 Tháng 2" to null, "14:35" to null, "200 mm" to null, "QL 1 m" to null,
            "200" to null, "999999999999999999999 km" to null, "" to null,
        ),
        Quantities::distance,
    )

    @Test fun duration() = check(
        mapOf(
            "12 phút" to 720, "12 min" to 720, "1 giờ 5 phút" to 3900, "1 hr 5 min" to 3900, "1 h" to 3600, "2 tiếng" to 7200,
            "1 ngày 2 giờ" to 93_600, "còn 12 phút" to 720, "12 phút nữa" to 720, "0 phút" to 0,
            "200 m" to null, "" to null, "Giờ" to null, "12" to null, "3 Tháng 2" to null, "99999999999 giờ" to null,
        ),
        Quantities::duration,
    )

    @Test fun arrivalClock() = check(
        mapOf(
            "14:35" to 875, "14:35 ETA" to 875, "Đến lúc 14:35" to 875, "2:35 PM" to 875, "2:35 CH" to 875, "2:35 pm ETA" to 875,
            "12:10 AM" to 10, "12:10 SA" to 10, "12:10 CH" to 730, "9:05" to 545, "00:05" to 5,
            "25:00" to null, "14:75" to null, "1:200" to null, "12 phút" to null, "" to null,
        ),
        Quantities::clockMinutes,
    )

    @Test fun leadingDistance() = check(
        mapOf(
            "200 m rẽ phải" to (200 to "rẽ phải"),
            "Trong 1,5 km, rẽ phải vào Lê Lợi" to (1500 to "rẽ phải vào Lê Lợi"),
            "In 300 ft, turn left" to (91 to "turn left"),
            "200 m" to null, "Lê Lợi" to null, "3 Tháng 2" to null,
        ),
        Quantities::splitLeadingDistance,
    )
}
