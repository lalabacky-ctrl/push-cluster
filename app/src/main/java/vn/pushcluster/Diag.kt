package vn.pushcluster

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Nhật ký ngắn giữ trong bộ nhớ và logcat (`adb logcat -s PushCluster`).
 *
 * Không ghi ra file và app không có quyền mạng: nội dung thông báo dẫn đường là dữ liệu vị trí.
 */
object Diag {
    private const val LIMIT = 200
    private val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun log(message: String) {
        Log.i("PushCluster", message)
        if (lines.size == LIMIT) lines.removeFirst()
        lines.addLast("${time.format(Date())}  $message")
    }

    /** Mới nhất ở trên cùng. */
    @Synchronized
    fun text(): String = lines.reversed().joinToString("\n")
}
