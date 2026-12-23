package vn.pushcluster.nav

/**
 * Hướng rẽ và mã mũi tên (turn ID) tương ứng của cụm đồng hồ ECARX.
 *
 * Chỉ dùng những mã mà Sunray thực sự gửi lên xe. ECARX còn nhiều mã khác (141–214) nhưng chưa
 * kiểm chứng được cluster có vẽ hay không, xem docs/PHAN-TICH-SUNRAY.md.
 */
enum class Maneuver(val turnId: Int, val label: String, /** Tên hình trong assets/maneuvers. */ val picture: String?) {
    /** Không nhận ra: thà không vẽ còn hơn vẽ sai hướng. Sunray cũng gửi −1 khi chưa có thao tác. */
    UNKNOWN(-1, "Chưa rõ hướng", null),
    LEFT(102, "Rẽ trái", "turn_left"),
    RIGHT(103, "Rẽ phải", "turn_right"),
    SLIGHT_LEFT(104, "Chếch trái", "turn_slight_left"),
    SLIGHT_RIGHT(105, "Chếch phải", "turn_slight_right"),
    SHARP_LEFT(106, "Ngoặt trái", "turn_sharp_left"),
    SHARP_RIGHT(107, "Ngoặt phải", "turn_sharp_right"),
    UTURN_LEFT(108, "Quay đầu trái", "turn_u_turn_counterclockwise"),
    STRAIGHT(109, "Đi thẳng", "straight"),
    ROUNDABOUT(112, "Vòng xuyến", "roundabout_counterclockwise"),
    ARRIVE(115, "Đến nơi", "destination"),
    UTURN_RIGHT(119, "Quay đầu phải", "turn_u_turn_clockwise"),
}
