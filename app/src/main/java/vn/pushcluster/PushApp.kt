package vn.pushcluster

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import vn.pushcluster.cluster.ClusterController
import vn.pushcluster.gmaps.ArrowClassifier
import vn.pushcluster.gmaps.IconMemory
import vn.pushcluster.gmaps.toPixels

class PushApp : Application() {
    val prefs by lazy { Prefs(this) }
    val controller by lazy { ClusterController(this, prefs) }
    val icons by lazy { IconMemory(this) }
    val arrows by lazy {
        val names = assets.list(ARROW_DIR).orEmpty().filter { it.endsWith(".png") }
        ArrowClassifier(names.associate { it.removeSuffix(".png") to arrowBitmap(it.removeSuffix(".png")).toPixels() })
    }

    fun arrowBitmap(name: String) = assets.open("$ARROW_DIR/$name.png").use { BitmapFactory.decodeStream(it)!! }

    private companion object {
        const val ARROW_DIR = "maneuvers"
    }
}

val Context.app: PushApp get() = applicationContext as PushApp
