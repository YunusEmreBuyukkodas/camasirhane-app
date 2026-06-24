package com.yunus.camasirhane.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yunus.camasirhane.LaundryApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // "Boşalttım" tuşuna basıldığında bildirimi kaldır
        if (intent.action == "DISMISS_EMPTY_NOTIFICATION") {
            val notificationId = intent.getIntExtra("notification_id", 0)
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            manager.cancel(notificationId)
            return
        }

        val machineName = intent.getStringExtra("machine_name") ?: "Makine"
        val time = intent.getStringExtra("time") ?: ""
        val type = intent.getStringExtra("type") ?: ""
        val reservationId = intent.getStringExtra("reservation_id") ?: ""

        val repository = (context.applicationContext as LaundryApp).repository

        CoroutineScope(Dispatchers.IO).launch {
            NotificationHelper.showReminderNotification(context, machineName, time, type, reservationId)

            // Sync with DB if it's the final notification
            if (type == "final" && reservationId.isNotBlank()) {
                repository.updateStatus(reservationId, "finished")
            }
        }
    }
}
