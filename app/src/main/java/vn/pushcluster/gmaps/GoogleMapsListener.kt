package vn.pushcluster.gmaps

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import vn.pushcluster.Diag
import vn.pushcluster.app
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import java.util.Calendar
import java.util.Optional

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

    override fun onListenerConnected() {
        Diag.log("Bắt đầu theo dõi thông báo Google Maps")
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != GOOGLE_MAPS) return
        val n = sbn.notification
        if (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) == 0) return

        val info = read(n) ?: return
        // Google Maps còn các thông báo thường trực khác (chia sẻ vị trí, tải bản đồ…); chỉ bắt đầu
        // khi thấy chỉ dẫn thật, sau đó mới nhận cả câu trạng thái như "Đang định tuyến lại…".
        if (info.isGuidance) session = sbn.key else if (sbn.key != session) return
        app.controller.show(info)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == session) end("Google Maps đã dừng dẫn đường")
    }

    override fun onListenerDisconnected() {
        end("Mất quyền theo dõi thông báo")
        requestRebind(ComponentName(this, javaClass))
    }

    private fun end(reason: String) {
        if (session == null) return
        session = null
        Diag.log(reason)
        app.controller.clear()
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
        val match = matches.getOrPut(id) {
            // Biểu tượng mới: nhận diện một lần rồi nhớ.
            Optional.ofNullable(app.arrows.classify(image)).also { app.icons.remember(id, bitmap, it.orElse(null)) }
        }.orElse(null) ?: return null
        return IconGuess(match.maneuver, taught = false)
    }

    private val matches = HashMap<String, Optional<ArrowClassifier.Match>>()

    companion object {
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
    }
}
