package vn.pushcluster.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import vn.pushcluster.R
import vn.pushcluster.app
import vn.pushcluster.nav.Maneuver
import vn.pushcluster.nav.NavInfo

/** Hướng dẫn người dùng dò xem cluster hiện được kiểu tín hiệu nào. Rời màn hình này là ngừng phát. */
class ProbeActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.probe)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onClick(R.id.back) { finish() }
        onClick(R.id.seen_card) { answer(R.string.probe_seen_card, R.string.probe_works) }
        onClick(R.id.seen_hud) { answer(R.string.probe_seen_hud, R.string.probe_works) }
        onClick(R.id.seen_letters) { askSpot() }
        onClick(R.id.seen_nothing) { answer(R.string.probe_seen_nothing, R.string.probe_send_report) }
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
        show(R.id.probe_state, if (probe.running) getString(R.string.probe_running, app.ecarx.state.label, probe.screens) else getString(R.string.probe_stopped))
        requireViewById<View>(R.id.seen_letters).visibility = if (probe.screens > 0) View.VISIBLE else View.GONE
    }

    private fun answer(seen: Int, advice: Int) {
        app.prefs.spot = null // không thấy chữ trên màn hình phụ thì thôi vẽ lên đó
        app.probe.answer = getString(seen)
        advise(getString(advice))
    }

    private fun advise(text: String) = requireViewById<TextView>(R.id.probe_result).run {
        this.text = text
        visibility = View.VISIBLE
    }

    /** Người dùng đọc nhãn trên cluster; từ đó app vẽ mũi tên vào đúng ô ấy. */
    private fun askSpot() {
        val spots = app.display.spots()
        val labels = spots.keys.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.probe_which_letters)
            .setItems(labels) { _, which ->
                val label = labels[which]
                app.prefs.spot = spots.getValue(label)
                app.probe.answer = getString(R.string.probe_seen_letters) + ": " + label
                app.probe.stop()
                app.controller.test(NavInfo(Maneuver.RIGHT, 500, getString(R.string.test_road), 12_500, 25 * 60))
                advise(getString(R.string.probe_spot_chosen, label))
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
