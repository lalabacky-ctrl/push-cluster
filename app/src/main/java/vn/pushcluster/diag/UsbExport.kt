package vn.pushcluster.diag

import android.content.Context
import android.os.Environment
import vn.pushcluster.cluster.EcarxDimSink
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Lưu báo cáo cùng thư viện ECARX của xe ra USB.
 *
 * Chỉ cần tới khi ECARX nhận lệnh mà cluster không vẽ, và nhật ký không nói vì sao: khi đó phải đọc
 * chính thư viện này mới biết.
 */
internal class UsbExport(private val context: Context, private val folders: List<File> = systemFolders) {
    /** Tệp vừa lưu; null là không có USB nào ghi được. */
    fun save(report: List<String>, ecarx: List<Any>): File? {
        val folder = context.getExternalFilesDirs(null).filterNotNull().firstOrNull(Environment::isExternalStorageRemovable) ?: return null
        val file = File(folder, "push-cluster-bao-cao.zip")
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("bao-cao.txt"))
            zip.write(report.joinToString("\n").toByteArray())
            for (library in libraries(ecarx)) {
                zip.putNextEntry(ZipEntry(library.path.trimStart('/')))
                library.inputStream().use { it.copyTo(zip) }
            }
        }
        return file
    }

    /** Các tệp chứa mã của thư viện. Mỗi hãng đặt tên tệp một kiểu, nên tìm theo tên lớp ở bên trong. */
    fun libraries(ecarx: List<Any>): List<File> {
        val classes = (ecarx.map { it.javaClass.name } + EcarxDimSink.DIM).distinct()
            .map { "L${it.replace('.', '/')};".toByteArray(Charsets.ISO_8859_1) }
        return folders.flatMap { it.walk().maxDepth(4).toList() }
            .filter { file -> file.isFile && file.length() <= MAX_FILE && runCatching { classes.any { mentions(file, it) } }.getOrDefault(false) }
    }

    private fun mentions(file: File, name: ByteArray): Boolean = when (file.extension) {
        "jar", "apk" -> ZipFile(file).use { zip ->
            zip.entries().asSequence().filter { it.name.endsWith(".dex") }.any { entry -> zip.getInputStream(entry).use { contains(it, name) } }
        }
        "vdex", "odex", "oat" -> file.inputStream().use { contains(it, name) }
        else -> false
    }

    companion object {
        private const val MAX_FILE = 100L * 1024 * 1024
        private val systemFolders = listOf("/system", "/system_ext", "/product", "/vendor").map { File(it, "framework") }

        /** Tìm một chuỗi byte trong luồng, kể cả khi nó nằm vắt qua hai lần đọc. */
        fun contains(input: InputStream, wanted: ByteArray): Boolean {
            val buffer = ByteArray(64 * 1024 + wanted.size)
            var kept = 0
            while (true) {
                val read = input.read(buffer, kept, buffer.size - kept)
                if (read < 0) return false
                val end = kept + read
                for (start in 0..end - wanted.size) {
                    var i = 0
                    while (i < wanted.size && buffer[start + i] == wanted[i]) i++
                    if (i == wanted.size) return true
                }
                kept = minOf(end, wanted.size - 1)
                buffer.copyInto(buffer, 0, end - kept, end)
            }
        }
    }
}
