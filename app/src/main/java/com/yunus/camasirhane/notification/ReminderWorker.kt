package com.yunus.camasirhane.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val machineName = inputData.getString("machine_name") ?: "Makine"
        val time = inputData.getString("time") ?: ""
        val type = inputData.getString("type") ?: ""
        val reservationId = inputData.getString("reservation_id") ?: ""

        val repository = (applicationContext as com.yunus.camasirhane.LaundryApp).repository

        // Double check if the reservation is still active in DB
        if (reservationId.isNotBlank()) {
            val currentRes = repository.getReservationById(reservationId)
            if (currentRes == null || currentRes.status != "active") {
                // Machine is stopped or reservation cancelled, skip notification
                return Result.success()
            }
        }

        NotificationHelper.showReminderNotification(applicationContext, machineName, time, type, reservationId)

        // Sync with DB if it's the final notification
        if (type == "final" && reservationId.isNotBlank()) {
            repository.updateStatus(reservationId, "finished")
        }

        return Result.success()
    }
}
