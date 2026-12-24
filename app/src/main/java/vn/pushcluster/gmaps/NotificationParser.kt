package vn.pushcluster.gmaps

import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.text.Normalizer

/**
 * Hướng rẽ đọc từ biểu tượng; [taught] là do người dùng tự chọn cho đúng biểu tượng này, [exit] là hướng ra khỏi
 * vòng xuyến.
 */
data class IconGuess(val maneuver: Maneuver, val taught: Boolean, val exit: Maneuver? = null)

/**
 * Biến các dòng chữ của thông báo dẫn đường Google Maps thành [NavInfo].
 *
 * Trên Android 9, các bản Google Maps từ 2020 tới 2025 đều ghi khoảng cách ở tiêu đề, tên đường hoặc câu chỉ dẫn ở
 * nội dung, thời lượng · quãng đường · giờ đến ở dòng phụ. Google không công bố định dạng này nên có thể đổi bất cứ
 * lúc nào; vì vậy parser không dựa vào vị trí mà nhận từng mẩu theo hình dạng: khoảng cách, thời lượng, giờ đến,
 * phần còn lại là chỉ dẫn.
 */
object NotificationParser {
    private val separators = Regex("""\s*[·•|()\n]\s*|\s+[-–—]\s+""")
    private val spaces = Regex("""[\s\u00A0\u202F\u2007\u2009]+""")
    private val invisible = Regex("""[\u200B-\u200F\u202A-\u202E\u2060-\u2069\uFEFF]""")
    private val appNames = setOf("google maps", "maps", "bản đồ", "google bản đồ", "google")

    /**
     * @param lines các dòng chữ theo thứ tự ưu tiên: tiêu đề, nội dung, dòng phụ
     * @param icon mũi tên đọc được từ biểu tượng, nếu có
     * @param nowMinutes phút hiện tại trong ngày, để đổi giờ đến thành thời gian còn lại
     */
    fun parse(lines: List<String>, icon: IconGuess?, nowMinutes: Int): NavInfo? {
        var toTurn: Int? = null
        var remaining: Int? = null
        var seconds: Int? = null
        var arrival: Int? = null
        val words = mutableListOf<String>()

        for (line in lines.map(::normalize).filter { it.isNotEmpty() }.distinct()) {
            if (line.lowercase() in appNames) continue
            val distances = mutableListOf<Int>()
            var hasTime = false
            var wordsStart = -1
            var wordsEnd = -1
            var start = 0
            for (sep in separators.findAll(line).map { it.range.first to it.range.last + 1 } + (line.length to line.length)) {
                val piece = line.substring(start, sep.first).trim()
                val pieceStart = start
                start = sep.second
                if (piece.isEmpty()) continue
                val duration = Quantities.duration(piece)
                val distance = Quantities.distance(piece)
                val clock = Quantities.clockMinutes(piece)
                when {
                    distance != null -> distances += distance
                    duration != null -> { seconds = seconds ?: duration; hasTime = true }
                    clock != null -> { arrival = arrival ?: clock; hasTime = true }
                    else -> {
                        if (wordsStart < 0) wordsStart = pieceStart
                        wordsEnd = sep.first
                    }
                }
            }
            // Dòng có thời gian là dòng tóm tắt chuyến đi: khoảng cách cuối là quãng đường còn lại.
            if (hasTime && distances.isNotEmpty()) remaining = remaining ?: distances.removeAt(distances.lastIndex)
            for (d in distances) if (toTurn == null) toTurn = d else remaining = remaining ?: d

            if (wordsStart >= 0) {
                // Dấu ngoặc đóng là chỗ ngắt, nhưng nếu thuộc về tên đường, như "Quốc lộ 1 (AH1)", thì phải giữ.
                val closing = line.startsWith(")", wordsEnd) && '(' in line.substring(wordsStart, wordsEnd)
                val text = line.substring(wordsStart, if (closing) wordsEnd + 1 else wordsEnd).trim()
                val split = Quantities.splitLeadingDistance(text)
                if (split != null && toTurn == null) {
                    toTurn = split.first
                    words += split.second
                } else {
                    words += text
                }
            }
        }

        val instruction = words.joinToString(" ")
        if (toTurn == null && instruction.isEmpty()) return null
        val maneuver = icon?.maneuver.takeIf { icon?.taught == true }
            ?: words.firstNotNullOfOrNull(Instruction::maneuver)
            ?: icon?.maneuver
            ?: Maneuver.UNKNOWN
        val exit = if (maneuver == Maneuver.ROUNDABOUT) Instruction.exitNumber(instruction) else null
        // Qua vòng xuyến, Google Maps thường chỉ ghi tên đường; ra hướng nào thì chỉ có trong hình.
        val exitSide = if (maneuver == Maneuver.ROUNDABOUT && exit == null) icon?.exit else null
        return NavInfo(
            maneuver = maneuver,
            distanceMeters = toTurn,
            text = listOfNotNull(exitSide?.label, Instruction.shortText(instruction)).filter(String::isNotEmpty).joinToString(" · "),
            remainingMeters = remaining,
            remainingSeconds = seconds ?: arrival?.let { ((it - nowMinutes + DAY_MINUTES) % DAY_MINUTES) * 60 },
            exit = exit,
            exitSide = exitSide,
        )
    }

    private fun normalize(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFC).replace(invisible, "").replace(spaces) { if ('\n' in it.value) "\n" else " " }.trim()

    private const val DAY_MINUTES = 24 * 60
}
