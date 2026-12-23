package vn.pushcluster.gmaps

import android.content.Context
import android.graphics.Bitmap
import vn.pushcluster.Diag
import vn.pushcluster.nav.Maneuver
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * Nhớ các biểu tượng đã gặp để người dùng sửa được khi app nhận sai hướng.
 * Hướng người dùng chọn luôn thắng kết quả nhận diện.
 */
class IconMemory(context: Context) {
    class Entry(val id: String, val file: File, val detected: String, val chosen: Maneuver?)

    private val dir = File(context.filesDir, "icons").apply { mkdirs() }
    private val store = context.getSharedPreferences("icons", Context.MODE_PRIVATE)

    fun chosen(id: String): Maneuver? = store.getString("chosen_$id", null)?.let { name -> Maneuver.entries.firstOrNull { it.name == name } }

    fun choose(id: String, maneuver: Maneuver?) = store.edit().apply {
        if (maneuver == null) remove("chosen_$id") else putString("chosen_$id", maneuver.name)
    }.apply()

    fun remember(id: String, bitmap: Bitmap, match: ArrowClassifier.Match?) {
        val file = File(dir, "$id.png")
        if (file.exists()) return
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: IOException) {
            // Hết bộ nhớ thì chỉ mất chỗ sửa mũi tên, việc dẫn đường vẫn phải chạy.
            Diag.log("Không lưu được biểu tượng: $e")
            file.delete()
            return
        }
        val detected = match?.let { it.maneuver.label } ?: "Không nhận ra"
        store.edit().putString("detected_$id", detected).apply()
        // Bỏ cái cũ nhất, trừ những cái người dùng đã dạy.
        files().drop(LIMIT).filter { chosen(it.nameWithoutExtension) == null }.forEach {
            it.delete()
            store.edit().remove("detected_${it.nameWithoutExtension}").apply()
        }
    }

    /** Mới gặp trước. */
    fun entries(): List<Entry> = files().map {
        val id = it.nameWithoutExtension
        Entry(id, it, store.getString("detected_$id", "")!!, chosen(id))
    }

    private fun files() = dir.listFiles().orEmpty().sortedByDescending(File::lastModified)

    companion object {
        private const val LIMIT = 40

        /** Cùng một biểu tượng luôn vẽ ra đúng những điểm ảnh đó, nên mã kiểm của điểm ảnh là đủ. */
        fun id(image: PixelImage): String {
            val bytes = ByteBuffer.allocate(4 * (2 + image.argb.size))
            bytes.asIntBuffer().put(image.width).put(image.height).put(image.argb)
            return "%08x".format(CRC32().apply { update(bytes.array()) }.value)
        }
    }
}
