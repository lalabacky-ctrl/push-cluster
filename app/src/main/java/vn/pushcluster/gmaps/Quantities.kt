package vn.pushcluster.gmaps

import kotlin.math.roundToInt

/** Đọc khoảng cách, thời lượng và giờ đến từ chữ, theo cách viết tiếng Việt lẫn tiếng Anh. */
internal object Quantities {
    private const val NUMBER = """\d+(?:[.,]\d+)*"""
    private const val DISTANCE_UNIT = """km|km\.|m|mét|met|mi|miles?|dặm|ft|feet|yd|yards?|км|м"""
    private const val LEAD = """(?:in|trong|sau|còn|còn lại|khoảng|about|~|≈)"""

    const val DISTANCE = """($NUMBER)\s*($DISTANCE_UNIT)(?![\p{L}\d])"""

    private val wholeDistance = Regex("""^$LEAD?\s*$DISTANCE\s*(?:nữa|left|away)?\.?$""", RegexOption.IGNORE_CASE)
    private val leadingDistance = Regex("""^$LEAD?\s*$DISTANCE\s*(?:nữa)?\s*[,:.]?\s+(.+)$""", RegexOption.IGNORE_CASE)

    private val duration = Regex(
        """^(?:còn|còn lại|khoảng|about|~|≈)?\s*""" +
            """(?:(\d+)\s*(?:ngày|days?|d))?\s*""" +
            """(?:(\d+)\s*(?:giờ|tiếng|hours?|hrs?|h|g))?\s*""" +
            """(?:(\d+)\s*(?:phút|minutes?|mins?|ph|p))?\s*""" +
            """(?:nữa|còn lại|left|remaining)?\.?$""",
        RegexOption.IGNORE_CASE,
    )
    private val clock = Regex(
        """(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?![\d:])\s*(am|pm|a\.m\.|p\.m\.|sa|ch)?(?!\p{L})""",
        RegexOption.IGNORE_CASE,
    )

    /** Mét, nếu cả đoạn chữ chỉ là một khoảng cách. */
    fun distance(s: String): Int? = wholeDistance.find(s)?.let { meters(it.groupValues[1], it.groupValues[2]) }

    /** "200 m rẽ phải", "Trong 200 m, rẽ phải" → (200, "rẽ phải"). */
    fun splitLeadingDistance(s: String): Pair<Int, String>? = leadingDistance.find(s)?.let { m ->
        meters(m.groupValues[1], m.groupValues[2])?.let { it to m.groupValues[3].trim() }
    }

    /** Giây, nếu cả đoạn chữ chỉ là một thời lượng. */
    fun duration(s: String): Int? {
        val (d, h, m) = duration.find(s)?.destructured ?: return null
        if (d.isEmpty() && h.isEmpty() && m.isEmpty()) return null
        val seconds = (d.toLongOrNull() ?: 0) * 86_400 + (h.toLongOrNull() ?: 0) * 3_600 + (m.toLongOrNull() ?: 0) * 60
        return seconds.takeIf { it <= Int.MAX_VALUE }?.toInt()
    }

    /** Phút trong ngày của mốc giờ có trong đoạn chữ, ví dụ "14:35 ETA", "Đến lúc 2:35 CH". */
    fun clockMinutes(s: String): Int? {
        val m = clock.find(s) ?: return null
        var hour = m.groupValues[1].toInt()
        when (m.groupValues[3].lowercase().replace(".", "")) {
            "pm", "ch" -> if (hour < 12) hour += 12
            "am", "sa" -> if (hour == 12) hour = 0
        }
        return hour * 60 + m.groupValues[2].toInt()
    }

    private fun meters(number: String, unit: String): Int? {
        val u = unit.lowercase().trimEnd('.')
        val factor = when (u) {
            "km", "км" -> 1000.0
            "mi", "mile", "miles", "dặm" -> 1609.344
            "ft", "feet" -> 0.3048
            "yd", "yard", "yards" -> 0.9144
            else -> 1.0
        }
        val value = number(number, smallUnit = factor <= 1.0) ?: return null
        return (value * factor).takeIf { it <= 40_000_000 }?.roundToInt()
    }

    /**
     * "8,2" và "8.2" đều là 8.2. Với đơn vị nhỏ (m, ft, yd) đúng ba chữ số sau dấu là phân cách
     * hàng nghìn: "1.200 m" là 1200 m, còn "1.200 km" là 1,2 km.
     */
    private fun number(s: String, smallUnit: Boolean): Double? {
        val lastSep = s.indexOfLast { it == '.' || it == ',' }
        if (lastSep < 0) return s.toDoubleOrNull()
        val seps = s.count { it == '.' || it == ',' }
        val sameSep = s.filter { it == '.' || it == ',' }.toSet().size == 1
        val grouped = s.length - lastSep - 1 == 3 && (smallUnit || seps > 1) && sameSep
        if (grouped) return s.filter(Char::isDigit).toDoubleOrNull()
        return (s.substring(0, lastSep).filter(Char::isDigit) + "." + s.substring(lastSep + 1)).toDoubleOrNull()
    }
}
