package vn.pushcluster.diag

/** Báo cáo được gửi cho người khác xem, nên bỏ những gì định danh xe hoặc cho biết xe đang ở đâu. */
internal object Privacy {
    private val vin = Regex("""\b(?=[A-Z0-9]*\d)(?=[A-Z0-9]*[A-Z])[A-HJ-NPR-Z0-9]{17}\b""")
    private val coordinate = Regex("""-?\b\d{1,3}\.\d{4,}""")

    private val identity = Regex("""(?:vin|sn|uid)$|serial|imei|imsi|iccid|mac|token|account|phone""", RegexOption.IGNORE_CASE)

    fun scrub(s: String) = s.replace(vin, "<số khung>").replace(coordinate, "<toạ độ>")

    /** Dòng `[tên]: [giá trị]` của getprop có nêu đích danh chiếc xe không: số khung, số máy, mã đầu xe… */
    fun identifies(property: String) = identity.containsMatchIn(property.substringBefore("]:"))
}
