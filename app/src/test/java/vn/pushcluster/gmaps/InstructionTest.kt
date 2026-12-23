package vn.pushcluster.gmaps

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.Maneuver.*

class InstructionTest {
    private fun check(instruction: String, maneuver: Maneuver?, text: String) {
        assertEquals("hướng của \"$instruction\"", maneuver, Instruction.maneuver(instruction))
        assertEquals("chữ của \"$instruction\"", text, Instruction.shortText(instruction))
    }

    @Test fun vietnamese() {
        check("Rẽ phải vào Nguyễn Trãi", RIGHT, "Nguyễn Trãi")
        check("Rẽ trái tại Vincom vào Lê Lợi", LEFT, "Lê Lợi")
        check("Rẽ trái", LEFT, "Rẽ trái")
        check("Rẽ Phải", RIGHT, "Rẽ Phải")
        check("Rẽ chếch sang phải vào Lê Duẩn", SLIGHT_RIGHT, "Lê Duẩn")
        check("Chếch sang trái", SLIGHT_LEFT, "Chếch sang trái")
        check("Rẽ ngoặt sang trái vào Hai Bà Trưng", SHARP_LEFT, "Hai Bà Trưng")
        check("Rẽ gấp bên phải", SHARP_RIGHT, "Rẽ gấp bên phải")
        check("Ngoặt gấp sang phải vào Phố Huế", SHARP_RIGHT, "Phố Huế")
        check("Quay đầu", UTURN_LEFT, "Quay đầu")
        check("Vòng ngược lại tại Cầu Giấy", UTURN_LEFT, "Vòng ngược lại tại Cầu Giấy")
        check("Quay đầu xe tại Trường Chinh", UTURN_LEFT, "tại Trường Chinh")
        check("Tiếp tục đi thẳng", STRAIGHT, "Tiếp tục đi thẳng")
        check("Đi về hướng Bắc trên Nguyễn Trãi về phía Lê Lợi", STRAIGHT, "Nguyễn Trãi")
        check("Đi về hướng Tây Bắc lên Cách Mạng Tháng 8 về phía Hẻm 285", STRAIGHT, "Cách Mạng Tháng 8")
        check("Đi về hướng Bến Thành", STRAIGHT, "Bến Thành")
        check("Đi về hướng Nam Kỳ Khởi Nghĩa", STRAIGHT, "Nam Kỳ Khởi Nghĩa")
        check("Đi về hướng Đông Bắc", STRAIGHT, "Đi về hướng Đông Bắc")
        check("Rẽ trái để tiếp tục đi trên Tô Hiến Thành", LEFT, "Tô Hiến Thành")
        check("Giữ bên trái để tiếp tục trên CT01", SLIGHT_LEFT, "CT01")
        check("Nhập vào QL51", STRAIGHT, "QL51")
        check("Đi theo làn bên trái để rẽ phải vào QL1A", RIGHT, "QL1A")
        check("Đi tiếp về bên phải tại ngã ba, đi theo biển báo cho Hải Phòng", SLIGHT_RIGHT, "Hải Phòng")
        check("Tại vòng xuyến, đi theo lối ra thứ 2 vào Điện Biên Phủ", ROUNDABOUT, "Lối 2 · Điện Biên Phủ")
        check("Tại vòng xoay, đi theo lối ra thứ nhất", ROUNDABOUT, "Lối 1")
        check("Tại bùng binh, lấy lối ra thứ 3 lên Võ Văn Kiệt", ROUNDABOUT, "Lối 3 · Võ Văn Kiệt")
        check("Điểm đến ở bên phải", ARRIVE, "Điểm đến ở bên phải")
        check("Đích đến sẽ ở bên trái", ARRIVE, "Đích đến sẽ ở bên trái")
        check("Bạn đã đến nơi", ARRIVE, "Bạn đã đến nơi")
    }

    @Test fun english() {
        check("Turn right onto High St", RIGHT, "High St")
        check("Turn left at the light onto Main St toward Market Sq", LEFT, "Main St")
        check("Slight right onto A4", SLIGHT_RIGHT, "A4")
        check("Sharp left", SHARP_LEFT, "Sharp left")
        check("Keep left at the fork to continue on E19", SLIGHT_LEFT, "E19")
        check("Take the ramp on the right to I-5", SLIGHT_RIGHT, "Take the ramp on the right to I-5")
        check("Make a U-turn at 5th Ave", UTURN_LEFT, "at 5th Ave")
        check("Head north on High St", STRAIGHT, "High St")
        check("Merge onto I-80 E", STRAIGHT, "I-80 E")
        check("At the roundabout, take the 2nd exit onto Station Rd", ROUNDABOUT, "Lối 2 · Station Rd")
        check("You have arrived", ARRIVE, "You have arrived")
        check("Your destination is on the left", ARRIVE, "Your destination is on the left")
    }

    @Test fun roadNameAloneGivesNoManeuver() {
        check("Nguyễn Trãi", null, "Nguyễn Trãi")
        check("Nguyễn Trãi về phía Lê Lợi", null, "Nguyễn Trãi")
        check("về phía Lê Lợi", null, "Lê Lợi")
        check("về hướng Bến Thành", null, "Bến Thành")
        check("Nguyễn Trãi về hướng Bến Thành", null, "Nguyễn Trãi")
        check("Cao tốc Hà Nội - Hải Phòng", null, "Cao tốc Hà Nội - Hải Phòng")
        check("Đường Phải Đông", null, "Đường Phải Đông")
        check("Hoàng Văn Thụ về phía Vòng xoay Lăng Cha Cả", null, "Hoàng Văn Thụ")
        check("High St towards Market Sq", null, "High St")
        check("Wright Ave", null, "Wright Ave")
        check("Leftwich Ln", null, "Leftwich Ln")
    }
}
