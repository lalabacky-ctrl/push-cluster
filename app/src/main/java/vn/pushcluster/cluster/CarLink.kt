package vn.pushcluster.cluster

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder

/**
 * Kết nối tới dịch vụ xe của Android (`android.car`), nơi có mọi tín hiệu mà đầu xe trao đổi với các bộ phận
 * khác. Gọi bằng reflection vì không phải máy nào cũng có.
 *
 * Mọi việc chạy trên luồng của [handler]. Nối được thì gọi [ready], từ đó mới đọc và ghi được; hỏng ở bất cứ
 * đâu thì gọi [failed].
 */
@SuppressLint("PrivateApi")
internal class CarLink(
    private val context: Context,
    private val handler: Handler,
    private val ready: (CarLink) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    class Signal(val id: Int, val name: String, val type: Class<*>)

    private var car: Any? = null
    private var manager: Any? = null

    fun connect() = perform {
        val type = Class.forName(CAR)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) = perform {
                val car = car ?: return@perform // đã thôi, không cần nữa
                manager = car.javaClass.getMethod("getCarManager", String::class.java).invoke(car, "property")
                checkNotNull(manager) { "dịch vụ xe chưa đưa phần tín hiệu" }
                ready(this@CarLink)
            }

            override fun onServiceDisconnected(name: ComponentName?) = perform {
                manager = null
                throw IllegalStateException("dịch vụ xe đã dừng")
            }
        }
        car = type.getMethod("createCar", Context::class.java, ServiceConnection::class.java, Handler::class.java)
            .invoke(null, context, connection, handler)
        type.getMethod("connect").invoke(car ?: throw UnsupportedOperationException("máy không khai báo là máy ô tô"))
    }

    fun disconnect() = perform {
        val old = car
        car = null
        manager = null
        old?.javaClass?.getMethod("disconnect")?.invoke(old)
    }

    /** Mọi tín hiệu xe này có, kèm tên trong mã của chính dịch vụ xe. */
    fun signals(): List<Signal> {
        val manager = manager ?: return emptyList()
        val names = names()
        return (manager.javaClass.getMethod("getPropertyList").invoke(manager) as List<*>).map { config ->
            val id = config!!.javaClass.getMethod("getPropertyId").invoke(config) as Int
            Signal(id, names[id] ?: "0x%08x".format(id), config.javaClass.getMethod("getPropertyType").invoke(config) as Class<*>)
        }
    }

    fun read(signal: Signal): Any? {
        val manager = manager ?: return null
        val value = manager.javaClass.getMethod("getProperty", Class::class.java, Integer.TYPE, Integer.TYPE)
            .invoke(manager, signal.type, signal.id, 0)
        return value?.let { it.javaClass.getMethod("getValue").invoke(it) }
    }

    /** Ghi xong thì gọi [done], vẫn trên luồng của [handler]. */
    fun write(signal: Signal, value: Any, done: () -> Unit) = perform {
        val manager = checkNotNull(manager) { "chưa nối được dịch vụ xe" }
        manager.javaClass.getMethod("setProperty", Class::class.java, Integer.TYPE, Integer.TYPE, Any::class.java)
            .invoke(manager, signal.type, signal.id, 0, value)
        done()
    }

    private fun names(): Map<Int, String> = try {
        context.createPackageContext("com.android.car", Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY).classLoader
            .loadClass("android.hardware.automotive.vehicle.V2_0.VehicleProperty").fields
            .filter { it.type == Integer.TYPE }.associate { it.getInt(null) to it.name }
    } catch (_: Exception) { emptyMap() } catch (_: LinkageError) { emptyMap() }

    private fun perform(block: () -> Unit) {
        val guarded = {
            try { block() } catch (e: Exception) { failed(e.cause ?: e) } catch (e: LinkageError) { failed(e) }
        }
        if (Thread.currentThread() === handler.looper.thread) guarded() else handler.post(guarded)
    }

    companion object {
        private const val CAR = "android.car.Car"

        val present: Boolean get() = DimLink.classOrNull(CAR) != null
    }
}
