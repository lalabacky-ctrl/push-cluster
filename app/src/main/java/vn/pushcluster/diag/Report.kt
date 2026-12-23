package vn.pushcluster.diag

import android.annotation.SuppressLint
import android.app.Notification
import android.content.pm.PackageManager
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Process
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.ListenerAccess
import vn.pushcluster.PushApp
import vn.pushcluster.cluster.CarConfig
import vn.pushcluster.cluster.Device
import vn.pushcluster.gmaps.GoogleMapsListener

/**
 * Gom những gì cần để tìm lỗi từ xa: đời máy, các hàm ECARX xe này có, màn hình phụ, nhật ký.
 *
 * Phần quan trọng xếp trước, vì mã QR có thể không đủ chỗ cho phần cuối. Không lấy số khung, số máy hay
 * toạ độ, nhưng nhật ký của app có tên đường vừa đi; màn hình báo cáo nói rõ điều đó.
 */
internal class Report(private val app: PushApp) {
    fun lines(): List<String> = buildList {
        add("Push Cluster ${BuildConfig.VERSION_NAME} ${BuildConfig.FLAVOR}, uid ${Process.myUid()}")
        add("${Device.current.model} | ${Build.MODEL} | ${Build.BRAND} | ${Build.DEVICE} | Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) | ${Build.DISPLAY} | ${Build.TYPE} ${Build.TAGS}")
        val prefs = app.prefs
        add("Tuỳ chọn: ${prefs.route}, đẩy=${prefs.enabled}, bỏ dấu=${prefs.stripDiacritics}, cả câu=${prefs.fullText}, HUD=${prefs.hud}, ô=${prefs.spot}, luôn chạy=${prefs.keepAlive}")
        add("Cấu hình xe: ${CarConfig.current}")
        val routes = app.routes
        for ((name, state) in routes.states) add("$name: ${state.label}")
        if (routes.amap.listeners.isNotEmpty()) add("Nơi nghe bản tin AMap: ${routes.amap.listeners.joinToString()}")
        add("Kết quả dò: ${app.probe.answer ?: "chưa trả lời"}, màn hình phụ vẽ được: ${app.probe.screens}")
        add("Trạng thái cluster: ${routes.ecarx.facts()}")
        add("Dịch vụ vẽ cluster của Android: ${clusterRenderer()}")
        add("ECARX đã đọc: ${routes.ecarx.fieldsRead.sorted().joinToString(" ").ifEmpty { "chưa đọc trường nào" }}")
        add("Các lần app khởi động (số giây từ lúc máy chạy): ${prefs.starts.joinToString()}")

        section("Bản đồ", ::maps)
        section("Màn hình") { app.getSystemService(DisplayManager::class.java).displays.map(Any::toString) }
        section("Tín hiệu của xe khi dò") { app.probe.carSignals }
        val types = ApiDump.types(routes.ecarx.api + routes.geely.api)
        section("Hàm ECARX") { types.map(ApiDump::describe) }
        section("Nhật ký hệ thống khi dò") { app.probe.systemLog }
        section("Nhật ký") { Diag.text().lines().take(40) }
        section("Gói liên quan", ::packages)
        section("Dịch vụ đang nối", ::boundServices)
        section("Dịch vụ", ::services)
        section("Thuộc tính", ::properties)
        section("Phần khác của ECARX") { ApiDump.related(types).map(ApiDump::describe) }
        section("Hằng số ECARX") { (types + ApiDump.related(types)).mapNotNull(ApiDump::constants) }
    }.flatMap { wrap(Privacy.scrub(it)) }

    /** Cắt dòng dài ở khoảng trắng. */
    private fun wrap(line: String) = buildList {
        var rest = line
        while (rest.length > LINE_LIMIT) {
            val cut = rest.lastIndexOf(' ', LINE_LIMIT).takeIf { it > LINE_LIMIT / 2 } ?: LINE_LIMIT
            add(rest.take(cut))
            rest = rest.drop(cut).trimStart()
        }
        add(rest)
    }

    /** Một phần đọc hỏng thì vẫn còn các phần khác. */
    private fun MutableList<String>.section(title: String, read: () -> List<String>) {
        add("== $title")
        addAll(try { read() } catch (e: Exception) { listOf("không đọc được: ${e.cause ?: e}") })
    }

    /** Android cho ô tô có đường riêng để vẽ lên cluster, nhưng chỉ dùng được khi hãng khai dịch vụ thật ở đây. */
    @SuppressLint("DiscouragedApi")
    private fun clusterRenderer(): String = try {
        val car = app.packageManager.getResourcesForApplication("com.android.car")
        car.getString(car.getIdentifier("instrumentClusterRendererService", "string", "com.android.car"))
    } catch (_: PackageManager.NameNotFoundException) { "không có com.android.car" } catch (_: Resources.NotFoundException) { "không khai" }

    private fun maps(): List<String> = buildList {
        add("Quyền đọc thông báo: ${ListenerAccess.granted(app)}, đang chạy: ${GoogleMapsListener.current != null}")
        for (maps in app.maps.installed()) {
            add("${maps.packageName} | ${maps.label} | ${app.maps.version(maps.packageName)} | thông báo bật: ${app.maps.notificationsEnabled(maps.packageName)}")
        }
        // Chỉ nêu nội dung thông báo của app bản đồ, không đụng tới của app khác.
        for (sbn in runCatching { GoogleMapsListener.current?.activeNotifications }.getOrNull().orEmpty()) {
            val n = sbn.notification
            if (app.maps.isMaps(sbn.packageName)) {
                @Suppress("DEPRECATION") // hàm thay thế ghi lỗi vào nhật ký mỗi khi gặp giá trị không phải chữ
                val content = n.extras.keySet().mapNotNull { key -> (n.extras.get(key) as? CharSequence)?.let { "$key=$it" } }
                add("Đang hiện: id=${sbn.id} loại=${n.category} cờ=${n.flags} kênh=${n.channelId} $content")
            } else if (n.category == Notification.CATEGORY_NAVIGATION) {
                add("App khác đang dẫn đường: ${sbn.packageName}")
            }
        }
    }

    private fun packages(): List<String> = app.packageManager.getInstalledPackages(0)
        .filter { relevant.containsMatchIn(it.packageName) }
        .map { "${it.packageName} ${it.versionName}" }.sorted().take(60)

    @SuppressLint("PrivateApi")
    private fun services(): List<String> {
        @Suppress("UNCHECKED_CAST")
        val names = Class.forName("android.os.ServiceManager").getMethod("listServices").invoke(null) as Array<String>
        return listOf(names.filter(relevant::containsMatchIn).sorted().joinToString(" "))
    }

    private fun properties(): List<String> =
        output("getprop") { lines -> lines.filter { relevantProperty.containsMatchIn(it) && !Privacy.identifies(it) }.toList() }

    companion object {
        /** Đủ ngắn để dòng nào cũng nén vừa một mã QR. */
        private const val LINE_LIMIT = 180
        private val relevant = Regex("""ecarx|geely|navi(?!gationbar)|autonavi|amap|cluster|\bdim|dim\b|\bipk|hud|adaptapi|sunray|vietmap|maps""", RegexOption.IGNORE_CASE)
        private val relevantProperty = Regex("""ecarx|cluster|\bdim|dim\b|hud|navi|vehi\.|cpaa""", RegexOption.IGNORE_CASE)
        private val client = Regex("""Client AppBindRecord\{\S+ ProcessRecord\{\S+ (\d+):""")
        private val connection = Regex("""ConnectionRecord\{.* (\S+):@""")

        private fun output(vararg command: String, read: (Sequence<String>) -> List<String>): List<String> =
            ProcessBuilder(*command).redirectErrorStream(true).start().inputStream.bufferedReader().useLines(read)

        /** Những dịch vụ app này đang nối tới. */
        fun boundServices(): List<String> = output("dumpsys", "activity", "services") { boundServices(it, Process.myPid()) }

        /** Những dịch vụ mà tiến trình [pid] đang nối tới, theo `dumpsys activity services`: cho biết gói nào nhận lệnh của ECARX. */
        fun boundServices(dump: Sequence<String>, pid: Int): List<String> {
            var mine = false
            return dump.mapNotNull { line ->
                client.find(line)?.let { mine = it.groupValues[1].toInt() == pid }
                if (mine) connection.find(line)?.groupValues?.get(1) else null
            }.distinct().toList()
        }
    }
}
