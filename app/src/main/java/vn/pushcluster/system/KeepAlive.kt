package vn.pushcluster.system

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.app

/**
 * Giữ app chạy suốt từ lúc mở xe, theo mục "Luôn chạy" trong Tuỳ chọn.
 *
 * Bốn lớp: dịch vụ nền trước ([GuardService]) để hệ thống không dọn app khi thiếu bộ nhớ hay khi vuốt bỏ; dịch
 * vụ đọc thông báo, được Android tự dựng lại vài giây sau khi app bị buộc dừng; [WakeJob] để hệ thống gọi app dậy
 * đều đặn; và quyền quản trị thiết bị để Cài đặt khoá nút Buộc dừng. Cờ `persistent` không dùng được: Android bỏ
 * qua nó ở app cài thêm.
 *
 * Đầu xe ECARX có bộ lọc riêng: app ngoài danh sách của hãng có thể không nhận được tin "máy vừa mở", và bị tắt
 * khi thiếu bộ nhớ. Bộ lọc đó luôn cho qua lời gọi từ chính Android, nên hai lớp giữa vẫn dựng được app dậy.
 */
object KeepAlive {
    /** Áp dụng lựa chọn hiện tại của người dùng; gọi mỗi lần app khởi động và mỗi lần đổi. */
    fun apply(context: Context) {
        val on = context.app.prefs.keepAlive
        val service = Intent(context, GuardService::class.java)
        if (on) context.startForegroundService(service) else context.stopService(service)
        WakeJob.schedule(context, on)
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

/** Riêng việc Android gọi tới đây đã khiến app được khởi động lại nếu nó không chạy, xem [vn.pushcluster.PushApp]. */
class WakeJob : JobService() {
    override fun onStartJob(params: JobParameters?) = false
    override fun onStopJob(params: JobParameters?) = false

    companion object {
        /** "PCLS". Bản hệ thống dùng chung uid với Android, nên số này không được trùng với việc nào của hệ thống. */
        const val ID = 0x50434c53

        fun schedule(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) return jobs.cancel(ID) // không bao giờ dùng cancelAll: ở uid hệ thống nó xoá việc của cả máy
            if (jobs.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(context, WakeJob::class.java))
                .setPeriodic(JobInfo.getMinPeriodMillis()).setPersisted(true).build()
            if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) Diag.log("Không đặt được lịch tự gọi dậy")
        }
    }
}

/** Không xin quyền quản trị nào (xem res/xml/admin.xml), chỉ để được coi là quản trị thiết bị. */
class Admin : DeviceAdminReceiver()
