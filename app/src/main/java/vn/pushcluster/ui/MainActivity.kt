package vn.pushcluster.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import vn.pushcluster.BuildConfig
import vn.pushcluster.Diag
import vn.pushcluster.ListenerAccess
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.cluster.CarConfig
import vn.pushcluster.cluster.ClusterSink
import vn.pushcluster.cluster.Device
import vn.pushcluster.cluster.Route
import vn.pushcluster.gmaps.GoogleMapsListener
import vn.pushcluster.gmaps.IconMemory
import vn.pushcluster.gmaps.MapsApps
import vn.pushcluster.nav.Format
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo
import vn.pushcluster.system.KeepAlive
import java.util.Date

/** Màn hình chính: xem trạng thái, thử cluster, chỉnh tuỳ chọn và sửa mũi tên nhận sai. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, REFRESH_MS)
        }
    }
    private var shownIcons: List<Any?>? = null
    private var maps = emptyList<MapsApps.App>()
    private val changed = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        requireViewById<Button>(R.id.grant).setOnClickListener { requestAccess() }
        requireViewById<Button>(R.id.pick_maps).setOnClickListener { pickMaps() }
        requireViewById<Button>(R.id.unmute_maps).setOnClickListener { muted().forEach { app.maps.enableNotifications(it.packageName) }; render() }
        requireViewById<Button>(R.id.report).setOnClickListener { startActivity(Intent(this, ReportActivity::class.java)) }
        bindTests()
        bindOptions()
    }

    override fun onStart() {
        super.onStart()
        app.controller.listeners += changed
        // Để các dòng trạng thái đúng ngay, không đợi tới lúc đẩy.
        if (BuildConfig.SYSTEM_UID) app.routes.survey()
        maps = app.maps.installed()
        refresh.run()
    }

    override fun onStop() {
        app.controller.listeners -= changed
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun requestAccess() {
        if (!ListenerAccess.request(this)) requireViewById<TextView>(R.id.grant_help).apply {
            text = getString(R.string.grant_by_adb, ListenerAccess.ADB_COMMAND)
            visibility = View.VISIBLE
        }
        render()
    }

    private fun muted() = maps.filter { app.maps.notificationsEnabled(it.packageName) == false }

    private fun pickMaps() {
        val choices = listOf(null) + app.maps.choices()
        AlertDialog.Builder(this)
            .setTitle(R.string.pick_maps_question)
            .setSingleChoiceItems(
                choices.map { it?.run { "$label ($packageName)" } ?: getString(R.string.pick_maps_auto) }.toTypedArray(),
                choices.indexOfFirst { it?.packageName == app.prefs.mapsPackage },
            ) { dialog, which ->
                app.prefs.mapsPackage = choices[which]?.packageName
                maps = app.maps.installed()
                GoogleMapsListener.current?.rescan()
                dialog.dismiss()
                render()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun bindTests() {
        val grid = requireViewById<GridLayout>(R.id.tests)
        for (maneuver in Maneuver.entries - Maneuver.UNKNOWN) {
            val button = Button(this, null, 0, android.R.style.Widget_Material_Button_Borderless).apply {
                text = maneuver.label
                isAllCaps = false
                textSize = 14f
                setPadding(0, dp(8), 0, dp(8))
                setCompoundDrawables(null, app.arrow(maneuver, dp(44)), null, null)
                setOnClickListener {
                    val again = app.controller.testing == maneuver
                    val exit = 2.takeIf { maneuver == Maneuver.ROUNDABOUT }
                    app.controller.test(if (again) null else NavInfo(maneuver, 500, getString(R.string.test_road), 12_500, 25 * 60, exit))
                }
            }
            grid.addView(button, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f),
            ).apply { width = 0 })
        }
        // Chỉ uid hệ thống mới gửi được mọi kiểu tín hiệu cần dò.
        requireViewById<Button>(R.id.probe).apply {
            visibility = if (BuildConfig.SYSTEM_UID) View.VISIBLE else View.GONE
            setOnClickListener { startActivity(Intent(this@MainActivity, ProbeActivity::class.java)) }
        }
    }

    private fun bindOptions() {
        val prefs = app.prefs
        fun switch(id: Int, value: Boolean, set: (Boolean) -> Unit) = requireViewById<Switch>(id).apply {
            isChecked = value
            setOnCheckedChangeListener { _, checked -> set(checked); app.controller.refresh() }
        }
        switch(R.id.enabled, prefs.enabled) { prefs.enabled = it }
        switch(R.id.strip, prefs.stripDiacritics) { prefs.stripDiacritics = it }
        // Xe nhận nguyên cả tên đường thì không có chữ chạy để mà tắt.
        switch(R.id.full_text, prefs.fullText) { prefs.fullText = it }.visibility = if (Device.current.takesPackets) View.GONE else View.VISIBLE
        switch(R.id.hud, prefs.hud) { prefs.hud = it }.visibility = if (Device.current.hasHud) View.VISIBLE else View.GONE

        switch(R.id.keep_alive, prefs.keepAlive) { prefs.keepAlive = it; KeepAlive.apply(this) }
        requireViewById<Button>(R.id.route).setOnClickListener { pickRoute() }
    }

    private fun pickRoute() {
        val current = app.prefs.route
        val choices = Route.entries.filter { it == Route.AUTO || it == current || app.routes.all.getValue(it).state != ClusterSink.State.MISSING }
        AlertDialog.Builder(this)
            .setTitle(R.string.route_question)
            .setSingleChoiceItems(
                choices.map { if (it == Route.AUTO) it.label else "${it.number}. ${it.label}" }.toTypedArray(),
                choices.indexOf(current),
            ) { dialog, which ->
                app.prefs.route = choices[which]
                app.controller.refresh()
                dialog.dismiss()
                render()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun render() {
        renderStatus()
        renderShown(app.controller.shown)
        renderIcons()
        show(R.id.log, Diag.text())
    }

    private fun renderStatus() {
        val granted = ListenerAccess.granted(this)
        requireViewById<View>(R.id.grant).visibility = if (granted) View.GONE else View.VISIBLE
        if (granted) requireViewById<View>(R.id.grant_help).visibility = View.GONE

        val muted = muted()
        requireViewById<View>(R.id.pick_maps).visibility = if (maps.isEmpty() || app.prefs.mapsPackage != null) View.VISIBLE else View.GONE
        requireViewById<View>(R.id.unmute_maps).visibility = if (muted.isEmpty()) View.GONE else View.VISIBLE
        show(R.id.status, SpannableStringBuilder().apply {
            status(if (granted) R.color.good else R.color.bad, "Quyền đọc thông báo: " + if (granted) "đã cấp" else "chưa cấp")
            for (map in maps) {
                val version = app.maps.version(map.packageName)
                val name = if (map.packageName == MapsApps.OFFICIAL) version else "${map.label} $version, gói ${map.packageName}"
                status(if (map in muted) R.color.bad else R.color.good, "Google Maps: $name" + if (map in muted) ", đang bị tắt thông báo" else "")
            }
            if (maps.isEmpty()) status(R.color.bad, "Google Maps: không tìm thấy")
            for ((name, state) in app.routes.states) when (state) {
                ClusterSink.State.READY -> status(R.color.good, "$name: ${state.label}")
                ClusterSink.State.CONNECTING -> status(R.color.warn, "$name: ${state.label}")
                // Phần nhiều xe không có hết mọi thứ, chỉ thiếu ECARX mới đáng nói.
                ClusterSink.State.MISSING -> if (name == app.routes.ecarx.title) status(R.color.bad, "$name: ${state.label}")
            }
            if (app.prefs.keepAlive) status(R.color.good, "Chạy nền: từ ${DateFormat.getTimeFormat(this@MainActivity).format(startedAt())}")
            else status(R.color.warn, "Chạy nền: đang tắt")
            status(R.color.text_dim, "Đầu xe: ${Device.current.model}")
            if (CarConfig.current.run { known && !clusterLinked }) status(R.color.warn, getString(R.string.cluster_not_linked))
        })

        val route = app.prefs.route
        show(R.id.route, getString(R.string.option_route, if (route == Route.AUTO) route.label else "${route.number}. ${route.label}"))
        val mixed = when {
            route != Route.AUTO || !BuildConfig.SYSTEM_UID -> null
            Device.current.takesPackets -> getString(R.string.test_both)
            Device.current.unknown -> getString(R.string.test_unknown, Device.current.model)
            else -> null
        }
        requireViewById<View>(R.id.test_unknown).visibility = if (mixed == null) View.GONE else View.VISIBLE
        show(R.id.test_unknown, mixed.orEmpty())
    }

    /** Lúc tiến trình của app được khởi động. */
    private fun startedAt() = Date(System.currentTimeMillis() - SystemClock.elapsedRealtime() + Process.getStartElapsedRealtime())

    private fun SpannableStringBuilder.status(color: Int, line: String) {
        if (isNotEmpty()) append('\n')
        append("●  ", ForegroundColorSpan(getColor(color)), 0).append(line)
    }

    private fun renderShown(info: NavInfo?) {
        requireViewById<ImageView>(R.id.arrow).apply {
            visibility = if (info == null) View.GONE else View.VISIBLE
            if (tag != info?.maneuver) setImageDrawable(info?.let { app.arrow(it.maneuver, dp(96)) })
            tag = info?.maneuver
        }
        requireViewById<View>(R.id.distance).visibility = if (info == null) View.GONE else View.VISIBLE
        show(R.id.distance, info?.distanceMeters?.let(Format::distance) ?: info?.maneuver?.label.orEmpty())
        show(R.id.road, info?.text ?: getString(if (app.prefs.enabled) R.string.nothing_shown else R.string.paused))
        show(R.id.trip, listOfNotNull(
            info?.remainingMeters?.let { "Còn ${Format.distance(it)}" },
            info?.remainingSeconds?.let(Format::duration),
        ).joinToString(" · "))

        val sink = app.controller.active
        requireViewById<TextView>(R.id.delivery).apply {
            visibility = if (info == null) View.GONE else View.VISIBLE
            setTextColor(getColor(if (sink == null) R.color.warn else R.color.good))
        }
        show(R.id.delivery, if (sink == null) getString(R.string.not_delivered) else getString(R.string.delivered, sink.title))
        requireViewById<View>(R.id.delivery_hint).visibility = if (info == null || sink?.hint == null) View.GONE else View.VISIBLE
        show(R.id.delivery_hint, sink?.hint.orEmpty())
    }

    private fun renderIcons() {
        val entries = app.icons.entries()
        val state = entries.map { listOf(it.id, it.detected, it.chosen) }
        if (state == shownIcons) return
        shownIcons = state

        requireViewById<TextView>(R.id.icons_hint).setText(if (entries.isEmpty()) R.string.icons_empty else R.string.icons_hint)
        val row = requireViewById<LinearLayout>(R.id.icons).apply { removeAllViews() }
        for (entry in entries) {
            val picture = BitmapDrawable(resources, BitmapFactory.decodeFile(entry.file.path)).apply { setBounds(0, 0, dp(64), dp(64)) }
            val tile = Button(this).apply {
                text = entry.chosen?.let { "${it.label} ✓" } ?: entry.detected
                isAllCaps = false
                textSize = 14f
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.icon_tile)
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setCompoundDrawables(null, picture, null, null)
                setOnClickListener { askManeuver(entry) }
            }
            row.addView(tile, LinearLayout.LayoutParams(dp(128), ViewGroup.LayoutParams.MATCH_PARENT).apply { setMargins(0, dp(8), dp(8), 0) })
        }
    }

    private fun askManeuver(entry: IconMemory.Entry) {
        val choices = listOf(null) + Maneuver.entries
        AlertDialog.Builder(this)
            .setTitle(R.string.icon_question)
            .setSingleChoiceItems(
                choices.map { it?.label ?: getString(R.string.icon_auto) }.toTypedArray(),
                choices.indexOf(entry.chosen),
            ) { dialog, which ->
                app.icons.choose(entry.id, choices[which])
                dialog.dismiss()
                render()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val REFRESH_MS = 1_000L
    }
}

/** Các trang vẽ lại mỗi giây; chỉ chạm vào View khi chữ thật sự đổi, để trình đọc màn hình không bị nhắc liên tục. */
internal fun Activity.show(id: Int, value: CharSequence) {
    val view = requireViewById<TextView>(id)
    if (view.text.toString() != value.toString()) view.text = value
}
