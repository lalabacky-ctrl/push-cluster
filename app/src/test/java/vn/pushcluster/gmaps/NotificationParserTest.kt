package vn.pushcluster.gmaps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.pushcluster.nav.Maneuver.*
import vn.pushcluster.nav.NavInfo

class NotificationParserTest {
    private val now = 14 * 60
    private val right = IconGuess(RIGHT, taught = false)
    private val expected = NavInfo(RIGHT, 200, "Nguyễn Trãi", 3400, 12 * 60)

    private fun parse(vararg lines: String, icon: IconGuess? = null, nowMinutes: Int = now) =
        NotificationParser.parse(lines.toList(), icon, nowMinutes)

    /** Cùng một chỉ dẫn, theo những cách bày Google Maps từng dùng hoặc có thể dùng. */
    @Test fun everyLayoutGivesTheSameResult() {
        val layouts = listOf(
            listOf("200 m", "Nguyễn Trãi", "12 phút · 3,4 km · 14:12"),
            listOf("Nguyễn Trãi", "200 m", "12 phút · 3,4 km · 14:12"),
            listOf("200 m · Nguyễn Trãi về phía Lê Lợi", "12 phút · 3,4 km · Đến lúc 14:12"),
            listOf("200 m - Nguyễn Trãi", "về phía Lê Lợi", "12 phút (3,4 km) 14:12", "Google Maps"),
            listOf("200 m", "Rẽ phải vào Nguyễn Trãi", "14:12 · 3,4 km"),
            listOf("Trong 200 m, rẽ phải vào Nguyễn Trãi", "14:12 · 12 phút · 3,4 km"),
            listOf("200 m rẽ phải vào Nguyễn Trãi", "Đến lúc 14:12 • 3,4 km"),
            listOf("200\u00A0m", "Nguyễn Trãi", "12\u202Fphút\u00A0·\u00A03,4\u00A0km"),
            listOf("\u200E200 m\u200E", "Nguyễn Trãi\nvề phía Lê Lợi", "12 min · 3.4 km · 2:12 PM ETA"),
            listOf("200 m", "Turn right onto Nguyễn Trãi", "12 min · 3.4 km · 14:12 ETA"),
        )
        for (lines in layouts) assertEquals("$lines", expected, NotificationParser.parse(lines, right, now))
    }

    @Test fun maneuverComesFromTextWithoutIcon() {
        assertEquals(expected, parse("200 m", "Rẽ phải vào Nguyễn Trãi", "12 phút · 3,4 km"))
        assertEquals(UNKNOWN, parse("200 m", "Nguyễn Trãi")!!.maneuver)
    }

    @Test fun taughtIconBeatsCommandWhichBeatsRecognizedIcon() {
        assertEquals(LEFT, parse("200 m", "Rẽ phải vào Nguyễn Trãi", icon = IconGuess(LEFT, taught = true))!!.maneuver)
        assertEquals(RIGHT, parse("200 m", "Rẽ phải vào Nguyễn Trãi", icon = IconGuess(LEFT, taught = false))!!.maneuver)
        assertEquals(LEFT, parse("200 m", "Nguyễn Trãi", icon = IconGuess(LEFT, taught = false))!!.maneuver)
        // Tên đường có chữ giống câu lệnh thì vẫn phải theo biểu tượng.
        assertEquals(LEFT, parse("200 m", "Hoàng Văn Thụ về phía Vòng xoay Lăng Cha Cả", icon = IconGuess(LEFT, taught = false))!!.maneuver)
        assertEquals(LEFT, parse("200 m", "Straight St", icon = IconGuess(LEFT, taught = false))!!.maneuver)
    }

    @Test fun roadNamesWithNumbersOrDashesStayWhole() {
        for (road in listOf("3 Tháng 2", "Đường 30 Tháng 4", "Cao tốc Hà Nội - Hải Phòng", "Quốc lộ 1A", "Đường D5", "Số 7", "CT.01 · QL5B", "Quốc lộ 1 (AH1)", "Đường D5 (Khu dân cư) nối dài")) {
            assertEquals(NavInfo(RIGHT, 50, road, 9000, 600), parse("50 m", road, "10 phút · 9,0 km", icon = right))
        }
    }

    @Test fun arrivalAfterMidnight() =
        assertEquals(20 * 60, parse("50 m", "Lê Lợi", "3 km · 0:10", nowMinutes = 23 * 60 + 50)!!.remainingSeconds)

    @Test fun roundaboutAndArrival() {
        assertEquals(
            NavInfo(ROUNDABOUT, 300, "Lối 3 · Điện Biên Phủ", 5000, 480, exit = 3),
            parse("300 m", "Tại vòng xuyến, đi theo lối ra thứ 3 vào Điện Biên Phủ", "8 phút · 5 km"),
        )
        assertEquals("chỉ có biểu tượng thì không biết lối ra thứ mấy", null, parse("300 m", "Điện Biên Phủ", icon = IconGuess(ROUNDABOUT, taught = false))!!.exit)
        assertEquals("lối ra của đường cao tốc không phải của vòng xuyến", null, parse("300 m", "Rẽ phải theo lối ra 3 vào Điện Biên Phủ")!!.exit)
        assertEquals(ARRIVE, parse("Bạn đã đến nơi")!!.maneuver)
    }

    /** Google Maps chỉ ghi tên đường, hướng ra nằm trong hình. */
    @Test fun roundaboutExitComesFromThePictureWhenTheTextHasNone() {
        val icon = IconGuess(ROUNDABOUT, taught = false, exit = SLIGHT_LEFT)
        assertEquals(
            NavInfo(ROUNDABOUT, 300, "Chếch trái · Điện Biên Phủ", 5000, 480, exitSide = SLIGHT_LEFT),
            parse("300 m", "Điện Biên Phủ", "8 phút · 5 km · 14:08", icon = icon),
        )
        assertEquals("Chếch trái", parse("300 m", icon = icon)!!.text)
        val numbered = parse("300 m", "Tại vòng xuyến, đi theo lối ra thứ 3 vào Điện Biên Phủ", icon = icon)!!
        assertEquals("số lối ra rõ hơn hướng", NavInfo(ROUNDABOUT, 300, "Lối 3 · Điện Biên Phủ", exit = 3), numbered)
        assertNull("câu chữ nói rẽ phải thì hình vòng xuyến đã bị nhận nhầm", parse("300 m", "Rẽ phải vào Lê Lợi", icon = icon)!!.exitSide)
    }

    /** Vào hầm: Google Maps bỏ trống tiêu đề, ghi câu trạng thái, nhưng vẫn để hình mũi tên và dòng tóm tắt. */
    @Test fun arrowIsHeldBackWhileTheDistanceIsUnknown() {
        val lost = parse("", "Đang chờ vị trí…", "12 phút · 3,4 km · 14:12", icon = right)!!
        assertEquals(NavInfo(RIGHT, null, "Đang chờ vị trí…", 3400, 720), lost)
        assertTrue(lost.isGuidance)
        assertEquals(UNKNOWN, lost.arrow)
        assertEquals(RIGHT, parse("0 m", "Lê Lợi", icon = right)!!.arrow)
        val arrived = parse("", "Bến Thành", icon = IconGuess(ARRIVE, taught = false))!!
        assertEquals("đến nơi thì không cần khoảng cách", ARRIVE, arrived.arrow)
    }

    @Test fun statusTextIsNotGuidance() {
        val status = parse("Đang định tuyến lại…")!!
        assertFalse(status.isGuidance)
        assertEquals("Đang định tuyến lại…", status.text)
        assertFalse(parse("Đang chia sẻ vị trí của bạn", "Google Maps", icon = IconGuess(ARRIVE, taught = false))!!.isGuidance)
        assertFalse(parse("Đang tải bản đồ ngoại tuyến xuống", "35%")!!.isGuidance)
    }

    @Test fun tripSummaryIsEnoughOnlyWithAnArrow() {
        val straight = IconGuess(STRAIGHT, taught = false)
        assertEquals(NavInfo(STRAIGHT, null, "Bến Thành", null, 60 * 60), parse("về hướng Bến Thành", "3:00 CH", icon = straight))
        assertTrue(parse("về hướng Bến Thành", "3:00 CH", icon = straight)!!.isGuidance)
        assertTrue(parse("về hướng Bến Thành", "12 phút · 3,4 km")!!.isGuidance)
        assertFalse(parse("Đang chia sẻ vị trí của bạn", "Đến 3:00 CH")!!.isGuidance)
        assertFalse(parse("Đang chia sẻ vị trí của bạn", "Đến 3:00 CH", icon = IconGuess(ARRIVE, taught = false))!!.isGuidance)
    }

    @Test fun emptyNotification() {
        assertNull(parse())
        assertNull(parse("", " ", "Google Maps"))
        assertNull(parse("12 phút · 3,4 km · 14:12"))
    }
}
