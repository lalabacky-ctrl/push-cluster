package vn.pushcluster.cluster

import android.content.Context
import vn.pushcluster.BuildConfig
import vn.pushcluster.Prefs

/** Mọi cách đẩy có trên xe, và thứ tự dùng khi người dùng chưa chọn cách nào. */
class Routes internal constructor(context: Context, prefs: Prefs, device: Device) {
    constructor(context: Context, prefs: Prefs) : this(context, prefs, Device.current)

    val ecarx = DimLink(context, "ECARX", DimLink.ECARX)
    val geely = DimLink(context, Route.GEELY.label, DimLink.GEELY)
    val amap = AmapSink(context, prefs)
    val sunray = SunraySink(context, prefs)
    val display = DisplaySink(context, prefs)
    val song = SongSink(context, prefs)

    /** Những nơi nhận chỉ dẫn và tình trạng kết nối, để hiện lên màn hình và ghi vào báo cáo. */
    val states: Map<String, ClusterSink.State>
        get() = mapOf(ecarx.title to ecarx.state, geely.title to geely.state) + listOf(amap, sunray, display, song).associate { it.title to it.state }

    val all: Map<Route, ClusterSink>

    /** Các cách được thử lần lượt khi để tự động. */
    val auto: List<ClusterSink>

    /** Nối thử mọi đường để biết xe này có gì, trừ Sunray để khỏi đánh thức nó. Trả về true khi đã rõ hết. */
    fun survey(): Boolean = (all - Route.SUNRAY).values.onEach(ClusterSink::connect).none { it.state == ClusterSink.State.CONNECTING }

    init {
        fun dim(link: DimLink, title: String, style: DimSink.Style) = DimSink(link, prefs, style, device.textWindow, title)
        val session = DimSink.Style(card = true, parts = { true }, full = true, status = DimSink.GUIDING)
        val viaGeely = dim(geely, Route.GEELY.label, session)
        all = mapOf(
            Route.CARD to dim(ecarx, Route.CARD.label, DimSink.Style(card = true)),
            Route.PARTS to dim(ecarx, Route.PARTS.label, DimSink.Style(parts = { true })),
            Route.SESSION to dim(ecarx, Route.SESSION.label, session),
            Route.GEELY to viaGeely,
            Route.AMAP to amap,
            Route.SUNRAY to sunray,
            Route.SCREEN to display,
            Route.SONG to song,
        )

        // Đời xe Sunray đã biết thì làm đúng như Sunray. Đời lạ thì gửi mọi thứ không giẫm lên nhau.
        val direct = if (device.unknown) {
            Together("Trực tiếp, nhiều cách cùng lúc", listOf(dim(ecarx, "ECARX", DimSink.Style(card = true, parts = { true }, full = true)), viaGeely, amap))
        } else {
            dim(ecarx, "Trực tiếp", DimSink.Style(card = true, parts = { device.hasHud && prefs.hud }))
        }
        // Không có uid hệ thống thì ECARX có thể lặng lẽ bỏ qua dữ liệu, nên khi đó thử Sunray trước.
        auto = if (BuildConfig.SYSTEM_UID) listOf(direct, sunray) else listOf(sunray, direct)
    }
}
