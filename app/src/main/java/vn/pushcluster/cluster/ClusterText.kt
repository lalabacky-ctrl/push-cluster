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
