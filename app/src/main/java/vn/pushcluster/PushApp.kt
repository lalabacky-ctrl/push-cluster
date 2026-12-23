package vn.pushcluster

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import vn.pushcluster.cluster.ClusterController
import vn.pushcluster.cluster.ClusterProbe
import vn.pushcluster.cluster.DisplaySink
import vn.pushcluster.cluster.EcarxDimSink
import vn.pushcluster.cluster.SunraySink
import vn.pushcluster.gmaps.ArrowClassifier
import vn.pushcluster.gmaps.IconMemory
import vn.pushcluster.gmaps.MapsApps
import vn.pushcluster.gmaps.toPixels
import vn.pushcluster.nav.Maneuver

class PushApp : Application() {
    val prefs by lazy { Prefs(this) }
    val ecarx by lazy { EcarxDimSink(this, prefs) }
    val display by lazy { DisplaySink(this, prefs) }
    val controller by lazy { ClusterController(prefs, ecarx, SunraySink(this, prefs), display) }
    val probe by lazy { ClusterProbe(controller, ecarx, display) }
    val maps by lazy { MapsApps(this, prefs) }
    val icons by lazy { IconMemory(this) }
    val arrows by lazy {
        val names = assets.list(ARROW_DIR).orEmpty().filter { it.endsWith(".png") }.map { it.removeSuffix(".png") }
        ArrowClassifier(names.associateWith { arrowBitmap(it).toPixels() })
    }

    /** Mũi tên mẫu của Google là nét đen; đảo màu để nổi trên nền tối mà vẫn phân biệt được nhánh phụ. */
    fun arrow(maneuver: Maneuver, size: Int): Drawable? = maneuver.picture?.let { name ->
        BitmapDrawable(resources, arrowBitmap(name)).apply {
            setBounds(0, 0, size, size)
            colorFilter = invert
        }
    }

    private fun arrowBitmap(name: String) = assets.open("$ARROW_DIR/$name.png").use { BitmapFactory.decodeStream(it)!! }

    private companion object {
        const val ARROW_DIR = "maneuvers"

        val invert = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }
}

val Context.app: PushApp get() = applicationContext as PushApp
