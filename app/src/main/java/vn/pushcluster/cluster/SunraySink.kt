package vn.pushcluster.cluster

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.os.SystemClock
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.nav.NavInfo

/**
 * Nhờ Sunray đẩy hộ, qua cổng `INaviMwService` mà nó mở cho app khác (service exported, không đòi quyền).
 *
 * Dữ liệu gửi qua cổng này được Sunray ưu tiên hơn Yandex và 2GIS. Sunray tự lo phần ECARX, chữ
 * chạy và HUD, nên app này không cần quyền hệ thống; đổi lại Sunray phải được cài và bật mục
 * "Instrument cluster output".
 */
class SunraySink(private val context: Context, private val prefs: Prefs) : ClusterSink {
    override val title = "Qua Sunray"

    /** Mục này tắt thì Sunray vẫn nhận gói và trả lời như thường, chỉ là không vẽ. */
    override val hint = "Cluster không hiện gì? Trong Sunray, bật Preferences → Navigation on cluster → Instrument cluster output. " +
        "Mục đó mặc định tắt, và bị khoá khi xe chưa cài Yandex Navigator cho ô tô hoặc 2GIS."
    override val state: ClusterSink.State
        get() = when {
            binder != null -> ClusterSink.State.READY
            installed() -> ClusterSink.State.CONNECTING
            else -> ClusterSink.State.MISSING
        }

    private var binder: IBinder? = null
    private var bound = false
    private var retryAt = 0L
    private var last: NavInfo? = null
    private var sentAt = 0L

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            Diag.log("Đã nối với Sunray")
            binder = service
            last = null
        }

        override fun onServiceDisconnected(name: ComponentName) {
            Diag.log("Mất kết nối với Sunray")
            binder = null
        }

        override fun onBindingDied(name: ComponentName) = unbind()
        override fun onNullBinding(name: ComponentName) = unbind()
    }

    override fun connect() {
        val now = SystemClock.elapsedRealtime()
        if (bound || now < retryAt || !installed()) return
        retryAt = now + RETRY_MS
        bound = try {
            context.bindService(Intent(ACTION).setPackage(PACKAGE), connection, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            Diag.log("Sunray từ chối kết nối: $e")
            false
        }
        if (!bound) unbind()
    }

    override fun show(info: NavInfo) {
        connect()
        val service = binder ?: return
        // Mỗi gói chỉ có hiệu lực TTL_MS; gửi lại đều để cluster tự tắt nếu app này chết.
        val now = SystemClock.elapsedRealtime()
        if (info == last && now - sentAt < HEARTBEAT_MS) return
        when (transact(service, PUSH) { writeNavInfo(info) }) {
            1 -> { last = info; sentAt = now }
            0 -> Diag.log("Sunray không nhận gói dẫn đường")
        }
    }

    override fun clear() {
        if (last == null) return
        last = null
        binder?.let { transact(it, CLEAR) { writeString(SOURCE) } }
    }

    override fun disconnect() {
        clear()
        unbind()
    }

    private fun unbind() {
        binder = null
        bound = false
        try { context.unbindService(connection) } catch (_: IllegalArgumentException) { /* chưa từng nối được */ }
    }

    private fun installed() = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        false
    }

    /** Thứ tự ghi phải khớp từng trường với bên đọc của Sunray 1.4.7. */
    private fun Parcel.writeNavInfo(info: NavInfo) {
        writeInt(1) // có đối tượng theo sau
        writeString(SOURCE)
        writeInt(TTL_MS)
        writeInt(info.maneuver.turnId)
        writeString(null) // tên thao tác kiểu Yandex; đã có mã mũi tên nên không cần
        writeInt(1) // Sunray luôn đặt 1 cho cả Yandex lẫn 2GIS
        writeInt(info.distanceMeters ?: 0)
        writeInt(info.remainingMeters ?: 0)
        writeInt(info.remainingSeconds ?: 0)
        writeString(null) // đường đang đi
        writeString(if (prefs.stripDiacritics) ClusterText.stripDiacritics(info.text) else info.text) // đường kế tiếp
        writeString(null) // biển chỉ đường: số hiệu đường
        writeString(null) // biển chỉ đường: lối ra
        writeString(null) // biển chỉ đường: địa danh
    }

    /** Số nguyên Sunray trả về (0 nếu hàm không trả gì), hoặc null nếu gọi không thành. */
    private fun transact(service: IBinder, code: Int, write: Parcel.() -> Unit): Int? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.write()
            if (!service.transact(code, data, reply, 0)) return null
            reply.readException()
            return if (reply.dataAvail() >= 4) reply.readInt() else 0
        } catch (e: RemoteException) {
            Diag.log("Gọi Sunray lỗi: $e")
        } catch (e: RuntimeException) {
            Diag.log("Sunray báo lỗi: $e")
        } finally {
            reply.recycle()
            data.recycle()
        }
        return null
    }

    private companion object {
        const val PACKAGE = "com.dmkcv.sunray"
        const val ACTION = "com.dmkcv.sunray.navi.CLIENT"
        const val DESCRIPTOR = "com.dmkcv.sunray.navi.INaviMwService"
        const val PUSH = IBinder.FIRST_CALL_TRANSACTION
        const val CLEAR = IBinder.FIRST_CALL_TRANSACTION + 1
        const val SOURCE = "vn.pushcluster"
        const val TTL_MS = 6_000
        const val HEARTBEAT_MS = 2_000L
        const val RETRY_MS = 5_000L
    }
}
