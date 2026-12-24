package vn.pushcluster.nav

/** Một bước dẫn đường, đã tách khỏi nguồn (Google Maps) lẫn đích (cluster). `null` là không rõ. */
data class NavInfo(
    val maneuver: Maneuver,
    /** Khoảng cách tới điểm rẽ, mét. */
    val distanceMeters: Int?,
    /** Tên đường, hoặc câu trạng thái như "Đang định tuyến lại…". */
    val text: String,
    /** Quãng đường còn lại tới đích, mét. */
    val remainingMeters: Int? = null,
    /** Thời gian còn lại tới đích, giây. */
    val remainingSeconds: Int? = null,
    /** Lối ra thứ mấy của vòng xuyến. */
    val exit: Int? = null,
    /** Ra khỏi vòng xuyến theo hướng nào, khi không rõ lối thứ mấy. */
    val exitSide: Maneuver? = null,
) {
    /**
     * Mũi tên để vẽ cạnh số mét. Lúc mất định vị (vào hầm), Google Maps vẫn để hình mũi tên nhưng bỏ trống khoảng
     * cách, mà cluster không có cách ghi "không rõ", chỉ ghi được 0 m: thà chưa vẽ còn hơn để người lái tưởng phải
     * rẽ ngay.
     */
    val arrow: Maneuver
        get() = if (distanceMeters == null && maneuver != Maneuver.ARRIVE) Maneuver.UNKNOWN else maneuver

    /**
     * Có chỉ dẫn thật, không phải câu trạng thái hay thông báo khác của Google Maps. Lúc mới xuất phát
     * có thể chưa có khoảng cách tới điểm rẽ, chỉ có mũi tên và giờ đến.
     */
    val isGuidance: Boolean
        get() = distanceMeters != null || remainingMeters != null ||
            (remainingSeconds != null && maneuver != Maneuver.UNKNOWN && maneuver != Maneuver.ARRIVE)
}
