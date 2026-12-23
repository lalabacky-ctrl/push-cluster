package vn.pushcluster.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import vn.pushcluster.ListenerAccess
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.ui.MainActivity

/** Dịch vụ nền trước: giữ app sống, và chữa phần đọc thông báo nếu nó ngừng chạy. */
class GuardService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val wake = WakeReceiver()
    private val changed = { showNotification() }
    private var shown: String? = null

    private val check = object : Runnable {
        override fun run() {
            ListenerAccess.keepRunning(this@GuardService)
            showNotification()
            handler.postDelayed(this, CHECK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications().createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.guard_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        // Hai sự kiện này không khai báo trong manifest được.
        registerReceiver(wake, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_USER_PRESENT) })
        app.controller.listeners += changed
        handler.postDelayed(check, FIRST_CHECK_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(ID, notification(status()))
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(check)
        app.controller.listeners -= changed
        unregisterReceiver(wake)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun status() = when {
        !ListenerAccess.granted(this) -> getString(R.string.guard_no_access)
        app.controller.active != null -> getString(R.string.delivered, app.controller.active?.title)
        !app.prefs.enabled -> getString(R.string.guard_paused)
        else -> getString(R.string.guard_waiting)
    }

    /** Chỉ dẫn đổi mỗi giây, còn dòng trạng thái thì hiếm khi. */
    private fun showNotification() {
        val status = status()
        if (status != shown) notifications().notify(ID, notification(status))
    }

    private fun notification(status: String): Notification {
        shown = status
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.app_name)).setContentText(status).setContentIntent(open).setOngoing(true).build()
    }

    private fun notifications() = getSystemService(NotificationManager::class.java)

    private companion object {
        const val CHANNEL = "guard"
        const val ID = 1

        /** Chờ Android tự nối phần đọc thông báo, việc nó làm ngay khi app khởi động. */
        const val FIRST_CHECK_MS = 5_000L
        const val CHECK_MS = 30_000L
    }
}
