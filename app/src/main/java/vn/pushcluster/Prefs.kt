package vn.pushcluster

import android.content.Context
import android.content.SharedPreferences
import vn.pushcluster.cluster.DisplaySink
import vn.pushcluster.cluster.Route
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Tắt để tạm ngừng đẩy mà không phải thu hồi quyền đọc thông báo. */
    var enabled by flag(true)

    /** Mặc định bỏ dấu vì chưa chắc cluster có font tiếng Việt; chữ không dấu thì đời nào cũng hiện. */
    var stripDiacritics by flag(true)

    /** Gửi cả tên đường thay vì cho chữ chạy; chỉ hợp với cluster có ô chữ rộng. */
    var fullText by flag(false)
    var hud by flag(true)

    /** Chạy suốt từ lúc mở xe và không cho dừng, xem [vn.pushcluster.system.KeepAlive]. */
    var keepAlive by flag(true)

    var route: Route
        get() = Route.entries.firstOrNull { it.name == store.getString("route", null) } ?: Route.AUTO
        set(value) = store.edit().putString("route", value.name).apply()

    /** Tên gói của app bản đồ do người dùng tự chọn; null là để app tự nhận ra Google Maps. */
    var mapsPackage: String?
        get() = store.getString("mapsPackage", null)
        set(value) = store.edit().putString("mapsPackage", value).apply()

    /** Ô trên màn hình phụ mà người dùng nhìn thấy được trên cluster; null là không vẽ kiểu này. */
    var spot: DisplaySink.Spot?
        get() = store.getString("spotScreen", null)?.let { DisplaySink.Spot(it, store.getInt("spotCell", 0)) }
        set(value) = store.edit().putString("spotScreen", value?.screen).putInt("spotCell", value?.cell ?: 0).apply()

    /** Tên đường đang có chỉ dẫn của app trên cluster. Còn giá trị khi app khởi động nghĩa là lần trước chưa kịp xoá. */
    var drawing: String?
        get() = store.getString("drawing", null)
        set(value) = store.edit().putString("drawing", value).apply()

    /** Những lần app được khởi động gần đây, mới nhất ở cuối: cho biết app có bị hệ thống dừng giữa chừng không. */
    var starts: List<String>
        get() = store.getString("starts", null)?.split('\n').orEmpty()
        set(value) = store.edit().putString("starts", value.takeLast(8).joinToString("\n")).apply()

    private fun flag(default: Boolean) = object : ReadWriteProperty<Prefs, Boolean> {
        override fun getValue(thisRef: Prefs, property: KProperty<*>) = store.getBoolean(property.name, default)
        override fun setValue(thisRef: Prefs, property: KProperty<*>, value: Boolean) =
            store.edit().putBoolean(property.name, value).apply()
    }
}
