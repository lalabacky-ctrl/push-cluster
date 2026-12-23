package vn.pushcluster

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Prefs(context: Context) {
    enum class Route(val label: String) { AUTO("Tự động"), ECARX("Trực tiếp"), SUNRAY("Qua Sunray") }

    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Tắt để tạm ngừng đẩy mà không phải thu hồi quyền đọc thông báo. */
    var enabled by flag(true)

    /** Mặc định bỏ dấu vì chưa chắc cluster có font tiếng Việt; chữ không dấu thì đời nào cũng hiện. */
    var stripDiacritics by flag(true)

    /** Gửi cả tên đường thay vì cho chữ chạy; chỉ hợp với cluster có ô chữ rộng. */
    var fullText by flag(false)
    var hud by flag(true)

    var route: Route
        get() = Route.entries.firstOrNull { it.name == store.getString("route", null) } ?: Route.AUTO
        set(value) = store.edit().putString("route", value.name).apply()

    private fun flag(default: Boolean) = object : ReadWriteProperty<Prefs, Boolean> {
        override fun getValue(thisRef: Prefs, property: KProperty<*>) = store.getBoolean(property.name, default)
        override fun setValue(thisRef: Prefs, property: KProperty<*>, value: Boolean) =
            store.edit().putBoolean(property.name, value).apply()
    }
}
