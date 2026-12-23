package vn.pushcluster.gmaps

import vn.pushcluster.nav.Maneuver

/**
 * Hiểu câu chỉ đường bằng chữ (tiếng Việt, tiếng Anh): hướng rẽ và tên đường.
 *
 * Nhiều phiên bản Google Maps chỉ ghi tên đường ("Nguyễn Trãi về phía Lê Lợi") còn hướng rẽ nằm ở
 * biểu tượng; khi đó [maneuver] trả về null và [ArrowClassifier] sẽ quyết định.
 */
internal object Instruction {
    private class Rule(pattern: String, val pick: (MatchResult) -> Maneuver) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private fun isRight(m: MatchResult) =
        m.groupValues.drop(1).any { it.equals("phải", ignoreCase = true) || it.equals("right", ignoreCase = true) }

    private fun sided(pattern: String, left: Maneuver, right: Maneuver) =
        Rule(pattern) { if (isRight(it)) right else left }

    private fun fixed(pattern: String, maneuver: Maneuver) = Rule(pattern) { maneuver }

    private const val VN_SIDE = """(?:về\s+|sang\s+|theo\s+)?(?:phía\s+|hướng\s+)?(?:bên\s+)?(trái|phải)(?!\p{L})"""

    /** Thứ tự quan trọng: "điểm đến ở bên phải" không phải rẽ phải, "đi làn bên phải để rẽ trái" là rẽ trái. */
    private val rules = listOf(
        fixed("""(?:đã|sắp)\s+(?:đến|tới)|(?:đến|tới)\s+nơi|(?:điểm|đích)\s+đến|\barriv(?:e|ed|ing)\b|\byour destination\b|\bdestination (?:is|will be)\b""", Maneuver.ARRIVE),
        fixed("""vòng\s+(?:xuyến|xoay)|bùng\s+binh|\broundabout\b|\btraffic circle\b|\brotary\b""", Maneuver.ROUNDABOUT),
        fixed("""(?:quay\s+đầu|vòng\s+(?:ngược\s+)?lại|chữ\s+u(?!\p{L})).*(?:bên|sang)\s+phải|\bu-?\s?turn\b.*\bto the right\b""", Maneuver.UTURN_RIGHT),
        fixed("""quay\s+đầu|vòng\s+(?:ngược\s+)?lại|chữ\s+u(?!\p{L})|\bu-?\s?turn\b""", Maneuver.UTURN_LEFT),
        sided("""(?:ngoặt|gấp)\s+$VN_SIDE|\bsharp\s+(left|right)\b""", Maneuver.SHARP_LEFT, Maneuver.SHARP_RIGHT),
        sided("""chếch\s+$VN_SIDE|(?:hơi|nhẹ)\s+(?:rẽ\s+)?$VN_SIDE|\bslight\s+(left|right)\b|\bbear\s+(left|right)\b""", Maneuver.SLIGHT_LEFT, Maneuver.SLIGHT_RIGHT),
        sided("""(?:rẽ|quẹo|cua)\s+$VN_SIDE|\bturn\s+(left|right)\b""", Maneuver.LEFT, Maneuver.RIGHT),
        sided("""(?:đi|giữ|bám|chạy|tiếp\s+tục|ra)\s+(?:\p{L}+\s+){0,2}?$VN_SIDE|\b(?:keep|stay|fork|merge|exit)\s+(?:to\s+the\s+|on\s+the\s+)?(left|right)\b|\b(?:ramp|exit|lanes?)\s+on\s+the\s+(left|right)\b""", Maneuver.SLIGHT_LEFT, Maneuver.SLIGHT_RIGHT),
        fixed("""đi\s+thẳng|tiếp\s+tục|đi\s+về\s+hướng|nhập\s+(?:vào|làn)|\bstraight\b|\bcontinue\b|\bhead\s+(?:north|south|east|west)|\bmerge\b""", Maneuver.STRAIGHT),
    )

    /**
     * Null nếu dòng này không mở đầu bằng một câu lệnh: "Hoàng Văn Thụ về phía Vòng xoay Lăng Cha Cả"
     * chỉ là tên đường, không có nghĩa là sắp vào vòng xoay.
     */
    fun maneuver(line: String): Maneuver? {
        val arrival = rules[0]
        if (arrival.regex.containsMatchIn(line)) return Maneuver.ARRIVE
        if (!command.containsMatchIn(line)) return null
        return rules.firstNotNullOfOrNull { rule -> rule.regex.find(line)?.let(rule.pick) }
    }

    private val ordinals = mapOf(
        "nhất" to 1, "hai" to 2, "ba" to 3, "tư" to 4, "bốn" to 4, "năm" to 5, "sáu" to 6,
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6,
    )
    private val roundaboutExit = Regex(
        """lối\s+ra\s+(?:thứ\s+|số\s+)?(\d|nhất|hai|ba|tư|bốn|năm|sáu)(?!\p{L})|\b(?:(\d)(?:st|nd|rd|th)|(first|second|third|fourth|fifth|sixth))\s+exit\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun exitNumber(instruction: String): Int? = roundaboutExit.find(instruction)
        ?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)?.lowercase()
        ?.let { it.toIntOrNull() ?: ordinals[it] }

    /** Phần mở đầu là câu lệnh ("Rẽ phải vào", "At the roundabout, take the 2nd exit onto"), không phải tên đường. */
    private val command = Regex(
        """^(?:(?:rẽ|quẹo|cua|ngoặt|chếch|hơi|quay\s+đầu|vòng\s+(?:ngược\s+)?lại|tại\s+vòng|tại\s+bùng|đi\s+(?:thẳng|theo|về|tiếp|chếch|vào)|tiếp\s+tục|giữ|bám|ra\s+(?:khỏi|theo)|nhập)(?!\p{L})|""" +
            """(?:turn|slight|sharp|bear|keep|stay|merge|continue|head|take|make|use|at\s+the|exit\s+the|enter|fork|go)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val roadAfter = Regex("""(?:^|\s)(?:vào|trên|lên|onto|on)\s+(?!phía|hướng|the\s+(?:left|right))(.+)$""", RegexOption.IGNORE_CASE)
    private val roadFollow = Regex("""(?:^|\s)(?:theo|for)\s+(?:biển\s+(?:báo|chỉ\s+dẫn)\s+(?:cho|đến|tới|đi)\s+)?(?!phía|hướng|bên|lối|làn|nhánh)(.+)$""", RegexOption.IGNORE_CASE)
    /** "Đi về hướng Bến Thành" có địa danh để hiện; "Đi về hướng Đông Bắc" thì không. */
    private val toward = Regex(
        """\s*(?:về\s+phía|(?:đi\s+)?về\s+hướng(?!(?:\s+(?:đông|tây|nam|bắc))+$)|hướng\s+(?:về|đi|tới)|towards?)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val commandOnly = Regex(
        """^(?:(?:rẽ|quẹo|cua|ngoặt|chếch)\s+(?:gấp\s+|ngoặt\s+|chếch\s+)?$VN_SIDE|quay\s+đầu(?:\s+xe)?|đi\s+thẳng|tiếp\s+tục(?:\s+đi\s+thẳng)?|(?:turn|slight|sharp|keep|bear)\s+(?:left|right)|make\s+a\s+u-?\s?turn|continue(?:\s+straight)?)[\s,.:]*""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Chữ ngắn nhất còn hữu ích cho cluster: tên đường sắp vào, kèm số lối ra nếu là vòng xuyến.
     * Không tách được thì giữ nguyên câu.
     */
    fun shortText(instruction: String): String {
        val road = road(instruction)
        val exit = if (rules[1].regex.containsMatchIn(instruction)) exitNumber(instruction) else null
        return when {
            exit == null -> road
            road == instruction -> "Lối $exit"
            else -> "Lối $exit · $road"
        }
    }

    private fun road(instruction: String): String {
        var rest = instruction
        if (command.containsMatchIn(instruction)) {
            rest = lastMatch(roadAfter, instruction)
                ?: roadFollow.find(instruction)?.groupValues?.get(1)
                ?: commandOnly.replaceFirst(instruction, "").ifBlank { instruction }
        }
        val m = toward.find(rest) ?: return rest.trim()
        // "Nguyễn Trãi về phía Lê Lợi" → "Nguyễn Trãi"; chỉ có "về phía Lê Lợi" → "Lê Lợi".
        val before = rest.substring(0, m.range.first).trim(' ', ',', '.')
        return if (before.isEmpty() || command.containsMatchIn(before)) m.groupValues[1].trim() else before
    }

    /** Tên đường đứng sau giới từ cuối cùng: "Rẽ trái tại Vincom vào Lê Lợi" → "Lê Lợi". */
    private fun lastMatch(regex: Regex, s: String): String? {
        var found: String? = null
        var rest = s
        while (true) {
            val next = regex.find(rest)?.groupValues?.get(1) ?: return found
            found = next
            rest = next
        }
    }
}
