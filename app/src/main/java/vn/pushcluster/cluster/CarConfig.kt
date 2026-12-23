package vn.pushcluster.cluster

/**
 * Bảng trang bị mà bộ điều khiển của xe đưa cho đầu xe ECARX, mỗi bit là một món. App chỉ đọc để biết xe có gì.
 *
 * Vị trí các bit lấy từ dịch vụ xe của IHU689G. Phía Android đọc xong không dùng tới, nên cluster có tuân theo
 * hay không thì phải thử trên xe mới biết.
 */
internal class CarConfig(val hex: String) {
    private val bytes = hex.chunked(2).mapNotNull { it.toIntOrNull(16) }

    /** Bộ điều khiển chưa trả lời thì bảng trống hoặc toàn số 0. */
    val known = bytes.size == SIZE && bytes.any { it != 0 }

    /** Cluster nối với đầu xe bằng đường dữ liệu riêng, đường mà mọi gói chữ của app đi qua. */
    val clusterLinked = bit(16, 0)
    private val clusterNavigation = bit(20, 6)
    private val linkCarriesNavigation = bit(15, 0)
    private val hud = known && bytes[5] shr 1 and 3 != 0

    private fun bit(byte: Int, bit: Int) = known && bytes[byte] shr bit and 1 == 1

    override fun toString() = if (!known) "chưa đọc được" else listOf(
        "bộ số ${bytes[1]}",
        "cluster hiện dẫn đường: ${yes(clusterNavigation)}",
        "cluster nối đường riêng: ${yes(clusterLinked)}",
        "dẫn đường qua đường riêng: ${yes(linkCarriesNavigation)}",
        "kính lái: ${yes(hud)}",
        hex,
    ).joinToString()

    private fun yes(value: Boolean) = if (value) "có" else "không"

    companion object {
        private const val SIZE = 40

        /** Cũng bảng này, ở dạng tín hiệu của xe (`VENDOR_OFF_LINE_STATUS`). */
        const val SIGNAL_ID = 0x21709035

        val current get() = CarConfig(systemProperty("sys.ecarx.local_config"))
    }
}
