package vn.pushcluster.gmaps

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.provider.Settings
import vn.pushcluster.Diag
import vn.pushcluster.Prefs

/**
 * Nhận ra Google Maps dù nó mang tên gói nào.
 *
 * Bản dùng trên màn hình xe thường đã bị đổi tên gói để cài được trên máy không có dịch vụ Google.
 * Tên các lớp bên trong vẫn còn nguyên, nên nhận theo đó. Không nhận ra thì người dùng tự chọn.
 */
class MapsApps(private val context: Context, private val prefs: Prefs) {
    class App(val packageName: String, val label: String)

    private val packages: PackageManager = context.packageManager
    private val checked = HashMap<String, Boolean>()

    fun isMaps(packageName: String): Boolean {
        prefs.mapsPackage?.let { return it == packageName }
        return checked.getOrPut(packageName) { packageName == OFFICIAL || componentsOf(packageName).any(::isMapsClass) }
    }

    /** Google Maps đang cài trên máy: mọi bản tự nhận ra, hoặc đúng bản người dùng đã chọn. */
    fun installed(): List<App> {
        val chosen = prefs.mapsPackage
        return launchable { if (chosen != null) it.packageName == chosen else it.packageName == OFFICIAL || namesOf(it).any(::isMapsClass) || checked[it.packageName] == true }
    }

    /** Mọi app mở được từ màn hình chính, để người dùng tự chọn. */
    fun choices(): List<App> = launchable { it.packageName != context.packageName }

    fun version(packageName: String): String? =
        runCatching { packages.getPackageInfo(packageName, 0).versionName }.getOrNull()

    /** Hệ thống có cho app này đăng thông báo không; null là không hỏi được. */
    fun notificationsEnabled(packageName: String): Boolean? = try {
        val service = notificationService()
        service.javaClass.getMethod("areNotificationsEnabledForPackage", String::class.java, Integer.TYPE)
            .invoke(service, packageName, uid(packageName)) as Boolean
    } catch (_: Exception) {
        null // bản `user` không có quyền hỏi về app khác
    }

    /** Bật thông báo cho Google Maps, hoặc mở màn hình cài đặt để người dùng tự bật. */
    fun enableNotifications(packageName: String) {
        try {
            val service = notificationService()
            service.javaClass.getMethod("setNotificationsEnabledForPackage", String::class.java, Integer.TYPE, java.lang.Boolean.TYPE)
                .invoke(service, packageName, uid(packageName), true)
        } catch (e: Exception) {
            Diag.log("Không tự bật được thông báo: ${e.cause ?: e}")
            val settings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun launchable(accept: (ActivityInfo) -> Boolean): List<App> =
        packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo }.filter(accept).distinctBy { it.packageName }
            .map { App(it.packageName, it.applicationInfo.loadLabel(packages).toString()) }
            .sortedBy { it.label.lowercase() }

    private fun namesOf(activity: ActivityInfo) = listOfNotNull(activity.name, activity.targetActivity)

    private fun componentsOf(packageName: String): List<String> = try {
        val info = packages.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES)
        info.activities.orEmpty().flatMap(::namesOf) + info.services.orEmpty().map { it.name }
    } catch (_: Exception) {
        emptyList() // vừa bị gỡ, hoặc danh sách quá dài để gửi qua Binder; Google Maps thì không tới mức đó
    }

    private fun uid(packageName: String) = packages.getPackageUid(packageName, 0)

    /** Hàm ẩn; chỉ app ký bằng khoá của firmware mới gọi được. */
    private fun notificationService(): Any = NotificationManager::class.java.getMethod("getService").invoke(null)!!

    companion object {
        const val OFFICIAL = "com.google.android.apps.maps"

        private fun isMapsClass(name: String) = name.startsWith("com.google.android.maps.") || name.startsWith("com.google.android.apps.gmm.")
    }
}
