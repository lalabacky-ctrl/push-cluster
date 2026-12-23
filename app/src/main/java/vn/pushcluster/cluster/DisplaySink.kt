package vn.pushcluster.cluster

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.text.TextPaint
import android.text.TextUtils
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import vn.pushcluster.Diag
import vn.pushcluster.Prefs
import vn.pushcluster.app
import vn.pushcluster.nav.Format
import vn.pushcluster.nav.NavInfo

/**
 * Vẽ mũi tên lên màn hình phụ của Android, cho xe nối cụm đồng hồ như một màn hình như vậy.
 *
 * Chỉ chạy khi người dùng đã tự nhìn thấy chữ thử trên cluster và chọn đúng ô đó lúc dò. Ô vẽ nhỏ,
 * không nhận chạm, để không che tốc độ và đèn báo.
 */
class DisplaySink(private val context: Context, private val prefs: Prefs) : ClusterSink {
    /** Một ô trong lưới 3×3 của một màn hình phụ. */
    data class Spot(val screen: String, val cell: Int)

    override val title = "Màn hình phụ"
    override val state: ClusterSink.State
        get() = when {
            prefs.spot == null -> ClusterSink.State.MISSING
            target() == null -> ClusterSink.State.CONNECTING
            else -> ClusterSink.State.READY
        }

    private var card: CardView? = null
    private var cardSpot: Spot? = null
    private var grids = emptyList<View>()

    /** Mọi màn hình ngoài màn hình chính, theo thứ tự được đánh số khi dò. */
    fun screens(): List<Display> =
        context.getSystemService(DisplayManager::class.java).displays.filter { it.displayId != Display.DEFAULT_DISPLAY }

    /** Nhãn của mọi ô ("1A" là góc trên bên trái của màn hình phụ thứ nhất). */
    fun spots(): Map<String, Spot> = screens().flatMapIndexed { index, display ->
        List(CELLS) { cell -> label(index, cell) to Spot(display.name, cell) }
    }.toMap()

    override fun connect() = Unit

    override fun show(info: NavInfo) {
        val spot = prefs.spot
        if (card != null && (spot != cardSpot || card?.isAttachedToWindow == false)) clear()
        val view = card ?: run {
            val display = target() ?: return
            val size = display.size()
            val cellWidth = size.x / COLUMNS
            val cellHeight = size.y / ROWS
            val cell = spot!!.cell
            attach(CardView(context.createDisplayContext(display)), cellWidth, cellHeight, cell % COLUMNS * cellWidth, cell / COLUMNS * cellHeight) ?: return
        }
        card = view
        cardSpot = spot
        view.info = info
    }

    override fun clear() {
        card?.let(::detach)
        card = null
    }

    override fun disconnect() = clear()

    /** Phủ nhãn các ô lên mọi màn hình phụ. Trả về số màn hình vẽ được. */
    fun showGrid(): Int {
        if (grids.isEmpty()) grids = screens().mapIndexedNotNull { index, display ->
            attach(GridView(context.createDisplayContext(display), index), WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0, 0)
        }
        return grids.size
    }

    fun hideGrid() {
        grids.forEach(::detach)
        grids = emptyList()
    }

    private fun target() = prefs.spot?.let { spot -> screens().firstOrNull { it.name == spot.screen } }

    private fun <V : View> attach(view: V, width: Int, height: Int, x: Int, y: Int): V? {
        val params = WindowManager.LayoutParams(
            width, height, x, y, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.LEFT }
        return try {
            windows(view).addView(view, params)
            view
        } catch (e: RuntimeException) {
            Diag.log("Không vẽ được lên màn hình phụ: $e")
            null
        }
    }

    /** Màn hình phụ có thể đã biến mất và tự kéo cửa sổ theo. */
    private fun detach(view: View) {
        try { windows(view).removeViewImmediate(view) } catch (_: IllegalArgumentException) { /* đã gỡ */ }
    }

    private fun windows(view: View) = view.context.getSystemService(WindowManager::class.java)

    private class CardView(context: Context) : View(context) {
        var info: NavInfo? = null
            set(value) { if (field != value) { field = value; invalidate() } }

        private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 14, 17, 22) }
        private val big = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
        private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        override fun onDraw(canvas: Canvas) {
            val info = info ?: return
            // Ô vẽ là dải ngang 3,2:1 nằm giữa ô lưới, để chữ luôn đủ lớn trên màn hình dẹt.
            val h = minOf(height * 0.9f, width / 3.2f)
            val w = minOf(width * 0.98f, h * 3.2f)
            canvas.translate((width - w) / 2, (height - h) / 2)
            canvas.drawRoundRect(0f, 0f, w, h, h * 0.12f, h * 0.12f, back)

            val arrowSize = (h * 0.8f).toInt()
            canvas.save()
            canvas.translate(h * 0.1f, h * 0.1f)
            context.app.arrow(info.maneuver, arrowSize)?.draw(canvas)
            canvas.restore()

            big.textSize = h * 0.42f
            small.textSize = h * 0.24f
            val left = h * 1.05f
            val room = w - left - h * 0.1f
            fun line(text: String, paint: TextPaint, baseline: Float) =
                canvas.drawText(TextUtils.ellipsize(text, paint, room, TextUtils.TruncateAt.END).toString(), left, baseline, paint)
            line(info.distanceMeters?.let(Format::distance) ?: info.maneuver.label, big, h * 0.5f)
            line(info.text, small, h * 0.84f)
        }
    }

    private class GridView(context: Context, private val index: Int) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        private val edge = Paint(fill).apply { color = Color.BLACK; style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            fill.textSize = height / 9f
            edge.textSize = fill.textSize
            edge.strokeWidth = fill.textSize / 6
            for (cell in 0 until CELLS) {
                val x = width * (cell % COLUMNS + 0.5f) / COLUMNS
                val y = height * (cell / COLUMNS + 0.5f) / ROWS + fill.textSize / 3
                canvas.drawText(label(index, cell), x, y, edge)
                canvas.drawText(label(index, cell), x, y, fill)
            }
        }
    }

    private companion object {
        const val COLUMNS = 3
        const val ROWS = 3
        const val CELLS = COLUMNS * ROWS

        fun label(screen: Int, cell: Int) = "${screen + 1}${'A' + cell}"

        @Suppress("DEPRECATION")
        fun Display.size() = Point().also(::getRealSize)
    }
}
