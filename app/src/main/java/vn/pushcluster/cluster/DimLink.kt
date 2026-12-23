package vn.pushcluster.cluster

import android.content.Context
import android.os.Handler
import android.os.Looper
import vn.pushcluster.Diag
import vn.pushcluster.cluster.ClusterSink.State
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/**
 * Kết nối tới dịch vụ cụm đồng hồ (DIM) qua thư viện có sẵn trong firmware xe.
 *
 * Thư viện không có trong Android SDK nên phải gọi bằng reflection. ECARX đòi quyền
 * `ecarx.oem.permission.OPENAPI_NAVI_PERMISSION`, vì vậy bản `system` ký bằng platform key của xe.
 */
class DimLink(private val context: Context, val title: String, private val library: String) {
    var state = if (classOrNull(library) == null) State.MISSING else State.CONNECTING
        private set

    /** Tăng mỗi khi mất kết nối: phiên dẫn đường mở trước đó không còn nữa. */
    var generation = 0
        private set

    private val main = Handler(Looper.getMainLooper())
    private var dim: Any? = null
    private var navi: Any? = null
    private val reported = HashSet<String>()

    /** Những trường cụm đồng hồ đã thật sự đọc từ gói dẫn đường; trống nghĩa là nó nhận gói rồi bỏ. */
    val fieldsRead: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Đối tượng của thư viện, để báo cáo chẩn đoán liệt kê các hàm nó có. */
    internal val api: List<Any> get() = listOfNotNull(dim, navi)

    /** Nối nếu chưa nối. Trả về true khi gửi lệnh được. */
    fun connect(): Boolean {
        if (navi == null && state != State.MISSING) {
            attempt("Kết nối DIM") {
                val dim = dim ?: Class.forName(library).getMethod("create", Context::class.java).invoke(null, context)
                    ?.also { dim = it; watch(it) }
                navi = dim?.let { it.javaClass.getMethod("getNaviInteraction").invoke(it) }
                if (listening) listen(true)
            }
            state = if (navi != null) State.READY else State.CONNECTING
        }
        return navi != null
    }

    private fun drop() {
        navi = null
        generation++
        if (state == State.READY) state = State.CONNECTING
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
                    "onConnected" -> main.post { Diag.log("$title DIM đã kết nối"); drop(); connect() }
                    "onDisConnected" -> main.post { Diag.log("$title DIM mất kết nối"); drop() }
                }
                default(method.returnType)
            }
            connectable.getMethod("registerConnectWatcher", watcher).invoke(dim, proxy)
            connectable.getMethod("connect").invoke(dim)
        }
    }

    /** Lệnh phụ: firmware không có hoặc báo lỗi thì bỏ qua, để các lệnh sau vẫn được gửi. */
    fun call(name: String, vararg args: Any) {
        val navi = navi ?: return
        attempt(name) { method(navi, name, args).invoke(navi, *args) }
    }

    /** Lệnh mà không phải firmware nào cũng có; thiếu thì thôi, không phải lỗi. */
    fun callIfPresent(name: String, vararg args: Any) {
        val navi = navi ?: return
        val method = try { method(navi, name, args) } catch (_: NoSuchMethodException) { return }
        attempt(name) { method.invoke(navi, *args) }
    }

    /**
     * Cluster có công tắc riêng cho phần dẫn đường. Đang tắt hẳn thì bật lên mức gọn nhất, còn người lái đã
     * chọn mức nào khác thì để nguyên.
     */
    fun enableNavigation() {
        val menu = menu() ?: return
        attempt("Chế độ dẫn đường") {
            if (read(menu, "getNaviMode") != NAVI_OFF) return
            Diag.log("$title: phần dẫn đường của cluster đang tắt, bật lên")
            method(menu, "switchNaviMode", arrayOf(NAVI_SIMPLE)).invoke(menu, NAVI_SIMPLE)
        }
    }

    private fun menu(): Any? = try { read(dim, "getDimMenuInteraction") } catch (_: ReflectiveOperationException) { null }

    /** null nếu firmware không có hàm này. */
    private fun read(target: Any?, name: String): Any? = try { target?.javaClass?.getMethod(name)?.invoke(target) } catch (_: NoSuchMethodException) { null }

    /** Trạng thái cluster tự khai, cho báo cáo chẩn đoán. */
    fun facts(): String = listOf("getNaviMode" to menu(), "getShowPresentationOption" to dim).joinToString { (name, target) ->
        "$name=" + try { read(target, name) } catch (e: ReflectiveOperationException) { e.cause ?: e }
    }

    private fun method(target: Any, name: String, args: Array<out Any>): Method =
        target.javaClass.getMethod(name, *args.map { if (it is Int) Integer.TYPE else if (it is List<*>) List::class.java else it.javaClass }.toTypedArray())

    /**
     * Gói dẫn đường gộp, [values] là giá trị theo tên trường; trường không nêu thì để trống. Riêng lệnh này là
     * bắt buộc: nó lỗi nghĩa là đã mất DIM, nhịp sau phải nối lại từ đầu.
     */
    fun updateNavigationInfo(values: Map<String, Any>): Boolean {
        val navi = navi ?: return false
        val sent = attempt("updateNavigationInfo") {
            val update = navi.javaClass.methods.firstOrNull { it.name == "updateNavigationInfo" && it.parameterCount == 1 }
                ?: throw NoSuchMethodException("updateNavigationInfo")
            update.invoke(navi, proxy(update.parameterTypes[0], "PushClusterNavigationInfo") { method, _ ->
                fieldsRead += method.name
                val value = values[method.name]
                when {
                    value is Int -> number(method.returnType, value)
                    value != null -> value
                    // Đời xe mới có thể đọc thêm trường chữ khác; để null thì nó dễ hỏng giữa chừng.
                    method.returnType == String::class.java -> ""
                    method.returnType.isArray -> java.lang.reflect.Array.newInstance(method.returnType.componentType!!, 0)
                    else -> default(method.returnType)
                }
            })
        }
        if (!sent) drop()
        return sent
    }

    private var listening = false
    private var listener: Any? = null

    /**
     * Ghi lại những gì cluster gọi ngược về app dẫn đường, chẳng hạn khi người lái đổi trang. Chỉ nghe trong
     * lúc dò, để không giành chỗ của bản đồ theo xe.
     */
    fun listen(on: Boolean) {
        listening = on
        val navi = navi ?: return
        val name = if (on) "registerNavigationInteractionCallback" else "unregisterNavigationInteractionCallback"
        val method = navi.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 1 && it.parameterTypes[0].isInterface } ?: return
        val listener = listener ?: proxy(method.parameterTypes[0], "PushClusterCallback") { called, args ->
            Diag.log("Cluster gọi: ${called.name}(${args.orEmpty().filterIsInstance<Number>().joinToString()})")
            default(called.returnType)
        }.also { listener = it }
        attempt(name) { method.invoke(navi, listener) }
    }

    private inline fun attempt(what: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: Exception) {
        report(what, (e as? InvocationTargetException)?.targetException ?: e)
    } catch (e: LinkageError) { // thư viện của xe thiếu lớp phụ thuộc
        report(what, e)
    }

    /** Mỗi nhịp đều thử lại, nên mỗi lỗi chỉ ghi một lần để không ngập nhật ký. */
    private fun report(what: String, cause: Throwable): Boolean {
        "$title $what lỗi: $cause".let { if (reported.add(it)) Diag.log(it) }
        return false
    }

    internal companion object {
        const val ECARX = "com.ecarx.xui.adaptapi.diminteraction.DimInteraction"
        const val GEELY = "com.geely.os.diminteraction.GlyDimInteraction"

        /** Các mức của phần dẫn đường trên cluster (`IDimMenuInteraction`). */
        private const val NAVI_OFF = 1
        private const val NAVI_SIMPLE = 2
        private const val CONNECTABLE = "com.ecarx.xui.adaptapi.binder.IConnectable"
        private const val WATCHER = "com.ecarx.xui.adaptapi.binder.IConnectable\$IConnectWatcher"

        fun classOrNull(name: String): Class<*>? = try { Class.forName(name) } catch (_: ClassNotFoundException) { null } catch (_: LinkageError) { null }

        private fun proxy(type: Class<*>, name: String, handle: (Method, Array<Any?>?) -> Any?): Any =
            Proxy.newProxyInstance(type.classLoader, arrayOf(type), InvocationHandler { self, method, args ->
                when (method.name) {
                    "toString" -> name
                    "hashCode" -> System.identityHashCode(self)
                    "equals" -> self === args?.firstOrNull()
                    else -> handle(method, args)
                }
            })

        /** Proxy phải trả đúng kiểu nguyên thuỷ, nếu không sẽ ném ClassCastException bên trong ECARX. */
        private fun number(type: Class<*>, value: Int): Any = when (type) {
            java.lang.Long.TYPE, java.lang.Long::class.java -> value.toLong()
            java.lang.Float.TYPE, java.lang.Float::class.java -> value.toFloat()
            java.lang.Double.TYPE, java.lang.Double::class.java -> value.toDouble()
            java.lang.Short.TYPE, java.lang.Short::class.java -> value.toShort()
            java.lang.Byte.TYPE, java.lang.Byte::class.java -> value.toByte()
            else -> value
        }

        private fun default(type: Class<*>): Any? = when (type) {
            java.lang.Boolean.TYPE -> false
            Character.TYPE -> 0.toChar()
            else -> if (type.isPrimitive && type != Void.TYPE) number(type, 0) else null
        }
    }
}
