package vn.pushcluster.nav

import java.util.Locale

object Format {
    /** 250 m, 1,2 km. */
    fun distance(meters: Int) =
        if (meters < 1000) "$meters m" else String.format(Locale.GERMANY, "%.1f km", meters / 1000f)

    /** 25 phút, 1 giờ 5 phút. */
    fun duration(seconds: Int): String {
        val minutes = seconds / 60
        return if (minutes < 60) "$minutes phút" else "${minutes / 60} giờ ${minutes % 60} phút"
    }
}
