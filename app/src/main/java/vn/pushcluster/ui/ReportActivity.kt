package vn.pushcluster.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.cluster.ClusterSink
import vn.pushcluster.diag.QrCodes
import vn.pushcluster.diag.Report
import vn.pushcluster.diag.UsbExport
import java.io.IOException
import kotlin.concurrent.thread

/** Báo cáo chẩn đoán dưới dạng mã QR, để gửi đi chỉ bằng vài tấm ảnh chụp màn hình xe. */
class ReportActivity : Activity() {
    private var codes = emptyList<Bitmap>()
    private var sheet = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.report)
        requireViewById<Button>(R.id.back).setOnClickListener { finish() }
        // Cỡ mã tính theo chỗ trống thật, mà chỗ đó còn đổi khi thanh trạng thái hiện ra hay dòng hướng dẫn xuống hàng.
        for (id in listOf(R.id.report_page, R.id.report_header)) {
            requireViewById<View>(id).addOnLayoutChangeListener { view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) view.post(::showSheet)
            }
        }
        collect()
    }

    /** Chưa đẩy gì thì ECARX có thể chưa nối; chờ nó tối đa 3 giây để báo cáo có danh sách hàm của xe. */
    private fun collect(waits: Int = 12) {
        val app = app
        app.ecarx.connect()
        if (app.ecarx.state == ClusterSink.State.CONNECTING && waits > 0) {
            window.decorView.postDelayed({ if (!isDestroyed) collect(waits - 1) }, 250)
            return
        }
        thread(name = "report") {
            val lines = Report(app).lines()
            val packed = QrCodes.pack(lines)
            val codes = packed.contents.map(QrCodes::draw)
            runOnUiThread { if (!isDestroyed) show(lines, packed.lines, codes) }
        }
    }

    private fun saveToUsb(lines: List<String>) {
        val status = requireViewById<TextView>(R.id.usb_status)
        val button = requireViewById<Button>(R.id.usb).apply { isEnabled = false }
        status.setText(R.string.usb_saving)
        val app = app
        thread(name = "usb") {
            val result = try {
                UsbExport(app).save(lines, app.ecarx.api)?.let { getString(R.string.usb_saved, it.path) } ?: getString(R.string.usb_missing)
            } catch (e: IOException) {
                getString(R.string.usb_failed, e.message)
            }
            runOnUiThread { status.text = result; button.isEnabled = true }
        }
    }

    private fun show(lines: List<String>, packed: Int, codes: List<Bitmap>) {
        this.codes = codes
        showSheet()
        requireViewById<TextView>(R.id.report_text).text =
            (lines.take(packed) + if (packed < lines.size) listOf("", getString(R.string.report_cut)) + lines.drop(packed) else emptyList()).joinToString("\n")

        requireViewById<View>(R.id.usb_row).visibility = View.VISIBLE
        requireViewById<Button>(R.id.usb).setOnClickListener { saveToUsb(lines) }
    }

    /** Hiện vừa đủ số mã cho một tấm ảnh. Càng nhiều hàng thì mã càng nhỏ, nên chỉ thêm hàng khi ô của mã vẫn đủ to. */
    private fun showSheet() {
        val page = requireViewById<View>(R.id.report_page)
        if (codes.isEmpty() || page.height == 0) return
        val width = page.width - page.paddingLeft - page.paddingRight
        val height = page.height - page.paddingTop - page.paddingBottom - requireViewById<View>(R.id.report_header).height
        fun cell(rows: Int) = (minOf(height / rows, width) - 2 * GAP) / QrCodes.SIDE
        val rows = (3 downTo 2).firstOrNull { cell(it) >= maxOf(width, height) * MIN_CELL } ?: 1
        val side = maxOf(cell(rows), 1) * QrCodes.SIDE
        val columns = maxOf(width / (side + 2 * GAP), 1)
        val sheets = codes.chunked(rows * columns)
        sheet %= sheets.size

        requireViewById<TextView>(R.id.report_hint).text = getString(R.string.report_hint, sheet + 1, sheets.size)
        requireViewById<Button>(R.id.next).apply {
            visibility = if (sheets.size > 1) View.VISIBLE else View.GONE
            setOnClickListener { sheet++; showSheet() }
        }
        val grid = requireViewById<GridLayout>(R.id.codes).apply { removeAllViews(); columnCount = columns }
        for (code in sheets[sheet]) grid.addView(picture(code, side).apply {
            setOnClickListener { enlarge(code) }
        }, GridLayout.LayoutParams().apply { setMargins(GAP, GAP, GAP, GAP) })
        page.scrollTo(0, 0)
    }

    /** Chụp cả trang không rõ thì mở từng mã ra to hết màn hình. */
    private fun enlarge(code: Bitmap) = Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen).run {
        val metrics = resources.displayMetrics
        setContentView(picture(code, minOf(metrics.widthPixels, metrics.heightPixels)).apply {
            setBackgroundColor(Color.WHITE)
            setOnClickListener { dismiss() }
        })
        show()
    }

    /** Phóng to nguyên lần để cạnh các ô vẫn sắc nét. */
    private fun picture(code: Bitmap, room: Int) = ImageView(this).apply {
        val side = maxOf(room / code.width, 1) * code.width
        setImageDrawable(BitmapDrawable(resources, Bitmap.createScaledBitmap(code, side, side, false)))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = getString(R.string.report_code)
    }

    private companion object {
        const val GAP = 4

        /** So với cạnh dài của màn hình. Ảnh điện thoại rộng khoảng 2.500 điểm thì mỗi ô được chừng 6 điểm. */
        const val MIN_CELL = 0.0025
    }
}
