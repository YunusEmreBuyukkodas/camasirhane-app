package com.yunus.camasirhane.notification

import android.app.*
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.work.WorkManager
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.MainActivity
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.data.repository.ReservationRepository
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

data class MachineTimerState(
    val reservationId: String,
    val machineName: String,
    val machineType: String,
    val durationMinutes: Int,
    val startTimeMillis: Long
)

class LaundryTimerService : Service() {

    private val CHANNEL_ID = "laundry_timer_channel_v2"
    private val FINISHED_CHANNEL_ID = "laundry_finished_channel"
    
    private val activeMachines = ConcurrentHashMap<String, MachineTimerState>()
    // Veritabanına "finished" olarak güncellenmiş olan makinelerin ID'lerini tutarız ki sürekli güncelleme yapmayalım.
    private val dbUpdatedFinishedIds = mutableSetOf<String>()
    
    private var timerJob: Job? = null
    
    private lateinit var repository: ReservationRepository

    override fun onCreate() {
        super.onCreate()
        repository = (application as LaundryApp).repository
    }

    companion object {
        const val STOP_ACTION = "com.yunus.camasirhane.STOP_TIMER"
        const val CANCEL_ACTION = "com.yunus.camasirhane.CANCEL_RESERVATION"
        const val ATTEND_ACTION = "com.yunus.camasirhane.ATTEND_RESERVATION"
        const val START_RESERVATION_ACTION = "com.yunus.camasirhane.START_RESERVATION"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null && activeMachines.isEmpty()) {
            restoreTimerState()
            if (activeMachines.isEmpty()) {
                stopSelf()
                return START_NOT_STICKY
            } else {
                startTicking()
            }
        }

        val reservationId = intent?.getStringExtra("reservation_id")

        if (intent?.action == STOP_ACTION && reservationId != null) {
            val skipDbUpdate = intent.getBooleanExtra("skip_db_update", false)
            stopTimerInternal(reservationId, skipDbUpdate)
            return START_STICKY
        }

        if (intent?.action == CANCEL_ACTION && reservationId != null) {
            CoroutineScope(Dispatchers.IO).launch {
                // "Gidemeyeceğim" iptal demektir, "cancelled" olarak işaretle
                repository.updateStatusAndCleanSchedule(reservationId, "cancelled")
                
                // Kalan tüm alarm (15, 5, 3 dk) bildirimlerini TAMAMEN iptal et
                com.yunus.camasirhane.notification.NotificationHelper.cancelAlarms(applicationContext, reservationId)
                
                // O anki bildirimi ekrandan sil
                val manager = getSystemService(android.app.NotificationManager::class.java)
                manager.cancel(reservationId.hashCode())
                
                androidx.work.WorkManager.getInstance(this@LaundryTimerService).cancelAllWorkByTag(reservationId)
            }
            return START_STICKY
        }

        if (intent?.action == ATTEND_ACTION && reservationId != null) {
            // Gideceğim denildi, state'i kaydet
            val prefs = getSharedPreferences("user_prefs", android.content.Context.MODE_PRIVATE)
            prefs.edit().putBoolean("confirmed_$reservationId", true).apply()
            
            // Mevcut bildirimi ekrandan temizle
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager.cancel(reservationId.hashCode())
            return START_STICKY
        }

        if (intent?.action == START_RESERVATION_ACTION && reservationId != null) {
            CoroutineScope(Dispatchers.IO).launch {
                val res = repository.getReservationById(reservationId)
                if (res != null) {
                    val st = java.time.LocalTime.parse(res.startTime)
                    val et = java.time.LocalTime.parse(res.endTime)
                    val duration = java.time.temporal.ChronoUnit.MINUTES.between(st, et).toInt()
                    val machine = com.yunus.camasirhane.data.model.Machine.getById(res.machineId)
                    
                    val updates = mapOf(
                        "isImmediate" to true,
                        "startTimeMillis" to System.currentTimeMillis(),
                        "durationMinutes" to duration,
                        "status" to "active",
                        "updatedAtMillis" to System.currentTimeMillis()
                    )
                    repository.updateReservation(reservationId, updates)
                    
                    val manager = getSystemService(android.app.NotificationManager::class.java)
                    manager.cancel(reservationId.hashCode())
                    androidx.work.WorkManager.getInstance(this@LaundryTimerService).cancelAllWorkByTag(reservationId)

                    val serviceIntent = Intent(this@LaundryTimerService, LaundryTimerService::class.java).apply {
                        putExtra("reservation_id", res.id)
                        putExtra("machine_name", machine?.name ?: "Makine")
                        putExtra("machine_type", machine?.type?.name ?: "")
                        putExtra("duration_minutes", duration)
                        putExtra("start_time_millis", System.currentTimeMillis())
                    }
                    startService(serviceIntent)
                }
            }
            return START_STICKY
        }

        if (intent != null && reservationId != null && intent.action == null) {
            val name = intent.getStringExtra("machine_name") ?: "Makine"
            val type = intent.getStringExtra("machine_type") ?: ""
            val duration = intent.getIntExtra("duration_minutes", 0)
            val startTime = intent.getLongExtra("start_time_millis", System.currentTimeMillis())

            if (duration > 0) {
                activeMachines[reservationId] = MachineTimerState(reservationId, name, type, duration, startTime)
                saveTimerState()

                val h = duration / 60
                val m = duration % 60
                val initialTime = String.format(java.util.Locale.getDefault(), "%02d:%02d:00", h, m)

                // Sadece yeni eklendiğinde ayrı olarak "başladı" bildirimi gönder (Sesli)
                if (!intent.getBooleanExtra("is_restore", false)) {
                    NotificationHelper.showReminderNotification(
                        context = this,
                        machineName = name,
                        time = initialTime,
                        type = "machine_started",
                        reservationId = reservationId
                    )
                }

                // Mevcut timer'ı durdur ve bildirimi hemen güncelle
                timerJob?.cancel()
                timerJob = null
                createNotificationChannel()
                updateAllNotifications() // Anında tüm makineleri göster
                startTicking()
            }
        }

        return START_STICKY
    }

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private fun startTicking() {
        if (timerJob?.isActive == true) return
        createNotificationChannel()
        
        timerJob = serviceScope.launch {
            while (isActive && activeMachines.isNotEmpty()) {
                val now = System.currentTimeMillis()
                
                for ((id, state) in activeMachines) {
                    val totalMillis = state.durationMinutes * 60 * 1000L
                    val elapsed = now - state.startTimeMillis
                    val remainingMillis = totalMillis - elapsed
                    
                    if (remainingMillis <= 0) {
                        // Süre bittiyse ve daha önce DB güncellenmediyse
                        if (!dbUpdatedFinishedIds.contains(id)) {
                            dbUpdatedFinishedIds.add(id)
                            // Temizle: Eski 5 dk kala vb. bildirimleri ekrandan kaldır
                            val manager = getSystemService(android.app.NotificationManager::class.java)
                            manager.cancel(id.hashCode())
                            CoroutineScope(Dispatchers.IO).launch {
                                repository.updateStatus(id, "finished")
                            }
                        }
                    }
                }

                updateAllNotifications()
                
                // Her 30 saniyede bir bildirimi güncelle (chronometer zaten geri sayımı yapıyor)
                delay(30_000L)
            }
            
            // Eğer liste boşaldıysa servisi durdur
            if (activeMachines.isEmpty()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun saveTimerState() {
        val prefs = getSharedPreferences("timer_state_v2", MODE_PRIVATE)
        val jsonArray = JSONArray()
        for (state in activeMachines.values) {
            val obj = JSONObject()
            obj.put("reservationId", state.reservationId)
            obj.put("machineName", state.machineName)
            obj.put("machineType", state.machineType)
            obj.put("durationMinutes", state.durationMinutes)
            obj.put("startTimeMillis", state.startTimeMillis)
            jsonArray.put(obj)
        }
        prefs.edit().putString("active_machines", jsonArray.toString()).apply()
    }

    private fun restoreTimerState() {
        val prefs = getSharedPreferences("timer_state_v2", MODE_PRIVATE)
        val jsonStr = prefs.getString("active_machines", null)
        if (jsonStr != null) {
            try {
                val jsonArray = JSONArray(jsonStr)
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val id = obj.getString("reservationId")
                    val name = obj.getString("machineName")
                    val type = obj.getString("machineType")
                    val duration = obj.getInt("durationMinutes")
                    val startTime = obj.getLong("startTimeMillis")
                    activeMachines[id] = MachineTimerState(id, name, type, duration, startTime)
                }
            } catch (e: Exception) {
                prefs.edit().clear().apply()
            }
        } else {
            // Migration from v1
            val oldPrefs = getSharedPreferences("timer_state", MODE_PRIVATE)
            val savedId = oldPrefs.getString("reservation_id", null)
            if (savedId != null) {
                val name = oldPrefs.getString("machine_name", "Makine") ?: "Makine"
                val type = oldPrefs.getString("machine_type", "") ?: ""
                val duration = oldPrefs.getInt("duration_minutes", 0)
                val startTime = oldPrefs.getLong("start_time_millis", 0)
                activeMachines[savedId] = MachineTimerState(savedId, name, type, duration, startTime)
                saveTimerState()
                oldPrefs.edit().clear().apply()
            }
        }
    }

    private fun stopTimerInternal(reservationId: String, skipDbUpdate: Boolean = false) {
        val state = activeMachines[reservationId]
        val isFinished = state != null && (System.currentTimeMillis() - state.startTimeMillis >= state.durationMinutes * 60 * 1000L)
        
        activeMachines.remove(reservationId)
        dbUpdatedFinishedIds.remove(reservationId)
        saveTimerState()
        
        // Bildirimi ekrandan temizle
        val manager = getSystemService(NotificationManager::class.java)
        manager.cancel(reservationId.hashCode())
        
        if (!skipDbUpdate) {
            CoroutineScope(Dispatchers.IO).launch {
                if (isFinished) {
                    repository.updateStatusAndCleanSchedule(reservationId, "completed")
                } else {
                    // Rezervasyonu DB'den çekerek tam veriyle iptal et (machineId ve date gerekli)
                    val res = repository.getReservationById(reservationId)
                    if (res != null) {
                        val bufferedEndTime = LocalTime.now().plusMinutes(5).format(DateTimeFormatter.ofPattern("HH:mm"))
                        repository.cancelReservation(res, bufferedEndTime)
                    } else {
                        // Fallback: DB'de bulunamazsa en azından durumu güncelle
                        repository.updateStatus(reservationId, "cancelled")
                    }
                }
                WorkManager.getInstance(applicationContext).cancelAllWorkByTag(reservationId)
            }
        }
        
        if (activeMachines.isEmpty()) {
            timerJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            // Eğer Foreground olarak çalışan bildirim silindiyse, yeni birini Foreground yapmamız gerek
            updateAllNotifications()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Aktif Makine Takibi",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        // Set sound to null so it doesn't beep every second during countdown updates
        channel.setSound(null, null)
        
        // Bitiş bildirimleri için sesli kanal
        val finishedChannel = NotificationChannel(
            FINISHED_CHANNEL_ID,
            "Makine Bitti Bildirimleri",
            NotificationManager.IMPORTANCE_HIGH
        )
        finishedChannel.enableVibration(true)
        finishedChannel.description = "Makine bittiğinde sesli ve titreşimli bildirim"
        
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
        manager.createNotificationChannel(finishedChannel)
    }

    private fun updateAllNotifications() {
        if (activeMachines.isEmpty()) return
        
        val now = System.currentTimeMillis()
        
        // 1. Ayrı "Boşalt" Bildirimleri (Süresi bitenler)
        val finishedMachines = activeMachines.values.filter { (it.durationMinutes * 60 * 1000L) - (now - it.startTimeMillis) <= 0 }
        
        // 2. Gruplanmış "Çalışıyor" Bildirimleri (Süresi devam edenler)
        val runningMachines = activeMachines.values.filter { (it.durationMinutes * 60 * 1000L) - (now - it.startTimeMillis) > 0 }
        
        val runningWash = runningMachines.filter { !it.machineName.contains("Kurutma", ignoreCase = true) }.sortedBy { it.startTimeMillis + (it.durationMinutes * 60 * 1000L) }
        val runningDry = runningMachines.filter { it.machineName.contains("Kurutma", ignoreCase = true) }.sortedBy { it.startTimeMillis + (it.durationMinutes * 60 * 1000L) }
        
        val manager = getSystemService(NotificationManager::class.java)
        
        if (runningWash.isNotEmpty()) {
            val washNotification = buildNotificationForGroup(runningWash, "Yıkama")
            startForeground(1001, washNotification)
            
            if (runningDry.isNotEmpty()) {
                val dryNotification = buildNotificationForGroup(runningDry, "Kurutma")
                manager.notify(1002, dryNotification)
            } else {
                manager.cancel(1002)
            }
        } else if (runningDry.isNotEmpty()) {
            val dryNotification = buildNotificationForGroup(runningDry, "Kurutma")
            startForeground(1001, dryNotification)
            manager.cancel(1002)
        } else if (finishedMachines.isNotEmpty()) {
            // Eğer çalışan makine kalmadıysa, bitenlerden birini Foreground yapmak ZORUNDAYIZ
            val firstFinished = finishedMachines.first()
            val notif = buildFinishedNotification(firstFinished)
            startForeground(1001, notif)
            manager.cancel(1002)
            
            // Diğer biten makineleri notify ile göster
            for (i in 1 until finishedMachines.size) {
                val state = finishedMachines[i]
                manager.notify(state.reservationId.hashCode(), buildFinishedNotification(state))
            }
            return
        }
        
        // Eğer çalışan makine varsa (yukarıda startForeground olduysa), bitenleri ayrıca notify et
        for (state in finishedMachines) {
            val finishedNotification = buildFinishedNotification(state)
            manager.notify(state.reservationId.hashCode(), finishedNotification)
        }
    }

    private fun buildNotificationForGroup(machines: List<MachineTimerState>, type: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val bigText = StringBuilder()
        val titleText = StringBuilder()
        val now = System.currentTimeMillis()
        
        val emoji = if (type == "Kurutma") "🌀" else "🧺"

        for ((index, state) in machines.withIndex()) {
            val totalMillis = state.durationMinutes * 60 * 1000L
            val elapsed = now - state.startTimeMillis
            val remainingMillis = totalMillis - elapsed
            
            if (index > 0) {
                titleText.append(" | ")
                bigText.append("\n\n")
            }
            
            val h = remainingMillis / 3600000
            val m = (remainingMillis % 3600000) / 60000
            val s = (remainingMillis % 60000) / 1000
            val timeString = String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
            
            titleText.append("${state.machineName}: $timeString")
            bigText.append("$emoji ${state.machineName}\nDurum: Çalışıyor")
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.yunus.camasirhane.R.drawable.ic_notification_laundry)
            .setColorized(false)
            .setColor(0xFF007FFF.toInt())
            .setDefaults(0)
            .setSound(null)
            .setOnlyAlertOnce(true)
            .setOngoing(true) // Kullanıcı sağa sola kaydırıp SİLEMEZ!
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (machines.isNotEmpty()) {
            // İlk bitecek makineyi bulup chronometer ona göre kurulur
            val earliestState = machines.minByOrNull { it.startTimeMillis + (it.durationMinutes * 60 * 1000L) }!!
            val endTimeMillis = earliestState.startTimeMillis + (earliestState.durationMinutes * 60 * 1000L)
            
            builder.setUsesChronometer(true)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                builder.setChronometerCountDown(true)
            }
            builder.setWhen(endTimeMillis)

            if (machines.size == 1) {
                val remainMs = endTimeMillis - now
                val rh = remainMs / 3600000
                val rm = (remainMs % 3600000) / 60000
                val rs = (remainMs % 60000) / 1000
                val remainStr = String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", rh, rm, rs)
                builder.setContentTitle("$emoji ${earliestState.machineName}")
                builder.setContentText("Durum: Çalışıyor")
                builder.setStyle(NotificationCompat.BigTextStyle().bigText("Durum: Çalışıyor\nMakine: ${earliestState.machineName}"))
            } else {
                builder.setContentTitle("$type Takibi (${machines.size} Makine)")
                
                val textBuilder = java.lang.StringBuilder()
                for ((i, s) in machines.withIndex()) {
                    if (i > 0) textBuilder.append("\n")
                    textBuilder.append("$emoji ${s.machineName} - Çalışıyor")
                }
                builder.setContentText("Çoklu Takip (Geri sayım ilk biteceğe göredir)")
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(textBuilder.toString()))
            }
        }
        
        for (state in machines) {
            val stopIntent = Intent(this, LaundryTimerService::class.java).apply {
                action = STOP_ACTION
                putExtra("reservation_id", state.reservationId)
            }
            val stopPendingIntent = PendingIntent.getService(
                this, 
                state.reservationId.hashCode(),
                stopIntent, 
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "${state.machineName} Durdur", stopPendingIntent)
        }

        return builder.build()
    }

    private fun buildFinishedNotification(state: MachineTimerState): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val isDrying = state.machineName.contains("Kurutma", ignoreCase = true)
        val emoji = if (isDrying) "🌀" else "🧺"
        
        val stopIntent = Intent(this, LaundryTimerService::class.java).apply {
            action = STOP_ACTION
            putExtra("reservation_id", state.reservationId)
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 
            state.reservationId.hashCode(),
            stopIntent, 
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, FINISHED_CHANNEL_ID)
            .setSmallIcon(com.yunus.camasirhane.R.drawable.ic_notification_laundry)
            .setColorized(false)
            .setColor(0xFF007FFF.toInt())
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setOnlyAlertOnce(false) // Her seferinde ses çalsın!
            .setOngoing(true) // Boşaltılana kadar silinemez!
            .setContentIntent(pendingIntent)
            .setContentTitle("✅ ${state.machineName} Bitti!")
            .setContentText("Makineniz durdu! Lütfen çamaşırlarınızı boşaltmayı unutmayın.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Makineniz durdu! Lütfen çamaşırlarınızı boşaltmayı unutmayın."))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Boşalttım ✓", stopPendingIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        timerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
