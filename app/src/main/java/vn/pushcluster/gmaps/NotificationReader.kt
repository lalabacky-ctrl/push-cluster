package vn.pushcluster.gmaps

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import vn.pushcluster.Diag

/** Chữ và biểu tượng lấy ra từ một thông báo. */
internal class NotificationContent(val lines: List<String>, val icons: List<Bitmap>)

internal object NotificationReader {
    private val textKeys = listOf(
        Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT,
        Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT, Notification.EXTRA_SUMMARY_TEXT,
    )

    /** Các trường chuẩn: đủ cho Google Maps đời mới. */
    fun standard(context: Context, n: Notification) = NotificationContent(
        lines = textKeys.mapNotNull { n.extras.getCharSequence(it)?.toString() } +
            n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().map(CharSequence::toString),
        icons = listOfNotNull(n.getLargeIcon()?.loadDrawable(context)?.toBitmap()),
    )

    /**
     * Google Maps đời cũ vẽ thông báo bằng RemoteViews riêng và để trống các trường chuẩn. Dựng
     * layout đó lên (không hiển thị) rồi đọc chữ và hình từ các View bên trong.
     */
    @Suppress("DEPRECATION")
    fun custom(context: Context, n: Notification): NotificationContent? {
        val buttons = n.actions.orEmpty().mapNotNull { it.title?.toString() }.toSet()
        for (views in listOfNotNull(n.bigContentView, n.contentView, n.headsUpContentView)) {
            val root = try {
                views.apply(context, FrameLayout(context))
            } catch (e: Exception) {
                Diag.log("Không dựng được layout thông báo: $e")
                continue
            }
            val visible = root.descendants().toList()
            val lines = visible.filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotBlank() && it !in buttons }
            if (lines.isEmpty()) continue
            return NotificationContent(lines, visible.filterIsInstance<ImageView>().mapNotNull { it.drawable?.toBitmap() }.toList())
        }
        return null
    }

    private fun View.descendants(): Sequence<View> = sequence {
        if (visibility != View.VISIBLE) return@sequence
        yield(this@descendants)
        if (this@descendants is ViewGroup) for (i in 0 until childCount) yieldAll(getChildAt(i).descendants())
    }

    private fun Drawable.toBitmap(): Bitmap? {
        (this as? BitmapDrawable)?.bitmap?.let { return it }
        val w = intrinsicWidth.coerceAtMost(MAX_ICON)
        val h = intrinsicHeight.coerceAtMost(MAX_ICON)
        if (w <= 0 || h <= 0) return null
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { setBounds(0, 0, w, h); draw(Canvas(it)) }
    }

    private const val MAX_ICON = 256
}

fun Bitmap.toPixels(): PixelImage {
    // Ảnh ở bộ nhớ đồ hoạ (HARDWARE) không cho đọc điểm ảnh trực tiếp.
    val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    val argb = IntArray(width * height)
    readable.getPixels(argb, 0, width, 0, 0, width, height)
    return PixelImage(argb, width, height)
}
