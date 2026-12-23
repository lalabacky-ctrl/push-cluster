package vn.pushcluster.diag

import android.os.Process
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import vn.pushcluster.app
import java.io.File
import java.nio.file.Files
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class DiagTest {
    private fun read(content: String): String {
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
        val bytes = content.substringAfter(':').substringAfter(':').chunked(3).flatMap { group ->
            val n = group.foldIndexed(0) { i, sum, c -> sum + alphabet.indexOf(c) * listOf(1, 45, 2025)[i] }
            if (group.length == 3) listOf(n / 256, n % 256) else listOf(n)
        }.map(Int::toByte).toByteArray()
        val out = ByteArray(1_000_000)
        val size = Inflater(true).run { setInput(bytes); inflate(out) }
        return String(out, 0, size)
    }

    private fun scan(content: String): String {
        val image = QrCodes.draw(content)
        val pixels = IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) }
        val source = RGBLuminanceSource(image.width, image.height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.PURE_BARCODE to true)).text
    }

    @Test fun reportSurvivesTheTripThroughQrCodes() {
        val random = Random(1)
        val lines = List(120) { "dòng $it: Đường Nguyễn Trãi ${random.nextInt()} ${random.nextInt()}" }
        val packed = QrCodes.pack(lines)
        assertEquals(lines.size, packed.lines)
        assertTrue(packed.contents.size > 1)
        assertTrue(packed.contents.withIndex().all { (i, c) -> c.startsWith("PC1:${i + 1}/${packed.contents.size}:") })
        assertEquals("mỗi mã giải nén riêng được", lines, packed.contents.flatMap { read(scan(it)).lines() })
    }

    @Test fun tooLongReportsKeepTheirBeginning() {
        val random = Random(1)
        val lines = List(2_000) { "${random.nextLong()} ${random.nextLong()}" }
        val packed = QrCodes.pack(lines)
        assertEquals(QrCodes.MAX_CODES, packed.contents.size)
        assertEquals(lines.take(packed.lines), packed.contents.flatMap { read(it).lines() })
    }

    /** Dòng dài và khó nén nhất mà báo cáo có thể tạo ra vẫn phải vừa một mã. */
    @Test fun longestLineFitsOneCode() {
        val random = Random(1)
        val line = String(CharArray(180) { "ạảãâậẩẫăặẳẵẹẻẽêệểễịỉĩọỏõôộổỗơợởỡụủũưựửữỵỷỹ"[random.nextInt(42)] })
        assertEquals(line, read(scan(QrCodes.pack(listOf(line)).contents.single())))
    }

    @Test fun identityAndPositionAreRemoved() {
        assertEquals("VIN=<số khung> ở <toạ độ>,<toạ độ>", Privacy.scrub("VIN=L6TCX2E70NE000001 ở 10.7626219,106.6601722"))
        val harmless = "com.ecarx.xui.adaptapi 1.2.3 ABCDEFGHJKLMNPRST 12345678901234567 21.5"
        assertEquals(harmless, Privacy.scrub(harmless))
        for (name in listOf("sys.ecarx.vin", "sys.ecarx.sn", "sys.ecarx.xdsn", "sys.ecarx.ihuid", "ro.serialno")) assertTrue(name, Privacy.identifies("[$name]: [1]"))
        for (name in listOf("sys.ecarx.f110_config", "persist.navi.guidance", "ro.ecarx.version.platform")) assertFalse(name, Privacy.identifies("[$name]: [vin]"))
    }

    @Test fun systemLogKeepsOnlyRelevantLinesOnce() {
        val log = SystemLog()
        val mine = android.os.Process.myPid()
        log.take("D/NaviInteractionImpl( 4321): updateNavigationInfo distance 150")
        log.take("D/NaviInteractionImpl( 4321): updateNavigationInfo distance 140")
        log.take("W/DimService( 4321): drop: function not supported")
        log.take("I/WifiManager( 4321): scan")
        log.take("D/CmdSmdManager( 77): composeMcuData prop=0x2170a047 01 18 00 07 08 41 00")
        log.take("D/NavigationBar( 4321): layout")
        log.take("W/System.err( $mine): java.lang.SecurityException")
        log.take("I/PushCluster( $mine): cluster")
        log.take("--------- beginning of main")
        assertEquals(
            listOf(
                "×2 D/NaviInteractionImpl: updateNavigationInfo distance 150", "W/DimService: drop: function not supported",
                "D/CmdSmdManager: composeMcuData prop=0x2170a047 01 18 00 07 08 41 00", "W/System.err: java.lang.SecurityException",
            ),
            log.lines(),
        )
    }

    @Test fun talkativeSourceDoesNotCrowdOutTheOthers() {
        val log = SystemLog()
        for (word in 'a'..'z') log.take("D/VietmapNavigation( 777): câu $word")
        log.take("I/vn.pushcluster(${Process.myPid()}): Background concurrent copying GC freed 15698(3MB) AllocSpace objects")
        log.take("W/DimService( 4321): drop: function not supported")
        assertEquals(13, log.lines().size)
        assertEquals("W/DimService: drop: function not supported", log.lines().last())
    }

    @Test fun servicesTheAppIsBoundToAreFound() {
        val dump = """
          * ServiceRecord{1 u0 com.android.systemui/.ImageWallpaper}
              * Client AppBindRecord{956631e ProcessRecord{93f01ff 1837:system/1000}}
                  ConnectionRecord{e043e5b u0 CR FGSA UI com.android.systemui/.ImageWallpaper:@324c96a}
          * ServiceRecord{2 u0 com.ecarx.dim/.DimService}
              * Client AppBindRecord{d0aa834 ProcessRecord{93f01ff 4045:vn.pushcluster/1000}}
                  ConnectionRecord{8b074f9 u0 CR FGS com.ecarx.dim/.DimService:@b675fc0}
              ConnectionRecord{8b074f9 u0 CR FGS com.ecarx.dim/.DimService:@b675fc0}
        """.lineSequence()
        assertEquals(listOf("com.ecarx.dim/.DimService"), Report.boundServices(dump, pid = 4045))
    }

    @Test fun libraryOnTheCarIsListed() {
        val types = ApiDump.types(listOf(DimInteraction()))
        val api = types.map(ApiDump::describe)
        assertTrue(api.any { it.startsWith("com.ecarx.xui.adaptapi.diminteraction.INaviInteraction {") && "updateAddresses(int,List)" in it })
        assertTrue(api.any { it.startsWith("com.ecarx.xui.adaptapi.diminteraction.INaviInteraction\$INavigationInfo {") && "getETA():long" in it })
        assertTrue(types.mapNotNull(ApiDump::constants).any { "NAVIGATION_STATUS_GUIDING=2" in it })
    }

    @Test fun libraryFilesAreFoundByTheClassesInside() {
        val folder = Files.createTempDirectory("framework").toFile()
        fun jar(name: String, dex: ByteArray) = ZipOutputStream(File(folder, name).outputStream()).use {
            it.putNextEntry(ZipEntry("classes.dex"))
            it.write(dex)
        }
        val wanted = "Lcom/ecarx/xui/adaptapi/diminteraction/DimInteraction;".toByteArray()
        jar("la.jar", ByteArray(100_000))
        jar("xe.jar", ByteArray(65_530) + wanted + ByteArray(10)) // nằm vắt qua hai lần đọc
        File(folder, "arm64").mkdir()
        File(folder, "arm64/boot-xe.vdex").writeBytes(ByteArray(10) + wanted)
        File(folder, "ghi-chu.txt").writeBytes(wanted)
        val found = UsbExport(RuntimeEnvironment.getApplication(), listOf(folder, File(folder, "khong-co"))).libraries(emptyList())
        assertEquals(setOf("xe.jar", "boot-xe.vdex"), found.map { it.name }.toSet())
    }

    @Test fun onlyTheCodeOfInstalledAppsIsExported() {
        val folder = Files.createTempDirectory("app").toFile()
        val apk = File(folder, "BanDo.apk").apply {
            ZipOutputStream(outputStream()).use { zip ->
                for (name in listOf("AndroidManifest.xml", "classes.dex", "classes2.dex", "assets/map.dat", "res/a.png")) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(name.toByteArray())
                }
            }
        }
        val vdex = File(folder, "BanDo.vdex").apply { writeText("mã") }
        val out = File(folder, "out.zip")
        ZipOutputStream(out.outputStream()).use { zip -> for (file in listOf(apk, vdex)) UsbExport(RuntimeEnvironment.getApplication()).copy(file, zip) }
        val names = ZipFile(out).use { zip -> zip.entries().asSequence().map { it.name.substringAfter(folder.name + "/") }.toList() }
        assertEquals(listOf("BanDo.apk/AndroidManifest.xml", "BanDo.apk/classes.dex", "BanDo.apk/classes2.dex", "BanDo.vdex"), names)
    }

    @Test fun reportCoversEverySectionWithoutFailing() {
        val app = RuntimeEnvironment.getApplication().app
        app.routes.ecarx.connect()
        val text = Report(app).lines().joinToString("\n")
        for (part in listOf("Push Cluster", "getNaviMode=2", "Dịch vụ vẽ cluster của Android: không có com.android.car", "== Bản đồ", "== Màn hình", "== Hàm ECARX", "INaviInteraction", "== Tín hiệu của xe khi dò", "== Nhật ký", "== Gói liên quan", "== Hằng số ECARX")) {
            assertTrue(part, part in text)
        }
        assertFalse(text, Report(app).lines().any { it.length > 180 })
    }
}
