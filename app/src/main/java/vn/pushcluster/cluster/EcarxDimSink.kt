package vn.pushcluster.cluster

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.charset.Charset

/**
 * Đẩy thẳng lên cụm đồng hồ (DIM) qua ECARX AdaptAPI có sẵn trong firmware xe.
 *
 * Đây là phần "đẩy lên cluster" của Sunray, viết lại độc lập theo đúng trình tự gọi quan sát được.
 * Thư viện không có trong Android SDK nên phải gọi bằng reflection. Cần quyền
 * `ecarx.oem.permission.OPENAPI_NAVI_PERMISSION`, vì vậy bản `system` ký bằng platform key của xe.
 */
class EcarxDimSink internal constructor(
    private val context: Context,
    private val prefs: Prefs,
    private val device: Device,
) : ClusterSink {
    constructor(context: Context, prefs: Prefs) : this(context, prefs, Device.current)

    override val title = "Trực tiếp (ECARX)"
    override var state = if (classOrNull(DIM) == null) ClusterSink.State.MISSING else ClusterSink.State.CONNECTING
        private set

    private data class Frame(val turnId: Int, val distance: Int, val remaining: Int, val seconds: Int, val text: String, val hudText: String?)

    private val main = Handler(Looper.getMainLooper())
    private var dim: Any? = null
    private var navi: Any? = null
    private var session = false
    private var hudShown = false
    private var last: Frame? = null
    private val reported = HashSet<String>()
    private val marquee = Marquee(device.textWindow)

    override fun connect() {
        if (navi != null || state == ClusterSink.State.MISSING) return
        attempt("Kết nối DIM") {
            val dim = dim ?: Class.forName(DIM).getMethod("create", Context::class.java).invoke(null, context)
                ?.also { dim = it; watch(it) }
            navi = dim?.let { it.javaClass.getMethod("getNaviInteraction").invoke(it) }
        }
        state = if (navi != null) ClusterSink.State.READY else ClusterSink.State.CONNECTING
    }

    override fun show(info: NavInfo) {
        connect()
        val navi = navi ?: return
        val text = if (prefs.stripDiacritics) ClusterText.stripDiacritics(info.text) else info.text
        val frame = Frame(
            turnId = info.maneuver.turnId,
            distance = info.distanceMeters ?: 0,
            remaining = maxOf(info.remainingMeters ?: 0, 1),
            seconds = info.remainingSeconds ?: 0,
            text = (if (prefs.fullText) ellipsize(text) else marquee.next(text)).ifBlank { " " },
            hudText = if (device.hasHud && prefs.hud) text.ifBlank { " " } else null,
        )
        if (session && frame == last) return

        if (!session) call(navi, "notifyNavigationStatus", Integer.TYPE to STATUS_GUIDING)
        session = true
        // Riêng lệnh này là bắt buộc: nó lỗi nghĩa là đã mất DIM, nhịp sau phải nối lại từ đầu.
        if (!attempt("updateNavigationInfo") { updateNavigationInfo(navi, frame) }) return drop()
        if (frame.hudText != null) showHud(navi, frame) else clearHud(navi)
        call(navi, "updateDriveDirection", Integer.TYPE to 0)
        last = frame
    }

    override fun clear() {
        val navi = navi
        if (session && navi != null) {
            clearHud(navi)
            attempt("updateNavigationInfo") { updateNavigationInfo(navi, null) }
            call(navi, "notifyTurnByTurnStopped")
            call(navi, "notifyNavigationStatus", Integer.TYPE to STATUS_NONE)
            call(navi, "updateAddresses", Integer.TYPE to 3, List::class.java to emptyList<Any>())
        }
        session = false
        last = null
    }

    override fun disconnect() = clear()

    private fun drop() {
        navi = null
        session = false
        hudShown = false
        last = null
        if (state == ClusterSink.State.READY) state = ClusterSink.State.CONNECTING
    }

    /** DIM là dịch vụ khác tiến trình: phải theo dõi để lấy lại giao diện khi nó khởi động lại. */
    private fun watch(dim: Any) {
        val connectable = classOrNull(CONNECTABLE) ?: return
        val watcher = classOrNull(WATCHER) ?: return
        if (!connectable.isInstance(dim)) return
        attempt("Theo dõi DIM") {
            val proxy = proxy(watcher, "PushClusterWatcher") { method, _ ->
                // Không rõ ECARX gọi lại trên luồng nào, nên luôn chuyển về main thread.
                when (method.name) {
                    "onConnected" -> main.post { Diag.log("ECARX DIM đã kết nối"); drop(); connect() }
                    "onDisConnected" -> main.post { Diag.log("ECARX DIM mất kết nối"); drop() }
                }
                default(method.returnType)
            }
            connectable.getMethod("registerConnectWatcher", watcher).invoke(dim, proxy)
            connectable.getMethod("connect").invoke(dim)
        }
    }

    private fun updateNavigationInfo(navi: Any, frame: Frame?) {
        val type = Class.forName(NAVIGATION_INFO)
        val info = proxy(type, "PushClusterNavigationInfo") { method, _ ->
            val number = when (method.name) {
                "getNavigationStatus" -> if (frame != null) STATUS_GUIDING else STATUS_NONE
                "getNavigationTurnId" -> frame?.turnId ?: 0
                "getDistanceToNextGuidancePoint" -> frame?.distance ?: 0
                "getDistanceToDestination" -> frame?.remaining ?: 0
                "getETA" -> frame?.seconds ?: 0
                else -> null
            }
            when {
                number != null -> number(method.returnType, number)
                method.name == "getNextGuidancePointName" -> frame?.text ?: ""
                method.returnType.isArray -> java.lang.reflect.Array.newInstance(method.returnType.componentType!!, 0)
                else -> default(method.returnType)
            }
        }
        navi.javaClass.getMethod("updateNavigationInfo", type).invoke(navi, info)
    }

    private fun showHud(navi: Any, frame: Frame) {
        hudShown = true
        pushHud(navi, frame.turnId, frame.distance, frame.hudText ?: " ")
    }

    private fun clearHud(navi: Any) {
        if (hudShown) pushHud(navi, 0, 0, "")
        hudShown = false
    }

    private fun pushHud(navi: Any, turnId: Int, distance: Int, text: String) {
        call(navi, "updateTurnByTurnArrow", Integer.TYPE to maxOf(turnId, 0)) // HUD: 0 là không có mũi tên
        call(navi, "updateDistanceToNextGuidancePoint", Integer.TYPE to distance)
        call(navi, "updateNextGuidancePointName", String::class.java to if (hudUtf8) text else gbk(ClusterText.stripDiacritics(text)))
    }

    /** Lệnh phụ: firmware không có hoặc báo lỗi thì bỏ qua, để các lệnh sau vẫn được gửi. */
    private fun call(target: Any, name: String, vararg args: Pair<Class<*>, Any>) = attempt(name) {
        target.javaClass.getMethod(name, *args.map { it.first }.toTypedArray())
            .invoke(target, *args.map { it.second }.toTypedArray())
    }

    private inline fun attempt(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: Exception) {
        val cause = (e as? InvocationTargetException)?.targetException ?: e
        // Mỗi nhịp đều thử lại, nên mỗi lỗi chỉ ghi một lần để không ngập nhật ký.
        "ECARX $what lỗi: $cause".let { if (reported.add(it)) Diag.log(it) }
        false
    }

    private val hudUtf8: Boolean by lazy {
        runCatching { Class.forName(PLATFORM_FEATURE).getMethod("isHudSupportUTF8").invoke(null) == true }.getOrDefault(false)
    }

    private companion object {
        const val DIM = "com.ecarx.xui.adaptapi.diminteraction.DimInteraction"
        const val NAVIGATION_INFO = "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction\$INavigationInfo"
        const val CONNECTABLE = "com.ecarx.xui.adaptapi.binder.IConnectable"
        const val WATCHER = "com.ecarx.xui.adaptapi.binder.IConnectable\$IConnectWatcher"
        const val PLATFORM_FEATURE = "com.ecarx.xui.adaptapi.util.PlatformFeature"
        const val STATUS_NONE = 0
        const val STATUS_GUIDING = 2
        const val FULL_TEXT_LIMIT = 31

        fun classOrNull(name: String): Class<*>? = try { Class.forName(name) } catch (_: ClassNotFoundException) { null }

        fun ellipsize(s: String) = if (s.length <= FULL_TEXT_LIMIT) s else s.take(FULL_TEXT_LIMIT - 3) + "..."

        fun gbk(s: String) = String(s.toByteArray(Charset.forName("GBK")), Charsets.ISO_8859_1)

        fun proxy(type: Class<*>, name: String, handle: (Method, Array<Any?>?) -> Any?): Any =
            Proxy.newProxyInstance(type.classLoader, arrayOf(type), InvocationHandler { self, method, args ->
                when (method.name) {
                    "toString" -> name
                    "hashCode" -> System.identityHashCode(self)
                    "equals" -> self === args?.firstOrNull()
                    else -> handle(method, args)
                }
            })

        /** Proxy phải trả đúng kiểu nguyên thuỷ, nếu không sẽ ném ClassCastException bên trong ECARX. */
        fun number(type: Class<*>, value: Int): Any = when (type) {
            java.lang.Long.TYPE, java.lang.Long::class.java -> value.toLong()
            java.lang.Float.TYPE, java.lang.Float::class.java -> value.toFloat()
            java.lang.Double.TYPE, java.lang.Double::class.java -> value.toDouble()
            java.lang.Short.TYPE, java.lang.Short::class.java -> value.toShort()
            java.lang.Byte.TYPE, java.lang.Byte::class.java -> value.toByte()
            else -> value
        }

        fun default(type: Class<*>): Any? = when (type) {
            java.lang.Boolean.TYPE -> false
            Character.TYPE -> 0.toChar()
            else -> if (type.isPrimitive && type != Void.TYPE) number(type, 0) else null
        }
    }
}

/** Khác biệt giữa các đời head unit, phân biệt đúng như Sunray: ô chữ theo tên của nhà cung cấp, HUD theo [Build.MODEL]. */
internal class Device(vendorModel: String, buildModel: String = vendorModel) {
    val model = vendorModel.ifEmpty { buildModel }

    /** Số ký tự ô tên đường trên cluster hiện được cùng lúc. */
    val textWindow = if (vendorModel == "IHU628G" || vendorModel == "IHU634G") 13 else 6

    val hasHud = buildModel == "IHU623G"

    companion object {
        val current by lazy { Device(vendorModel(), Build.MODEL.orEmpty()) }

        @SuppressLint("PrivateApi")
        private fun vendorModel(): String = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "ro.product.vendor.model") as String
        }.getOrDefault("")
    }
}
