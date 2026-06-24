package com.yunus.camasirhane.feature.reservation

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.notification.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class ReservationViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LaundryApp).repository

    private val _bookedSlots = MutableStateFlow<List<String>>(emptyList())
    val bookedSlots: StateFlow<List<String>> = _bookedSlots

    private val _bookedReservations = MutableStateFlow<List<Reservation>>(emptyList())
    val bookedReservations: StateFlow<List<Reservation>> = _bookedReservations

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _isSuccess = MutableStateFlow(false)
    val isSuccess: StateFlow<Boolean> = _isSuccess

    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating

    private var bookedSlotsJob: kotlinx.coroutines.Job? = null

    // Real-time listening for booked slots
    fun loadBookedSlots(machineId: Int, date: String) {
        // Önceki listener'ı iptal et (sızıntı önleyici)
        bookedSlotsJob?.cancel()
        bookedSlotsJob = repository.getBookedSlotsFlow(machineId, date).onEach { reservations ->
            _bookedReservations.value = reservations
            _bookedSlots.value = reservations.map { it.startTime }
        }.launchIn(viewModelScope)
    }

    fun createReservation(machineId: Int, date: String, startTime: String, endTime: String) {
        if (_isCreating.value) return // Çift tıklama engeli
        _isCreating.value = true

        val prefs = getApplication<Application>().getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        val userName = prefs.getString("user_name", "") ?: ""
        val roomNumber = prefs.getString("room_number", "") ?: ""
        val phoneNumber = prefs.getString("phone_number", "") ?: ""

        viewModelScope.launch {
            val reservation = Reservation(
                userName = userName,
                roomNumber = roomNumber,
                phoneNumber = phoneNumber,
                machineId = machineId,
                date = date,
                startTime = startTime,
                endTime = endTime
            )
            val result = repository.createReservation(reservation)
            result.fold(
                onSuccess = { resId ->
                    _message.value = "Randevu başarıyla oluşturuldu!"
                    _isSuccess.value = true
                    scheduleReminder(machineId, date, startTime, endTime, resId)
                },
                onFailure = {
                    _message.value = it.message ?: "Bir hata oluştu"
                    _isCreating.value = false // Hata durumunda tekrar basılabilsin
                }
            )
        }
    }

    data class FoundSlot(val machine: Machine, val date: String, val startTime: String, val endTime: String)

    private val _foundSlot = MutableStateFlow<FoundSlot?>(null)
    val foundSlot: StateFlow<FoundSlot?> = _foundSlot

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    fun clearFoundSlot() {
        _foundSlot.value = null
    }

    fun findEarliestAvailableSlot(machineType: com.yunus.camasirhane.data.model.MachineType, durationMinutes: Int) {
        viewModelScope.launch {
            _isSearching.value = true
            _message.value = null
            _foundSlot.value = null
            try {
                val machines = Machine.ALL_MACHINES.filter { it.type == machineType }
                val now = LocalTime.now()
                var found: FoundSlot? = null

                for (dayOffset in 0..6) {
                    val searchDate = LocalDate.now().plusDays(dayOffset.toLong())
                    val dateStr = searchDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
                    val reservations = repository.getActiveReservationsByDate(dateStr)
                    
                    // Her makine için boşluk ara
                    for (machine in machines) {
                        val machineReservations = reservations.filter { it.machineId == machine.id }
                        
                        var startMinutes = if (dayOffset == 0) {
                            val nextSlot = ((now.minute / 10) + 1) * 10
                            maxOf(now.hour * 60 + nextSlot, 8 * 60) // En erken 08:00
                        } else 8 * 60 // Sonraki günler için 08:00'dan başla
                        
                        val endMinutes = 24 * 60 - durationMinutes
                        
                        while (startMinutes <= endMinutes) {
                            val hour = (startMinutes / 60) % 24
                            val minute = startMinutes % 60
                            val testStartStr = String.format("%02d:%02d", hour, minute)
                            
                            val testEndMinutes = startMinutes + durationMinutes
                            val endHour = (testEndMinutes / 60) % 24
                            val endMinute = testEndMinutes % 60
                            val testEndStr = String.format("%02d:%02d", endHour, endMinute)
                            
                            val isConflict = machineReservations.any { res ->
                                timesOverlap(res.startTime, res.endTime, testStartStr, testEndStr)
                            }
                            
                            if (!isConflict) {
                                found = FoundSlot(machine, dateStr, testStartStr, testEndStr)
                                break
                            }
                            startMinutes += 10
                        }
                        if (found != null) break
                    }
                    if (found != null) break
                }
                
                if (found != null) {
                    _foundSlot.value = found
                } else {
                    _message.value = "Uygun randevu bulunamadı!"
                }
            } catch (e: Exception) {
                _message.value = "Arama sırasında bir hata oluştu"
            } finally {
                _isSearching.value = false
            }
        }
    }

    private fun timesOverlap(
        existStart: String, existEnd: String,
        newStart: String, newEnd: String
    ): Boolean {
        return try {
            val es = LocalTime.parse(existStart)
            val ee = LocalTime.parse(existEnd)
            val ns = LocalTime.parse(newStart)
            val ne = LocalTime.parse(newEnd)

            fun toMinutes(t: LocalTime) = t.hour * 60 + t.minute

            val esMin = toMinutes(es)
            var eeMin = toMinutes(ee)
            val nsMin = toMinutes(ns)
            var neMin = toMinutes(ne)

            if (eeMin <= esMin) eeMin += 24 * 60
            if (neMin <= nsMin) neMin += 24 * 60

            nsMin < eeMin && esMin < neMin
        } catch (e: Exception) {
            existStart == newStart
        }
    }

    // Check if a specific slot is booked (considering overlap with both reservations AND immediate usage)
    fun isSlotBooked(startTime: String, endTime: String): Boolean {
        return _bookedReservations.value.any { res ->
            try {
                val es = LocalTime.parse(res.startTime)
                val ee = LocalTime.parse(res.endTime)
                val ns = LocalTime.parse(startTime)
                val ne = LocalTime.parse(endTime)
                // Slot ile mevcut rezervasyon çakışıyor mu?
                ns.isBefore(ee) && es.isBefore(ne)
            } catch (e: Exception) {
                res.startTime == startTime
            }
        }
    }

    // Check if a slot is in the past (for today's date filtering)
    // Slot'un bitiş zamanı şu anki zamandan önce ise geçmiş sayılır
    fun isSlotPast(date: String, endTime: String): Boolean {
        return try {
            val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            if (date != today) return false
            val slotEnd = LocalTime.parse(endTime)
            slotEnd.isBefore(LocalTime.now()) || slotEnd == LocalTime.now()
        } catch (e: Exception) {
            false
        }
    }

    private fun scheduleReminder(machineId: Int, date: String, startTime: String, endTime: String, reservationId: String) {
        try {
            val machineName = Machine.getById(machineId)?.name ?: "Makine"
            val reservationDate = LocalDate.parse(date, DateTimeFormatter.ISO_LOCAL_DATE)
            val reservationTime = LocalTime.parse(startTime)
            
            // Eğer endTime 00:00 ise bu gece yarısı demektir, sonraki güne sarkabilir, ancak basitçe bugünün 23:59'u gibi düşünebiliriz
            val reservationEndTime = if (endTime == "00:00") LocalTime.of(23, 59, 59) else LocalTime.parse(endTime)
            
            val now = LocalDate.now().atTime(LocalTime.now())
            // 15, 5 ve 3 dakika kala bildirimler
            val reminders = listOf(
                15L to "reservation_15",
                5L to "reservation_5",
                3L to "reservation_3"
            )

            var index = 0
            for ((minutesBefore, type) in reminders) {
                val reminderTime = reservationDate.atTime(reservationTime).minusMinutes(minutesBefore)
                val delay = ChronoUnit.MILLIS.between(now, reminderTime)
                if (delay > 0) {
                    val triggerTimeMillis = System.currentTimeMillis() + delay
                    NotificationHelper.scheduleAlarm(
                        context = getApplication(),
                        timeInMillis = triggerTimeMillis,
                        machineName = machineName,
                        time = startTime,
                        type = type,
                        reservationId = reservationId,
                        requestCode = reservationId.hashCode() + index
                    )
                }
                index++
            }
            
            // Randevu başlangıç saatinden 3 dakika sonra iptal bildirimini ayarla (kullanıcı makineyi başlatmazsa iptal olacak)
            val cancelReminderTime = reservationDate.atTime(reservationTime).plusMinutes(3)
            val delayCancel = ChronoUnit.MILLIS.between(now, cancelReminderTime)
            if (delayCancel > 0) {
                val triggerTimeMillisCancel = System.currentTimeMillis() + delayCancel
                NotificationHelper.scheduleAlarm(
                    context = getApplication(),
                    timeInMillis = triggerTimeMillisCancel,
                    machineName = machineName,
                    time = startTime,
                    type = "reservation_auto_cancel",
                    reservationId = reservationId,
                    requestCode = reservationId.hashCode() + 999
                )
            }
            
        } catch (e: Exception) {
            // Reminder scheduling failed silently
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
