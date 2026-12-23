package vn.pushcluster.cluster

import android.annotation.SuppressLint
import android.os.Build

/** Khác biệt giữa các đời head unit, phân biệt đúng như Sunray: ô chữ theo tên của nhà cung cấp, HUD theo [Build.MODEL]. */
internal class Device(vendorModel: String, buildModel: String = vendorModel) {
    val model = vendorModel.ifEmpty { buildModel }

    /** Đời xe đã soi phần mềm: đầu xe chuyển nguyên gói dẫn đường cho cluster, và nhận gói từ mọi app. */
    val takesPackets = model == "IHU689G"

    /** Đời xe chưa rõ cluster nghe cách nào: Sunray 1.4.7 không biết tới, phần mềm cũng chưa soi. */
    val unknown = !takesPackets && vendorModel !in setOf("IHU623G", "IHU624G", "IHU628G", "IHU634G")

    /** Số ký tự ô tên đường trên cluster hiện được cùng lúc, theo Sunray. IHU689G thì xe tự gửi nguyên cả tên. */
    val textWindow = when {
        takesPackets -> NaviPacket.MAX_CHARS
        vendorModel == "IHU628G" || vendorModel == "IHU634G" -> 13
        else -> 6
    }

    /** Sunray chỉ gửi ra kính lái ở IHU623G. */
    val hasHud = buildModel == "IHU623G"

    companion object {
        val current by lazy { Device(systemProperty("ro.product.vendor.model"), Build.MODEL.orEmpty()) }
    }
}

/** Thuộc tính của hệ thống, trống nếu không có hoặc không được đọc. */
@SuppressLint("PrivateApi")
internal fun systemProperty(name: String): String = runCatching {
    Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as String
}.getOrDefault("")
