package vn.pushcluster.cluster

import vn.pushcluster.nav.NavInfo

/** Một đường đưa dữ liệu lên cụm đồng hồ. Mọi hàm đều gọi trên main thread. */
interface ClusterSink {
    enum class State(val label: String) {
        MISSING("không có trên máy này"),
        CONNECTING("có sẵn, chưa kết nối"),
        READY("đã kết nối"),
    }

    val title: String
    val state: State

    /** Điều người dùng cần tự kiểm tra khi app báo đang đẩy mà cluster không hiện gì. */
    val hint: String? get() = null

    /** Bắt đầu kết nối nếu chưa; gọi lại nhiều lần không sao. */
    fun connect()

    /** Gọi mỗi [ClusterController.TICK_MS] khi đang dẫn đường, kể cả khi [info] không đổi. */
    fun show(info: NavInfo)

    /** Xoá phần dẫn đường khỏi cluster, nếu chính sink này đã vẽ lên. */
    fun clear()
}

/** Dùng nhiều đường cùng lúc, cho đời xe chưa rõ nghe đường nào. */
internal class Together(override val title: String, private val sinks: List<ClusterSink>) : ClusterSink {
    override val state: ClusterSink.State get() = sinks.maxOf { it.state }
    override val hint: String? get() = sinks.firstNotNullOfOrNull { it.hint }
    override fun connect() = sinks.forEach(ClusterSink::connect)
    override fun show(info: NavInfo) = sinks.filter { it.state == ClusterSink.State.READY }.forEach { it.show(info) }
    override fun clear() = sinks.forEach(ClusterSink::clear)
}
