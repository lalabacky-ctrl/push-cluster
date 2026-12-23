package vn.pushcluster.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.cluster.ClusterProbe
import vn.pushcluster.cluster.Route
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/** Hướng dẫn người dùng dò xem cluster hiện được kiểu tín hiệu nào. Rời màn hình này là ngừng phát. */
class ProbeActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 500)
        }
    }
    private var numbers = emptyList<Route>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.probe)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onClick(R.id.back) { finish() }
        onClick(R.id.seen_letters) { askSpot() }
        onClick(R.id.seen_nothing) { askBuiltInMap() }
        onClick(R.id.report) { startActivity(Intent(this, ReportActivity::class.java)) }
    }

    override fun onStart() {
        super.onStart()
        app.probe.start()
        refresh.run()
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        app.probe.stop()
        super.onStop()
    }

    private fun onClick(id: Int, action: () -> Unit) = requireViewById<Button>(id).setOnClickListener { action() }

    private fun render() {
        val probe = app.probe
        val current = probe.current
        show(R.id.probe_state, when {
            !probe.running -> getString(R.string.probe_stopped)
            current != null -> getString(R.string.probe_running, current.number, current.label)
            else -> getString(R.string.probe_not_connected, app.routes.ecarx.state.label)
        })
        requireViewById<View>(R.id.seen_letters).visibility = if (probe.screens > 0) View.VISIBLE else View.GONE
        if (probe.running) showNumbers(probe.ready())
    }

    /** Mỗi kiểu dùng được trên xe này một nút. */
    private fun showNumbers(ready: List<Route>) {
        val cycle = maxOf(ready.size, 1) * (ClusterProbe.TURN_MS / 1_000).toInt()
        show(R.id.probe_steps, getString(R.string.probe_steps, cycle + 5))
        if (ready == numbers) return
        numbers = ready
        val row = requireViewById<LinearLayout>(R.id.numbers).apply { removeAllViews() }
        for (route in ready) {
            val button = Button(this, null, 0, R.style.Action).apply {
                text = route.number.toString()
                textSize = 28f
                contentDescription = getString(R.string.probe_number, route.number, route.label)
                setOnClickListener { choose(route) }
            }
            row.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun choose(route: Route) = settle(route, "${route.number}, ${route.label}", getString(R.string.probe_chosen, route.number))

    /** Từ giờ dùng [route], và cho xem thử ngay bằng riêng cách đó. */
    private fun settle(route: Route, seen: String, advice: String) {
        app.probe.answer = seen
        app.prefs.route = route
        app.probe.stop()
        app.controller.test(NavInfo(Maneuver.RIGHT, 500, getString(R.string.test_road), 12_500, 25 * 60))
        advise(advice)
        render()
    }

    private fun advise(text: String) = requireViewById<TextView>(R.id.probe_result).run {
        this.text = text
        visibility = View.VISIBLE
    }

    /** Người dùng đọc nhãn trên cluster; từ đó app vẽ mũi tên vào đúng ô ấy. */
    private fun askSpot() {
        val spots = app.routes.display.spots()
        val labels = spots.keys.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.probe_which_letters)
            .setItems(labels) { _, which ->
                app.prefs.spot = spots.getValue(labels[which])
                settle(Route.SCREEN, "chữ ${labels[which]}", getString(R.string.probe_spot_chosen, labels[which]))
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** Câu trả lời tách được hai khả năng: cluster không có phần dẫn đường, hay app chưa gửi đúng cách. */
    private fun askBuiltInMap() {
        val answers = resources.getStringArray(R.array.probe_builtin_answers)
        AlertDialog.Builder(this)
            .setTitle(R.string.probe_builtin_question)
            .setItems(answers) { _, which ->
                app.probe.answer = "không thấy gì; bản đồ cài sẵn của xe: ${answers[which]}"
                advise(resources.getStringArray(R.array.probe_builtin_advice)[which])
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
