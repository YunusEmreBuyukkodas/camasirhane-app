package com.yunus.camasirhane.data.model

import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

@IgnoreExtraProperties
data class Reservation(
    var id: String = "",
    val userName: String = "",
    val roomNumber: String = "",
    val phoneNumber: String = "",
    val machineId: Int = 0,
    val date: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val status: String = "active",
    @get:PropertyName("isImmediate") @set:PropertyName("isImmediate")
    var immediate: Boolean = false,
    val startTimeMillis: Long = 0,
    val durationMinutes: Int = 0,
    val updatedAtMillis: Long = 0
) {
    companion object {
        // Hours available for reservation (08:00 - 23:50)
        val HOURS: List<Int> = (8..23).toList()

        // Get the 10-minute slots within a specific hour
        fun getSlotsForHour(hour: Int): List<Pair<String, String>> {
            val slots = mutableListOf<Pair<String, String>>()
            for (minute in listOf(0, 10, 20, 30, 40, 50)) {
                val start = String.format(java.util.Locale.US, "%02d:%02d", hour, minute)
                val endMinute = minute + 10
                val endHour = if (endMinute >= 60) hour + 1 else hour
                val endMin = if (endMinute >= 60) 0 else endMinute
                val end = String.format(java.util.Locale.US, "%02d:%02d", endHour % 24, endMin)
                slots.add(start to end)
            }
            return slots
        }

        // Legacy flat list (kept for backward compatibility)
        val TIME_SLOTS: List<Pair<String, String>> = HOURS.flatMap { getSlotsForHour(it) }
    }
}
