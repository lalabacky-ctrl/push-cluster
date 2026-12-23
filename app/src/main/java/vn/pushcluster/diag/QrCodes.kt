package vn.pushcluster.diag

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Gói báo cáo vào vài mã QR, để người dùng chụp màn hình xe bằng điện thoại là gửi được nguyên văn.
 *
 * Nội dung mỗi mã là `PC1:số/tổng:` rồi tới Base45 của một đoạn chữ UTF-8 đã nén deflate. Mỗi mã giải
 * nén riêng được, nên hỏng một mã chỉ mất đoạn của nó. Đọc lại bằng tools/doc_bao_cao.py.
 */
internal object QrCodes {
    class Packed(val contents: List<String>, /** Số dòng đầu đã nằm trong mã; phần sau không đủ chỗ. */ val lines: Int)

    const val MAX_CODES = 24

    /** 69×69 ô: ô đủ to để đọc được từ ảnh chụp hơi nhoè mà một trang vẫn xếp vừa tám mã. */
    private const val VERSION = 13
    private const val MARGIN = 2

    /** Cạnh của mã kể cả viền trắng, tính bằng ô. */
    const val SIDE = 17 + 4 * VERSION + 2 * MARGIN

    /** Mã cỡ này, mức sửa lỗi M, chứa được 483 ký tự chữ-số; Base45 dùng 3 ký tự cho 2 byte. */
    private const val MAX_BYTES = (483 - "PC1:24/24:".length) / 3 * 2
    private const val BASE45 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

    fun pack(lines: List<String>): Packed {
        val parts = mutableListOf<ByteArray>()
        var from = 0
        while (from < lines.size && parts.size < MAX_CODES) {
            // Lấy nhiều dòng nhất mà bản nén còn vừa một mã.
            var low = from + 1
            var high = lines.size
            while (low < high) {
                val middle = (low + high + 1) / 2
                if (deflate(lines.subList(from, middle)).size <= MAX_BYTES) low = middle else high = middle - 1
            }
            parts += deflate(lines.subList(from, low))
            from = low
        }
        return Packed(parts.mapIndexed { i, bytes -> "PC1:${i + 1}/${parts.size}:${base45(bytes)}" }, from)
    }

    /** Mỗi điểm ảnh là một ô; bên hiển thị tự phóng to, không làm mờ. */
    fun draw(content: String): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.QR_VERSION to VERSION,
            EncodeHintType.MARGIN to MARGIN,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val pixels = IntArray(matrix.width * matrix.height) { i ->
            if (matrix[i % matrix.width, i / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }

    private fun deflate(lines: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        DeflaterOutputStream(out, deflater).use { it.write(lines.joinToString("\n").toByteArray()) }
        deflater.end()
        return out.toByteArray()
    }

    internal fun base45(bytes: ByteArray) = buildString {
        for (i in bytes.indices step 2) {
            val high = bytes[i].toInt() and 0xFF
            if (i + 1 < bytes.size) {
                val n = high * 256 + (bytes[i + 1].toInt() and 0xFF)
                append(BASE45[n % 45]).append(BASE45[n / 45 % 45]).append(BASE45[n / 2025])
            } else {
                append(BASE45[high % 45]).append(BASE45[high / 45])
            }
        }
    }
}
