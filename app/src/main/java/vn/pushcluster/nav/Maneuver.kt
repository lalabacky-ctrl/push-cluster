package vn.pushcluster.nav

/**
 * Hướng rẽ và mã mũi tên (turn ID) tương ứng của cụm đồng hồ ECARX.
 *
 * Chỉ dùng những mã mà Sunray thực sự gửi lên xe. ECARX còn nhiều mã khác (141–214) nhưng chưa
 * kiểm chứng được cluster có vẽ hay không, xem docs/PHAN-TICH-SUNRAY.md.
 */
enum class Maneuver(val turnId: Int, val label: String) {
    /** Không nhận ra: thà không vẽ còn hơn vẽ sai hướng. Sunray cũng gửi −1 khi chưa có thao tác. */
    UNKNOWN(-1, "Chưa rõ hướng"),
    LEFT(102, "Rẽ trái"),
    RIGHT(103, "Rẽ phải"),
    SLIGHT_LEFT(104, "Chếch trái"),
    SLIGHT_RIGHT(105, "Chếch phải"),
    SHARP_LEFT(106, "Ngoặt trái"),
    SHARP_RIGHT(107, "Ngoặt phải"),
    UTURN_LEFT(108, "Quay đầu trái"),
    STRAIGHT(109, "Đi thẳng"),
    ROUNDABOUT(112, "Vòng xuyến"),
    ARRIVE(115, "Đến nơi"),
    UTURN_RIGHT(119, "Quay đầu phải"),
}
