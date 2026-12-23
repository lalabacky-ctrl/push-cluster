package vn.pushcluster.gmaps

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import vn.pushcluster.Prefs

@RunWith(RobolectricTestRunner::class)
class MapsAppsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = Prefs(context)
    private val maps = MapsApps(context, prefs)

    private fun install(pkg: String, label: String, activity: String, service: String? = null) {
        val app = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; name = label }
        val packages = shadowOf(context.packageManager)
        packages.installPackage(PackageInfo().apply {
            packageName = pkg
            versionName = "25.1"
            applicationInfo = app
            services = arrayOf(ServiceInfo().apply { packageName = pkg; name = service ?: "$pkg.Service"; applicationInfo = app })
        })
        val main = ComponentName(pkg, activity)
        packages.addActivityIfNotPresent(main).applicationInfo = app
        packages.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun installed() = maps.installed().map { it.packageName }

    @Test fun findsMapsByItsClassesNotItsPackageName() {
        install("com.example.chat", "Chat", "com.example.chat.Main")
        assertEquals(emptyList<String>(), installed())
        assertFalse(maps.isMaps("com.example.chat"))
        assertFalse("gói chưa cài", maps.isMaps("com.example.none"))

        install("vn.xe.bando", "Bản đồ", "com.google.android.maps.MapsActivity")
        assertEquals(listOf("vn.xe.bando"), installed())
        assertTrue(maps.isMaps("vn.xe.bando"))
        assertEquals("25.1", maps.version("vn.xe.bando"))
    }

    @Test fun launcherActivityMayBeReplacedByTheRepackager() {
        install("vn.xe.bando", "Bản đồ", "vn.xe.KhoiDong", service = "com.google.android.apps.gmm.navigation.service.base.NavigationService")
        assertTrue(maps.isMaps("vn.xe.bando"))
        assertEquals("đã nhận ra qua thông báo thì màn hình trạng thái cũng phải thấy", listOf("vn.xe.bando"), installed())
    }

    @Test fun userChoiceReplacesDetection() {
        install("vn.xe.bando", "Bản đồ", "com.google.android.maps.MapsActivity")
        install("vn.xe.khac", "Khác", "vn.xe.khac.Main")
        assertEquals(listOf("vn.xe.bando", "vn.xe.khac"), maps.choices().map { it.packageName })

        prefs.mapsPackage = "vn.xe.khac"
        assertEquals(listOf("vn.xe.khac"), installed())
        assertTrue(maps.isMaps("vn.xe.khac"))
        assertFalse(maps.isMaps("vn.xe.bando"))

        prefs.mapsPackage = null
        assertTrue(maps.isMaps("vn.xe.bando"))
        assertFalse(maps.isMaps("vn.xe.khac"))
    }
}
