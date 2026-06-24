package com.yunus.camasirhane.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yunus.camasirhane.R

object NotificationHelper {
    private const val CHANNEL_ID = "reservation_reminder_v2"
    private const val CHANNEL_NAME = "Çamaşırhane Takip"
    private const val REMINDER_ID = 6666

    fun createNotificationChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Çamaşırhane randevu ve makine hatırlatmaları"
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    fun showReminderNotification(context: Context, machineName: String, time: String, type: String = "", reservationId: String? = null) {
        val machineEmoji = if (machineName.contains("Kurutma", ignoreCase = true)) "🌀" else "🧺"
        
        val prefs = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        val isConfirmed = reservationId != null && prefs.getBoolean("confirmed_$reservationId", false)

        var titleStr = "Hatırlatma"
        var textStr = ""
        var isOngoing = false
        var showButtons = false
        var isCancelOnly = false

        when (type) {
            "machine_started" -> { titleStr = "▶️ $machineName Başladı!"; textStr = "$machineName çalışmaya başladı. Süre: $time" }
            "machine_end_15" -> { titleStr = "⏰ $machineName"; textStr = "Makineniz 15 dakika sonra bitiyor. Hazırlanmaya başlayın!" }
            "machine_end_5" -> { titleStr = "🔔 $machineName - 5 Dakika!"; textStr = "Makineniz 5 dakika sonra bitiyor! Lütfen çamaşırhanenin yolunu tutun." }
            "machine_end_3" -> { titleStr = "🚨 $machineName - 3 Dakika!"; textStr = "Makineniz 3 dakika sonra duracak! Çamaşırlarınızı almaya gelin." }
            "machine_empty_now" -> { titleStr = "✅ $machineName Bitti!"; textStr = "Makineniz durdu! Lütfen çamaşırlarınızı boşaltmayı unutmayın."; isOngoing = true; showButtons = true; isCancelOnly = false }
            "machine_empty_remind" -> { titleStr = "⚠️ $machineName Boşaltılmadı!"; textStr = "Çamaşırlarınız hâlâ makinede! Lütfen en kısa sürede boşaltın, diğer kullanıcılar bekliyor."; isOngoing = true; showButtons = true; isCancelOnly = false }
            "final" -> { titleStr = "✅ İşlem Tamam: $machineName"; textStr = "Makineniz durdu. Lütfen çamaşırlarınızı boşaltmayı unutmayın."; isOngoing = true; showButtons = true }
            "reservation_auto_cancel" -> { titleStr = "❌ Randevuya Gidilmedi ve İptal Edildi"; textStr = "Başlangıç saati geçtiği için $machineName randevunuz otomatik iptal edilmiştir." }
            "reservation_15" -> {
                titleStr = "⏰ $machineName - 15 Dakika!"
                isOngoing = true
                if (isConfirmed) {
                    textStr = "Randevunuza 15 dk kaldı. Hazırlanmaya başlayın."
                    showButtons = false
                } else {
                    textStr = "Randevunuza 15 dk kaldı. Gidecek misiniz?"
                    showButtons = true
                }
            }
            "reservation_5" -> {
                titleStr = "⚠️ $machineName - 5 Dakika!"
                isOngoing = true
                if (isConfirmed) {
                    textStr = "Randevunuza 5 dk kaldı."
                    showButtons = false
                } else {
                    textStr = "Lütfen cevap verin! Gidecek misiniz?"
                    showButtons = true
                }
            }
            "reservation_3" -> {
                titleStr = "🚨 SON 3 DAKİKA!"
                isOngoing = true
                if (isConfirmed) {
                    textStr = "Randevunuza 3 dk kaldı. Lütfen makineyi başlatmayı unutmayın."
                    showButtons = false
                } else {
                    textStr = "Cevap vermediniz! Gidecek misiniz?"
                    showButtons = true
                }
            }
            "reservation_0" -> {
                titleStr = "🔴 RANDEVU ZAMANI!"
                textStr = "Randevu zamanı geldi! Makineyi hemen başlatmazsanız iptal edilecek."
                isOngoing = true
                showButtons = false
            }
            else -> { titleStr = "📍 Hatırlatma: $machineName"; textStr = "Randevunuz $time saatinde başlayacaktır!" }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.yunus.camasirhane.R.drawable.ic_notification_laundry)
            .setContentTitle(titleStr)
            .setContentText(textStr)
            .setStyle(NotificationCompat.BigTextStyle().bigText(textStr))
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setColor(0xFF007FFF.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(!isOngoing)
            .setOngoing(isOngoing)

        if (reservationId != null && showButtons) {
            if (type == "final" || type == "machine_empty_now" || type == "machine_empty_remind") {
                // "Boşalt" tuşu: bildirimi kaldırır (ve final ise timer'ı durdurur)
                if (type == "final") {
                    val stopIntent = Intent(context, LaundryTimerService::class.java).apply {
                        action = LaundryTimerService.STOP_ACTION
                        putExtra("reservation_id", reservationId)
                    }
                    val stopPendingIntent = PendingIntent.getService(context, System.currentTimeMillis().toInt(), stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Boşalt", stopPendingIntent)
                } else {
                    // machine_empty bildirimleri: sadece bildirimi kapat
                    val dismissIntent = Intent(context, AlarmReceiver::class.java).apply {
                        action = "DISMISS_EMPTY_NOTIFICATION"
                        putExtra("notification_id", reservationId.hashCode())
                    }
                    val dismissPendingIntent = PendingIntent.getBroadcast(context, reservationId.hashCode() + 500, dismissIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Boşalttım ✓", dismissPendingIntent)
                }
            } else if (type.startsWith("reservation_")) {
                val notAttendIntent = Intent(context, LaundryTimerService::class.java).apply {
                    action = LaundryTimerService.CANCEL_ACTION
                    putExtra("reservation_id", reservationId)
                }
                val notAttendPendingIntent = PendingIntent.getService(context, System.currentTimeMillis().toInt(), notAttendIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Gidemeyeceğim", notAttendPendingIntent)

                val attendIntent = Intent(context, LaundryTimerService::class.java).apply {
                    action = LaundryTimerService.ATTEND_ACTION
                    putExtra("reservation_id", reservationId)
                }
                val attendPendingIntent = PendingIntent.getService(context, (System.currentTimeMillis() + 1).toInt(), attendIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                builder.addAction(android.R.drawable.ic_menu_send, "Gideceğim", attendPendingIntent)
            }
        }

        val notification = builder.build()
        val notificationId = reservationId?.hashCode() ?: REMINDER_ID 

        try {
            NotificationManagerCompat.from(context).notify(
                notificationId,
                notification
            )
        } catch (e: SecurityException) {
            // Bildirim izni verilmemiş
        }
    }

    fun cancelNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(REMINDER_ID)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun scheduleAlarm(context: Context, timeInMillis: Long, machineName: String, time: String, type: String, reservationId: String, requestCode: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("machine_name", machineName)
            putExtra("time", time)
            putExtra("type", type)
            putExtra("reservation_id", reservationId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    fun cancelAlarms(context: Context, reservationId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        
        val requestCodesToCancel = listOf(
            reservationId.hashCode(),       // index 0
            reservationId.hashCode() + 1,   // index 1
            reservationId.hashCode() + 2,   // index 2
            reservationId.hashCode() + 999  // index 999 (auto_cancel)
        )
        
        for (requestCode in requestCodesToCancel) {
            val intent = Intent(context, AlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
