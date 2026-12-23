package vn.pushcluster.system

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.app

/**
 * Giữ app chạy suốt từ lúc mở xe, theo mục "Luôn chạy" trong Tuỳ chọn.
 *
 * Ba lớp: dịch vụ nền trước ([GuardService]) để hệ thống không dọn app khi thiếu bộ nhớ hay khi vuốt bỏ; dịch
 * vụ đọc thông báo, được Android tự dựng lại vài giây sau khi app bị buộc dừng; và quyền quản trị thiết bị để
 * Cài đặt khoá nút Buộc dừng. Cờ `persistent` không dùng được: Android bỏ qua nó ở app cài thêm.
 */
object KeepAlive {
    /** Áp dụng lựa chọn hiện tại của người dùng; gọi mỗi lần app khởi động và mỗi lần đổi. */
    fun apply(context: Context) {
        val on = context.app.prefs.keepAlive
        val service = Intent(context, GuardService::class.java)
        if (on) context.startForegroundService(service) else context.stopService(service)
        if (BuildConfig.SYSTEM_UID) lockStopButton(context, on)
    }

    /** Khi khoá, Android cũng không cho gỡ app; tắt mục "Luôn chạy" thì gỡ được như thường. */
    private fun lockStopButton(context: Context, on: Boolean) {
        val manager = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, Admin::class.java)
        try {
            if (manager.isAdminActive(admin) == on) return
            // Hàm ẩn, chỉ nhận lời gọi từ uid hệ thống. App thường phải qua một màn hình xin quyền.
            if (on) DevicePolicyManager::class.java.getMethod("setActiveAdmin", ComponentName::class.java, java.lang.Boolean.TYPE).invoke(manager, admin, false)
            else manager.removeActiveAdmin(admin)
        } catch (e: Exception) {
            Diag.log("Không khoá được nút Buộc dừng: ${e.cause ?: e}")
        }
    }
}

/** Không xin quyền quản trị nào (xem res/xml/admin.xml), chỉ để được coi là quản trị thiết bị. */
class Admin : DeviceAdminReceiver()
