package com.yunus.camasirhane.feature.reservation

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MyReservationsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LaundryApp).repository
    private val prefs = application.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
    private val phoneNumber = prefs.getString("phone_number", "") ?: ""

    private val allReservations = repository.getActiveReservations(phoneNumber)
        .combine(repository.getPastReservations(phoneNumber)) { active, past ->
            (active + past).distinctBy { it.id }
        }

    // Not: autoCompleteStaleFinished ve autoCancelNoShowReservations
    // otomatları HomeViewModel'de çalışıyor, burada tekrarlamaya gerek yok.

    val upcomingReservations: Flow<List<Reservation>> = allReservations.map { list ->
        val today = LocalDate.now()
        val now = LocalTime.now()
        list.filter { res ->
            try {
                val resDate = LocalDate.parse(res.date, DateTimeFormatter.ISO_LOCAL_DATE)
                val resEndTime = LocalTime.parse(res.endTime)
                !res.immediate && res.status == "active" && (resDate.isAfter(today) || (resDate == today && now.isBefore(resEndTime)))
            } catch (e: Exception) {
                !res.immediate && res.status == "active"
            }
        }.sortedWith(compareBy({ it.date }, { it.startTime }))
    }

    val usedReservations: Flow<List<Reservation>> = allReservations.map { list ->
        list.filter { res ->
            res.immediate && (res.status == "active" || res.status == "finished")
        }.sortedByDescending { it.startTimeMillis }
    }

    val pastReservations: Flow<List<Reservation>> = allReservations.map { list ->
        val today = LocalDate.now()
        val now = LocalTime.now()
        list.filter { res ->
            try {
                val resDate = LocalDate.parse(res.date, DateTimeFormatter.ISO_LOCAL_DATE)
                val resEndTime = LocalTime.parse(res.endTime)
                val isTemporallyPast = resDate.isBefore(today) || (resDate == today && now.isAfter(resEndTime))
                
                res.status == "completed" || res.status == "cancelled" || res.status == "not_attended" || res.status == "early_started" || (!res.immediate && res.status == "active" && isTemporallyPast)
            } catch (e: Exception) {
                res.status == "completed" || res.status == "cancelled" || res.status == "not_attended" || res.status == "early_started"
            }
        }.sortedByDescending { if (it.updatedAtMillis > 0) it.updatedAtMillis else it.startTimeMillis }
    }

    private val _cancelMessage = MutableStateFlow<String?>(null)
    val cancelMessage: StateFlow<String?> = _cancelMessage

    fun cancelReservation(reservation: Reservation, customMessage: String? = null) {
        viewModelScope.launch {
            if (reservation.status == "finished") {
                repository.updateStatusAndCleanSchedule(reservation.id, "completed")
                _cancelMessage.value = customMessage ?: "Makine boşaltıldı"
            } else {
                val bufferedEndTime = java.time.LocalTime.now().plusMinutes(5).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                repository.cancelReservation(reservation, bufferedEndTime)
                _cancelMessage.value = customMessage ?: if (reservation.immediate) "Makine durduruldu" else "Randevu iptal edildi"
            }
            
            // Eğer çalışan bir makineyi durduruyorsak, servise (bildirim ve sayaca) de haber ver
            if (reservation.immediate || reservation.status == "active" || reservation.status == "finished") {
                val context = getApplication<Application>()
                val intent = Intent(context, com.yunus.camasirhane.notification.LaundryTimerService::class.java).apply {
                    action = com.yunus.camasirhane.notification.LaundryTimerService.STOP_ACTION
                    putExtra("reservation_id", reservation.id)
                    putExtra("skip_db_update", true)
                }
                try {
                    context.startService(intent)
                } catch (e: Exception) {
                    // Ignored
                }
            }
        }
    }

    fun notAttendedReservation(reservation: Reservation) {
        viewModelScope.launch {
            repository.updateStatusAndCleanSchedule(reservation.id, "cancelled")
            _cancelMessage.value = "Randevu iptal edildi (Gidemeyeceğim)"
            com.yunus.camasirhane.notification.NotificationHelper.cancelAlarms(getApplication(), reservation.id)
        }
    }

    fun attendReservation(reservation: Reservation) {
        viewModelScope.launch {
            // Sadece onay ver, makineyi başlatma.
            // Makine ana sayfadaki BAŞLAT butonu veya bildirimden başlatılacak.
            _cancelMessage.value = "Randevuya gideceğiniz onaylandı ✓"
        }
    }

    fun clearMessage() {
        _cancelMessage.value = null
    }
}
