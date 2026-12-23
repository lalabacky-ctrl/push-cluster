package vn.pushcluster

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import vn.pushcluster.gmaps.GoogleMapsListener

/** Quyền đọc thông báo. Android không cho xin bằng hộp thoại như quyền thường. */
object ListenerAccess {
    /** Cách cuối cùng, cho head unit đã cắt mất màn hình cài đặt quyền này. */
    const val ADB_COMMAND = "adb shell cmd notification allow_listener vn.pushcluster/vn.pushcluster.gmaps.GoogleMapsListener"

    fun granted(context: Context): Boolean = manager(context).isNotificationListenerAccessGranted(component(context))

    /** Tự cấp hoặc mở màn hình cài đặt. Trả về false nếu chỉ còn cách dùng [ADB_COMMAND]. */
    fun request(context: Context): Boolean = grantSelf(context) || openSettings(context)

    /**
     * Gọi đều đặn khi mục "Luôn chạy" bật: tự cấp quyền nếu được, và nối lại phần đọc thông báo nếu Android đã
     * thôi khởi động nó, chẳng hạn vì app từng chết mấy lần liền.
     */
    fun keepRunning(context: Context) {
        val now = SystemClock.elapsedRealtime()
        when {
            // Đang chạy cũng chưa chắc có quyền: gỡ app rồi cài lại ngay thì Android vẫn nối lại, nhưng không đưa thông báo.
            !granted(context) -> grantSelf(context)
            GoogleMapsListener.current != null -> missingSince = 0
            missingSince == 0L -> missingSince = now
            now - missingSince >= PATIENCE_MS -> {
                Diag.log("Phần đọc thông báo không chạy, đang nối lại")
                missingSince = 0
                // Tắt rồi bật thành phần này thì Android nối lại từ đầu.
                for (state in listOf(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)) {
                    context.packageManager.setComponentEnabledSetting(component(context), state, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }

    private var missingSince = 0L

    private fun grantSelf(context: Context): Boolean {
        if (!BuildConfig.SYSTEM_UID) return false
        try {
            // Hàm ẩn, hệ thống chỉ nhận lời gọi từ uid hệ thống.
            NotificationManager::class.java
                .getMethod("setNotificationListenerAccessGranted", ComponentName::class.java, Boolean::class.javaPrimitiveType)
                .invoke(manager(context), component(context), true)
        } catch (e: ReflectiveOperationException) {
            Diag.log("Không tự cấp được quyền đọc thông báo: ${e.cause ?: e}")
        }
        return granted(context)
    }

    private fun openSettings(context: Context): Boolean = try {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private const val PATIENCE_MS = 50_000L

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun component(context: Context) = ComponentName(context, GoogleMapsListener::class.java)
}
