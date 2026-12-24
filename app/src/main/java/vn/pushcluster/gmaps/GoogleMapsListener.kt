package vn.pushcluster.gmaps

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import vn.pushcluster.Diag
import vn.pushcluster.app
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.util.Calendar
import java.util.Optional
import kotlin.concurrent.thread

/**
 * Theo dõi thông báo dẫn đường của Google Maps và chuyển thành chỉ dẫn cho cluster.
 *
 * Google Maps không có ContentProvider như Yandex Navi, thông báo là nơi duy nhất nó đưa chỉ dẫn ra
 * ngoài. Hệ thống tự khởi động và giữ dịch vụ này sống sau khi người dùng cấp quyền.
 */
class GoogleMapsListener : NotificationListenerService() {
    /** Khoá của thông báo đang dẫn đường. */
    private var session: String? = null
    private var logged: String? = null
    private val others = HashSet<String>()

    override fun onListenerConnected() {
        current = this
        Diag.log("Bắt đầu theo dõi thông báo Google Maps")
        // Vẽ sẵn bộ mũi tên mẫu ở luồng nền, để chỉ dẫn đầu tiên không phải chờ.
        thread(name = "arrows") { app.arrows }
        rescan()
    }

    /** Đọc lại từ đầu các thông báo đang hiện, sau khi người dùng đổi app bản đồ. */
    fun rescan() {
        end("Bỏ chỉ dẫn cũ")
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!app.maps.isMaps(sbn.packageName)) return noteOther(sbn)
        val n = sbn.notification
        val ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        val info = if (ongoing) readSafely(n) else null
        if (info == null) {
            // Chỉ dẫn đang hiện đã cũ: thà để trống còn hơn để người lái nhìn nhầm.
            if (sbn.key == session) end("Thông báo dẫn đường không còn chỉ dẫn")
            return
        }
        // Google Maps còn các thông báo thường trực khác (chia sẻ vị trí, tải bản đồ…); chỉ bắt đầu
        // khi thấy chỉ dẫn thật, sau đó mới nhận cả câu trạng thái như "Đang định tuyến lại…".
        if (info.isGuidance) session = sbn.key else if (sbn.key != session) return
        else if (n.isFreeDriving()) return end("Google Maps chuyển sang chạy không có điểm đến")
        app.controller.show(info)
    }

    /**
     * Chạy không có điểm đến thì Google Maps dùng lại đúng thông báo dẫn đường, nhưng chỉ ghi tên đường đang đi ở
     * tiêu đề. Câu trạng thái trong lúc dẫn đường thì ngược lại: nằm ở nội dung, tiêu đề để trống.
     */
    private fun Notification.isFreeDriving() =
        !extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank() && extras.getCharSequence(Notification.EXTRA_TEXT).isNullOrBlank()

    /** App khác đang dẫn đường: chỉ ghi lại tên, phòng khi đó chính là Google Maps mà app không nhận ra. */
    private fun noteOther(sbn: StatusBarNotification) {
        if (sbn.notification.category == Notification.CATEGORY_NAVIGATION && others.add(sbn.packageName)) {
            Diag.log("Bỏ qua thông báo dẫn đường của ${sbn.packageName}")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == session) end("Google Maps đã dừng dẫn đường")
    }

    override fun onListenerDisconnected() {
        current = null
        end("Mất quyền theo dõi thông báo")
        requestRebind(ComponentName(this, javaClass))
    }

    private fun end(reason: String) {
        if (session == null) return
        session = null
        Diag.log(reason)
        app.controller.clear()
    }

    /** Định dạng thông báo do Google tự quyết. Đọc hỏng thì ghi lại, kẻo app cứ chết đi sống lại vì cùng một thông báo. */
    private fun readSafely(n: Notification): NavInfo? = try {
        read(n)
    } catch (e: RuntimeException) {
        Diag.log("Lỗi khi đọc thông báo: $e")
        null
    }

    private fun read(n: Notification): NavInfo? {
        val standard = NotificationReader.standard(this, n).let { it to parse(it) }
        // Trường chuẩn đủ dùng thì thôi; thiếu mới dựng layout riêng của Google Maps đời cũ.
        val tries = if (standard.second.isComplete()) listOf(standard) else {
            listOfNotNull(standard, NotificationReader.custom(this, n)?.let { it to parse(it) })
        }
        val (content, info) = tries.firstOrNull { it.second.isComplete() }
            ?: tries.firstOrNull { it.second?.isGuidance == true }
            ?: tries.firstOrNull { it.second != null }
            ?: tries.first()

        // Ghi nguyên văn mỗi khi sang bước mới, để còn chỉnh parser nếu Google đổi định dạng.
        val step = "${info?.maneuver} ${info?.text}"
        if (step != logged) {
            logged = step
            Diag.log("${content.lines} → ${info?.maneuver?.label ?: "không hiểu"}, ${info?.distanceMeters ?: "?"} m, \"${info?.text.orEmpty()}\"")
        }
        return info
    }

    private fun NavInfo?.isComplete() = this != null && isGuidance && maneuver != Maneuver.UNKNOWN

    private fun parse(content: NotificationContent): NavInfo? {
        val now = Calendar.getInstance()
        val icon = content.icons.firstNotNullOfOrNull(::recognize)
        return NotificationParser.parse(content.lines, icon, now[Calendar.HOUR_OF_DAY] * 60 + now[Calendar.MINUTE])
    }

    private fun recognize(bitmap: Bitmap): IconGuess? {
        val image = bitmap.toPixels()
        val id = IconMemory.id(image)
        app.icons.chosen(id)?.let { return IconGuess(it, taught = true) }
        // Biểu tượng mới: nhận diện một lần rồi nhớ.
        val match = matches[id] ?: Optional.ofNullable(app.arrows.classify(image)).also {
            matches.put(id, it)
            app.icons.remember(id, bitmap, it.orElse(null))
        }
        return match.map { IconGuess(it.maneuver, taught = false, it.exit) }.orElse(null)
    }

    private val matches = LruCache<String, Optional<ArrowClassifier.Match>>(100)

    companion object {
        /** Dịch vụ đang chạy, do hệ thống tạo ra; null khi chưa được cấp quyền. */
        var current: GoogleMapsListener? = null
            private set
    }
}
