package vn.pushcluster.diag

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import vn.pushcluster.Diag
import vn.pushcluster.cluster.DimLink
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Lưu báo cáo ra USB, cùng thư viện ECARX của xe, những app hệ thống chuyển lệnh từ thư viện đó tới cluster, và
 * bản đồ cài sẵn, vốn biết cách ra lệnh đúng.
 *
 * Chỉ cần tới khi ECARX nhận lệnh mà cluster không vẽ, và nhật ký không nói vì sao: khi đó phải đọc
 * chính các phần mềm này mới biết.
 */
internal class UsbExport(private val context: Context, private val folders: List<File> = systemFolders) {
    /** Tệp vừa lưu; null là không có USB nào ghi được. */
    fun save(report: List<String>, ecarx: List<Any>): File? {
        val folder = context.getExternalFilesDirs(null).filterNotNull().firstOrNull(Environment::isExternalStorageRemovable) ?: return null
        val file = File(folder, "push-cluster-bao-cao.zip")
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("bao-cao.txt"))
            zip.write(report.joinToString("\n").toByteArray())
            for (part in (libraries(ecarx) + services()).distinct()) {
                try { copy(part, zip) } catch (e: IOException) { Diag.log("Bỏ qua ${part.path}: $e") } // USB đầy thì lúc đóng tệp vẫn báo lỗi
            }
        }
        return file
    }

    /** Của tệp APK thì chỉ lấy phần mã: hình ảnh và dữ liệu bản đồ rất nặng mà không nói gì về cluster. */
    internal fun copy(file: File, zip: ZipOutputStream) {
        val path = file.path.trimStart('/')
        if (file.extension == "apk") ZipFile(file).use { apk ->
            for (entry in apk.entries().asSequence().filter { code.matches(it.name) }) {
                zip.putNextEntry(ZipEntry("$path/${entry.name}"))
                apk.getInputStream(entry).use { it.copyTo(zip) }
            }
        } else {
            zip.putNextEntry(ZipEntry(path))
            file.inputStream().use { it.copyTo(zip) }
        }
    }

    /** Các tệp chứa mã của thư viện. Mỗi hãng đặt tên tệp một kiểu, nên tìm theo tên lớp ở bên trong. */
    fun libraries(ecarx: List<Any>): List<File> {
        val classes = (ecarx.map { it.javaClass.name } + DimLink.ECARX).distinct()
            .map { "L${it.replace('.', '/')};".toByteArray(Charsets.ISO_8859_1) }
        return folders.flatMap { it.walk().maxDepth(4).toList() }
            .filter { file -> file.isFile && file.length() <= MAX_FILE && runCatching { classes.any { mentions(file, it) } }.getOrDefault(false) }
    }

    /** Tệp cài đặt của các app hệ thống lo phần cluster, kèm mã đã biên dịch nằm cạnh nó. */
    private fun services(): List<File> {
        val bound = runCatching { Report.boundServices() }.getOrDefault(emptyList()).map { it.substringBefore('/') }
        return context.packageManager.getInstalledApplications(0)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && (it.packageName in bound || relay.containsMatchIn(it.packageName)) }
            .filter { it.packageName != "android" } // nằm chung thư mục với toàn bộ framework
            .flatMap { File(it.sourceDir).parentFile?.walk()?.maxDepth(3)?.toList().orEmpty() }
            .filter { it.isFile && it.canRead() && (it.extension == "apk" || it.length() <= MAX_FILE) }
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
        private val relay = Regex("""\bdim|dim\b|dimservice|\bipk|cluster|navi(?!gationbar)|autonavi|amap|geely\.map|mediacenter|^com\.android\.car$""", RegexOption.IGNORE_CASE)
        private val code = Regex("""classes\d*\.dex|AndroidManifest\.xml|resources\.arsc""")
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
