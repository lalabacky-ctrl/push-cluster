package vn.pushcluster.diag

import android.os.Process
import android.os.SystemClock
import vn.pushcluster.Diag
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Nghe nhật ký hệ thống trong lúc dò cluster: khi ECARX nhận lệnh mà không vẽ, lý do thường chỉ nằm ở đó.
 *
 * Giữ mỗi loại dòng một lần, kèm số lần lặp. Uid hệ thống đọc được cả nhật ký của dịch vụ cluster; app
 * thường chỉ thấy phần của chính mình.
 */
internal class SystemLog {
    private class Seen(val tag: String, val line: String, var count: Int = 0)

    private val seen = LinkedHashMap<String, Seen>()
    private var logcat: java.lang.Process? = null

    fun start() {
        stop()
        synchronized(seen) { seen.clear() }
        // Kể từ lúc app mở, để có cả phần kết nối với dịch vụ cluster.
        val opened = Date(System.currentTimeMillis() - SystemClock.elapsedRealtime() + Process.getStartElapsedRealtime())
        val since = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(opened)
        val process = try {
            ProcessBuilder("logcat", "-v", "brief", "-T", since).redirectErrorStream(true).start()
        } catch (e: IOException) {
            return Diag.log("Không đọc được nhật ký hệ thống: $e")
        }
        logcat = process
        thread(name = "system-log", isDaemon = true) {
            try {
                process.inputStream.bufferedReader().forEachLine(::take)
            } catch (_: IOException) { /* stop() vừa đóng luồng */ }
        }
    }

    fun stop() {
        logcat?.destroy()
        logcat = null
    }

    fun lines(): List<String> = synchronized(seen) { seen.values.map { if (it.count > 1) "×${it.count} ${it.line}" else it.line } }

    internal fun take(line: String) {
        val (level, tag, pid, message) = format.matchEntire(line)?.destructured ?: return
        if (tag in ignored || noise.containsMatchIn(message)) return
        if (pid.toInt() != Process.myPid() && !relevant.containsMatchIn(tag) && !relevant.containsMatchIn(message)) return
        val text = "$level/$tag: ${Privacy.scrub(message)}".take(LINE_LIMIT)
        synchronized(seen) {
            // Cùng một câu chỉ khác con số thì tính là một.
            val key = digits.replace(text, "#")
            val room = seen.size < LIMIT && seen.values.count { it.tag == tag } < TAG_LIMIT
            if (key in seen || room) seen.getOrPut(key) { Seen(tag, text) }.count++
        }
    }

    private companion object {
        const val LIMIT = 90

        /** Để một nguồn nói nhiều không chiếm hết chỗ. */
        const val TAG_LIMIT = 12
        const val LINE_LIMIT = 170
        val format = Regex("""([VDIWEF])/(.*?)\s*\(\s*(\d+)\): (.*)""")
        val digits = Regex("""\d+""")
        val relevant = Regex("""navi(?!gationBar)|(?<!push)cluster|adaptapi|\bdim\b|dim(?:interaction|service|manager)|\bhud\b|turnbyturn|guidance|CmdSmd|composeMcuData""", RegexOption.IGNORE_CASE)
        val ignored = setOf("PushCluster", "OpenGLRenderer", "Choreographer", "chatty", "libEGL", "ViewRootImpl", "ConfigStore")
        val noise = Regex("""GC freed|HostConnection|eglMakeCurrent|eglCreateContext|handleWindowVisibility""")
    }
}
