package vn.pushcluster.cluster

import android.annotation.SuppressLint
import android.os.Build

/** Khác biệt giữa các đời head unit, phân biệt đúng như Sunray: ô chữ theo tên của nhà cung cấp, HUD theo [Build.MODEL]. */
internal class Device(vendorModel: String, buildModel: String = vendorModel) {
    val model = vendorModel.ifEmpty { buildModel }

    /** Đời xe Sunray 1.4.7 chưa biết tới. */
    val unknown = vendorModel !in setOf("IHU623G", "IHU624G", "IHU628G", "IHU634G")

    /** Số ký tự ô tên đường trên cluster hiện được cùng lúc. */
    val textWindow = if (vendorModel == "IHU628G" || vendorModel == "IHU634G") 13 else 6

    /** Sunray chỉ gửi ra kính lái ở IHU623G. */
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
