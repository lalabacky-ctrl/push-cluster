package vn.pushcluster.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import vn.pushcluster.Diag
import vn.pushcluster.app

/**
 * Xe vừa mở, hoặc app vừa được cập nhật. Riêng việc nhận tin này đã khiến Android khởi động app nếu nó chưa
 * chạy; nếu đang dẫn đường dở thì mở lại phiên trên cluster.
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Diag.log("Xe vừa mở: ${intent.action?.substringAfterLast('.')}")
        context.app.controller.restart()
    }
}
