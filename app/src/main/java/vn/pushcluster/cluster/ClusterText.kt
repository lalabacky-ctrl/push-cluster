package vn.pushcluster.cluster

import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo
import java.text.Normalizer

internal object ClusterText {
    private val marks = Regex("""\p{M}+""")

    /** "Đường Nguyễn Trãi" → "Duong Nguyen Trai", cho cluster không có font tiếng Việt. */
    fun stripDiacritics(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").replace('đ', 'd').replace('Đ', 'D')
}

/** Chữ gửi lên cluster, theo tuỳ chọn bỏ dấu của người dùng. */
internal fun NavInfo.clusterText(prefs: Prefs) = if (prefs.stripDiacritics) ClusterText.stripDiacritics(text) else text

/** Cắt cho vừa [limit] mà không chẻ đôi một chữ gồm hai mã UTF-16. */
internal fun String.fit(limit: Int): String = take(limit).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }

/** Tên đường trong gói dẫn đường: chữ chạy trong ô [window] ký tự, hoặc cả tên nếu người dùng chọn vậy. */
internal class RoadName(window: Int, private val prefs: Prefs) {
    private val marquee = Marquee(window)

    /** Mỗi lần gọi là một nhịp. */
    fun next(info: NavInfo): String {
        val text = info.clusterText(prefs)
        val name = when {
            !prefs.fullText -> marquee.next(text)
            text.length <= LIMIT -> text
            else -> text.fit(LIMIT - 3) + "..."
        }
        return name.ifBlank { " " }
    }

    private companion object {
        /** Gói dẫn đường không chứa được tên dài hơn. */
        const val LIMIT = 31
    }
}

/**
 * Chữ chạy: ô tên đường trên cluster chỉ hiện được vài ký tự nên phải cuộn. Hết mỗi vòng thì nghỉ
 * lâu như Sunray, để cluster không động đậy liên tục trước mắt người lái.
 */
internal class Marquee(private val window: Int, private val holdTicks: Int = 4, private val restTicks: Int = 15) {
    private var source = ""
    private var offset = 0
    private var hold = 0

    /** Khung chữ cho nhịp hiện tại; mỗi lần gọi là một nhịp. */
    fun next(text: String): String {
        if (text != source) {
            source = text
            offset = 0
            hold = holdTicks
        }
        if (text.length <= window) return text
        val loop = "$text   "
        val frame = String(CharArray(window) { loop[(offset + it) % loop.length] })
        if (hold > 0) {
            hold--
        } else {
            offset = (offset + 1) % loop.length
            if (offset == 0) hold = restTicks
        }
        return frame
    }
}
