package com.yunus.camasirhane.feature.home

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.notification.LaundryTimerService
import com.yunus.camasirhane.notification.ReminderWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class HomeUiState(
    val machines: List<Machine> = emptyList(),
    val todayReservations: List<Reservation> = emptyList(),
    val userName: String = "",
    val roomNumber: String = "",
    val phoneNumber: String = "",
    val isAdmin: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val maxAvailableMinutes: Int? = null,
    val machineSchedule: List<Reservation> = emptyList(),
    val isScheduleLoading: Boolean = false
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LaundryApp).repository
    private val today: String
        get() = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    private val _uiState = MutableStateFlow(HomeUiState(machines = Machine.ALL_MACHINES))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadUserData()
        loadMachines()
        loadReservations()
        // Sadece 7 günden eski randevuları temizleyen otomat aktif kalsın
        viewModelScope.launch { repository.cleanupOldReservations() }

        // Periyodik otomat: 60 saniyede bir kontrol et
        viewModelScope.launch {
            while (true) {
                // Unutkan öğrenci: 15 dk'dır boşaltılmamış makineleri otomatik completed yap
                repository.autoCompleteStaleFinished()
                // No-show: randevu saati geçmiş ama başlatılmamış randevuları iptal et
                repository.autoCancelNoShowReservations()
                kotlinx.coroutines.delay(60_000L) // 60 saniyede bir
            }
        }
    }

    private fun loadUserData() {
        val prefs = getApplication<Application>().getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        val userName = prefs.getString("user_name", "Kullanıcı") ?: "Kullanıcı"
        val roomNumber = prefs.getString("room_number", "") ?: ""
        val phoneNumber = prefs.getString("phone_number", "") ?: ""
        val role = prefs.getString("user_role", "student") ?: "student"

        _uiState.update { it.copy(
            userName = userName, 
            roomNumber = roomNumber, 
            phoneNumber = phoneNumber,
            isAdmin = (role == "admin")
        ) }
    }

    private fun loadMachines() {
        viewModelScope.launch {
            val machines = repository.getMachines()
            _uiState.update { it.copy(machines = machines) }
        }
    }

    private var reservationsJob: kotlinx.coroutines.Job? = null

    private fun loadReservations() {
        reservationsJob?.cancel()
        reservationsJob = repository.getReservationsByDate(today).onEach { reservations ->
            _uiState.update { it.copy(todayReservations = reservations, isLoading = false) }
        }.launchIn(viewModelScope)
    }

    fun refreshData() {
        _uiState.update { it.copy(isRefreshing = true) }
        loadUserData()
        loadMachines()
        
        // Eski listener'ı iptal edip yenisini başlat (sızıntı önleyici)
        reservationsJob?.cancel()
        reservationsJob = repository.getReservationsByDate(today).onEach { reservations ->
            _uiState.update { it.copy(todayReservations = reservations, isLoading = false, isRefreshing = false) }
        }.launchIn(viewModelScope)
    }

    /**
     * Bir makine için anlık kullanımda en fazla kaç dakika kullanılabileceğini hesaplar.
     * Başkasının randevusuna çakışmayı engeller.
     */
    fun getMaxAvailableMinutes(machineId: Int): Int {
        val nowTime = LocalTime.now()
        val nextReservationStart = _uiState.value.todayReservations
            .filter { res ->
                res.machineId == machineId &&
                res.userName != _uiState.value.userName &&
                res.status == "active" &&
                !res.immediate &&
                kotlin.runCatching {
                    LocalTime.parse(res.startTime).isAfter(nowTime)
                }.getOrDefault(false)
            }
            .mapNotNull { kotlin.runCatching { LocalTime.parse(it.startTime) }.getOrNull() }
            .minOrNull()

        return if (nextReservationStart != null) {
            val available = java.time.temporal.ChronoUnit.MINUTES.between(nowTime, nextReservationStart).toInt()
            // 5 dakikalık tampon (buffer) süreyi düşerek maksimum seçilebilir süreyi bul
            (available - 5).coerceAtLeast(0)
        } else {
            Int.MAX_VALUE // Sınırsız
        }
    }

    fun startImmediateUsage(machineId: Int, durationMinutes: Int) {
        viewModelScope.launch {
            try {
                val machine = Machine.getById(machineId)
                if (machine == null) {
                    _uiState.update { it.copy(error = "Makine bulunamadı (ID: $machineId)") }
                    return@launch
                }
                val now = System.currentTimeMillis()

                // Başkasının randevusuna çakışma kontrolü
                val maxMinutes = getMaxAvailableMinutes(machineId)
                if (durationMinutes > maxMinutes && maxMinutes < Int.MAX_VALUE) {
                    _uiState.update { it.copy(
                        error = "Bu makinede $maxMinutes dakika sonra başka birinin randevusu var. Lütfen en fazla $maxMinutes dakika seçin."
                    ) }
                    return@launch
                }

                // Aynı gün, aynı makine için kullanıcının aktif randevuları varsa "önceden başlatıldı" olarak işaretle
                val myReservations = _uiState.value.todayReservations.filter { res ->
                    res.machineId == machineId &&
                    res.userName == _uiState.value.userName &&
                    res.status == "active" &&
                    !res.immediate
                }
                for (res in myReservations) {
                    repository.updateStatus(res.id, "early_started")
                    com.yunus.camasirhane.notification.NotificationHelper.cancelAlarms(getApplication(), res.id)
                }

                // Tampon Süre (5 Dakika Payı)
                val bufferedEndMinutes = durationMinutes.toLong() + 5L

                val reservation = Reservation(
                    userName = _uiState.value.userName,
                    roomNumber = _uiState.value.roomNumber,
                    phoneNumber = _uiState.value.phoneNumber,
                    machineId = machineId,
                    date = today,
                    startTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
                    endTime = LocalTime.now().plusMinutes(bufferedEndMinutes).format(DateTimeFormatter.ofPattern("HH:mm")),
                    immediate = true,
                    startTimeMillis = now,
                    durationMinutes = durationMinutes
                )

                val result = repository.createReservation(reservation)
                val reservationId = result.getOrNull()

                if (reservationId != null) {
                    val context = getApplication<Application>()
                    val intent = Intent(context, LaundryTimerService::class.java).apply {
                        putExtra("machine_name", machine.name)
                        putExtra("duration_minutes", durationMinutes)
                        putExtra("start_time_millis", now)
                        putExtra("reservation_id", reservationId)
                        putExtra("machine_type", machine.type.name)
                    }
                    context.startForegroundService(intent)

                    scheduleEndReminders(machine.name, durationMinutes, reservationId, now)
                } else {
                    _uiState.update { it.copy(error = result.exceptionOrNull()?.message ?: "Makine başlatılamadı") }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.update { it.copy(error = "Hata: ${e.message}") }
            }
        }
    }

    fun stopUsage(reservationId: String) {
        viewModelScope.launch {
            // Cancel alarm reminders immediately
            com.yunus.camasirhane.notification.NotificationHelper.cancelAlarms(getApplication(), reservationId)

            // DB güncelleme işlemini ViewModel içinde yap (garantili olması için)
            val res = repository.getReservationById(reservationId)
            if (res != null) {
                val now = System.currentTimeMillis()
                val isFinished = (now - res.startTimeMillis >= res.durationMinutes * 60 * 1000L)
                if (isFinished) {
                    repository.updateStatusAndCleanSchedule(reservationId, "completed")
                } else {
                    val bufferedEndTime = LocalTime.now().plusMinutes(5).format(DateTimeFormatter.ofPattern("HH:mm"))
                    repository.cancelReservation(res, bufferedEndTime)
                }
            } else {
                repository.updateStatus(reservationId, "cancelled")
            }

            // Servise sadece bildirimleri ve yerel sayacı durdurmasını söyle
            val context = getApplication<Application>()
            val intent = Intent(context, LaundryTimerService::class.java).apply {
                action = LaundryTimerService.STOP_ACTION
                putExtra("reservation_id", reservationId)
                putExtra("skip_db_update", true)
            }
            context.startService(intent)
        }
    }

    private var scheduleJob: kotlinx.coroutines.Job? = null

    fun loadMachineSchedule(machineId: Int) {
        _uiState.update { it.copy(isScheduleLoading = true, machineSchedule = emptyList()) }
        
        scheduleJob?.cancel()
        scheduleJob = viewModelScope.launch {
            try {
                val list = repository.getUpcomingMachineReservations(machineId)
                _uiState.update { it.copy(machineSchedule = list, isScheduleLoading = false) }
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.update { it.copy(isScheduleLoading = false) }
            }
        }
    }

    fun clearMachineSchedule() {
        scheduleJob?.cancel()
        _uiState.update { it.copy(machineSchedule = emptyList(), isScheduleLoading = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun startReservationUsage(reservation: Reservation) {
        viewModelScope.launch {
            val machine = Machine.getById(reservation.machineId) ?: return@launch
            val now = System.currentTimeMillis()

            val st = LocalTime.parse(reservation.startTime)
            val et = LocalTime.parse(reservation.endTime)
            val duration = java.time.temporal.ChronoUnit.MINUTES.between(st, et).toInt()

            // Gerçek başlatma ve bitiş saatlerini hesapla (tampon durdurulunca eklenecek)
            val actualStartTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            val actualEndTime = LocalTime.now().plusMinutes(duration.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))

            // Randevuyu immediate usage'a dönüştür — saatleri gerçek kullanım saatlerine güncelle
            val updates = mapOf(
                "isImmediate" to true,
                "startTimeMillis" to now,
                "durationMinutes" to duration,
                "startTime" to actualStartTime,
                "endTime" to actualEndTime,
                "status" to "active",
                "updatedAtMillis" to now
            )
            repository.updateReservation(reservation.id, updates)

            // Kalan hatırlatmaları iptal et
            com.yunus.camasirhane.notification.NotificationHelper.cancelAlarms(getApplication(), reservation.id)

            // Timer servisini başlat
            val context = getApplication<Application>()
            val intent = Intent(context, LaundryTimerService::class.java).apply {
                putExtra("machine_name", machine.name)
                putExtra("duration_minutes", duration)
                putExtra("start_time_millis", now)
                putExtra("reservation_id", reservation.id)
                putExtra("machine_type", machine.type.name)
            }
            context.startForegroundService(intent)
            
            scheduleEndReminders(machine.name, duration, reservation.id, now)
        }
    }

    private fun scheduleEndReminders(machineName: String, durationMinutes: Int, reservationId: String, startTimeMillis: Long) {
        if (durationMinutes <= 3) return

        val reminders = mutableListOf<Pair<Long, String>>() // (kalan dakika, type) — pozitif=bitiş öncesi, negatif=bitiş sonrası
        
        if (durationMinutes > 3) {
            reminders.add(3L to "machine_end_3")
        }
        if (durationMinutes > 5) {
            reminders.add(5L to "machine_end_5")
        }
        if (durationMinutes > 15) {
            reminders.add(15L to "machine_end_15")
        }

        // Bitiş sonrası boşaltma hatırlatması (foreground servis zaten bitiş anında bildirim gösteriyor)
        reminders.add(-3L to "machine_empty_remind") // 3 dk sonra tekrar hatırlat

        var index = 0
        val context = getApplication<Application>()
        for ((minsBefore, type) in reminders) {
            val endMillis = startTimeMillis + (durationMinutes * 60 * 1000L)
            val triggerMillis = endMillis - (minsBefore * 60 * 1000L)
            
            if (triggerMillis > System.currentTimeMillis()) {
                com.yunus.camasirhane.notification.NotificationHelper.scheduleAlarm(
                    context = context,
                    timeInMillis = triggerMillis,
                    machineName = machineName,
                    time = "00:00",
                    type = type,
                    reservationId = reservationId,
                    requestCode = reservationId.hashCode() + index + 100 // Conflict önlemek için +100
                )
            }
            index++
        }
    }


    fun logout() {
        // Sign out from Firebase Auth
        FirebaseAuth.getInstance().signOut()
        // Clear local preferences
        val prefs = getApplication<Application>().getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        // Cancel all services
        val serviceIntent = android.content.Intent(getApplication(), com.yunus.camasirhane.notification.LaundryTimerService::class.java)
        getApplication<Application>().stopService(serviceIntent)
    }
}
