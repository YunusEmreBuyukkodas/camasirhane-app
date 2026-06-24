package com.yunus.camasirhane.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.data.model.User
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

class ReservationRepository {
    private val db = FirebaseFirestore.getInstance()
    private val collection = db.collection("reservations")
    private val usersCollection = db.collection("users")
    private val machinesCollection = db.collection("machines")

    // ═══════════════════════════════════════
    // ⚙️ Machine Management
    // ═══════════════════════════════════════

    suspend fun getMachines(): List<Machine> {
        return try {
            val snapshot = machinesCollection.get().await()
            if (snapshot.isEmpty) {
                // If Firestore is empty, initialize with hardcoded list and return it
                initializeMachines()
                Machine.ALL_MACHINES
            } else {
                snapshot.toObjects(Machine::class.java).sortedBy { it.id }
            }
        } catch (e: Exception) {
            Machine.ALL_MACHINES // Fallback to hardcoded list on error
        }
    }

    suspend fun initializeMachines() {
        try {
            val snapshot = machinesCollection.get().await()
            if (snapshot.isEmpty) {
                for (machine in Machine.ALL_MACHINES) {
                    machinesCollection.document(machine.id.toString()).set(machine).await()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ═══════════════════════════════════════
    // 📅 Reservation Management
    // ═══════════════════════════════════════

    suspend fun createReservation(reservation: Reservation): Result<String> {
        return try {
            val docRef = collection.document()
            val newReservation = reservation.copy(id = docRef.id)
            
            // 🔒 Firestore Transaction Katmanı: Yarış Durumu (Race Condition) Önleyici
            // Aynı saniyede gelen istekleri sıraya sokmak için makine+tarih bazlı bir zamanlama belgesi kullanıyoruz.
            val scheduleRef = db.collection("machine_schedules")
                .document("${reservation.machineId}_${reservation.date}")

            val resultId = db.runTransaction { transaction ->
                // 1. İlgili gün ve makine için kilit/zamanlama belgesini oku
                val scheduleSnapshot = transaction.get(scheduleRef)
                
                val bookedSlots = if (scheduleSnapshot.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    scheduleSnapshot.get("slots") as? List<Map<String, String>> ?: emptyList()
                } else {
                    emptyList()
                }

                // 2. Eski/iptal edilmiş slot'ları temizle: sadece hala aktif olan rezervasyonların slot'larını tut
                val validSlots = bookedSlots.filter { slot ->
                    val slotId = slot["id"] ?: return@filter false
                    val resDoc = transaction.get(collection.document(slotId))
                    resDoc.exists() && resDoc.getString("status") == "active"
                }

                // 3. Çakışma Kontrolü (sadece geçerli slot'lar üzerinde)
                val hasConflict = validSlots.any { slot ->
                    val existStart = slot["startTime"] ?: ""
                    val existEnd = slot["endTime"] ?: ""
                    timesOverlap(existStart, existEnd, reservation.startTime, reservation.endTime)
                }

                if (hasConflict) {
                    throw com.google.firebase.firestore.FirebaseFirestoreException(
                        "Bu zaman dilimi az önce başka biri tarafından alındı!",
                        com.google.firebase.firestore.FirebaseFirestoreException.Code.ABORTED
                    )
                }

                // 4. Çakışma yoksa yeni zaman dilimini listeye ekle (temizlenmiş liste + yeni slot)
                val newSlot = mapOf(
                    "id" to newReservation.id,
                    "startTime" to newReservation.startTime,
                    "endTime" to newReservation.endTime
                )
                val updatedSlots = validSlots + newSlot
                
                // 4. Zamanlama belgesini güncelle
                transaction.set(scheduleRef, mapOf("slots" to updatedSlots))

                // 5. Asıl rezervasyon belgesini oluştur
                val dataWithTimestamp = mapOf(
                    "id" to newReservation.id,
                    "userName" to newReservation.userName,
                    "roomNumber" to newReservation.roomNumber,
                    "phoneNumber" to newReservation.phoneNumber,
                    "machineId" to newReservation.machineId,
                    "date" to newReservation.date,
                    "startTime" to newReservation.startTime,
                    "endTime" to newReservation.endTime,
                    "status" to newReservation.status,
                    "isImmediate" to newReservation.immediate,
                    "startTimeMillis" to newReservation.startTimeMillis,
                    "durationMinutes" to newReservation.durationMinutes,
                    "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                transaction.set(docRef, dataWithTimestamp)
                
                newReservation.id
            }.await()

            Result.success(resultId)
        } catch (e: Exception) {
            // Transaction iptal edildiyse özel mesajımızı göster, yoksa genel hatayı
            val message = if (e is com.google.firebase.firestore.FirebaseFirestoreException && e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.ABORTED) {
                e.message ?: "Bu zaman dilimi başka bir randevuyla çakışıyor!"
            } else {
                e.message ?: "Bilinmeyen bir hata oluştu"
            }
            Result.failure(Exception(message))
        }
    }


    private fun timesOverlap(
        existStart: String, existEnd: String,
        newStart: String, newEnd: String
    ): Boolean {
        return try {
            val es = java.time.LocalTime.parse(existStart)
            val ee = java.time.LocalTime.parse(existEnd)
            val ns = java.time.LocalTime.parse(newStart)
            val ne = java.time.LocalTime.parse(newEnd)

            // Convert to minutes since midnight for easier overlap calculation
            fun toMinutes(t: java.time.LocalTime) = t.hour * 60 + t.minute

            val esMin = toMinutes(es)
            var eeMin = toMinutes(ee)
            val nsMin = toMinutes(ns)
            var neMin = toMinutes(ne)

            // Handle midnight crossing by extending end times past 24:00
            if (eeMin <= esMin) eeMin += 24 * 60
            if (neMin <= nsMin) neMin += 24 * 60

            // Two intervals overlap if one starts before the other ends
            nsMin < eeMin && esMin < neMin
        } catch (e: Exception) {
            existStart == newStart // Fallback: exact match
        }
    }

    suspend fun cancelReservation(reservation: Reservation, actualEndTime: String? = null) {
        try {
            val scheduleRef = db.collection("machine_schedules")
                .document("${reservation.machineId}_${reservation.date}")
            val reservationRef = collection.document(reservation.id)

            db.runTransaction { transaction ->
                // READ OPERATION MUST COME BEFORE WRITE OPERATIONS
                val scheduleSnapshot = transaction.get(scheduleRef)
                
                // 1. Rezervasyon durumunu iptal edildi olarak güncelle
                val updates = mutableMapOf<String, Any>(
                    "status" to "cancelled",
                    "updatedAtMillis" to System.currentTimeMillis()
                )
                actualEndTime?.let { updates["endTime"] = it }
                transaction.update(reservationRef, updates)

                // 2. Zamanlama belgesinden (kilit listesinden) bu randevuyu çıkar
                // Böylece başkaları bu saati hemen geri alabilir
                if (scheduleSnapshot.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val slots = scheduleSnapshot.get("slots") as? List<Map<String, String>> ?: emptyList()
                    val updatedSlots = slots.filter { it["id"] != reservation.id }
                    transaction.update(scheduleRef, "slots", updatedSlots)
                }
            }.await()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * machine_schedules koleksiyonundaki kilit slotunu temizler.
     * Bir rezervasyon tamamlandığında, iptal edildiğinde veya no-show olduğunda çağrılır.
     */
    private suspend fun removeScheduleSlot(machineId: Int, date: String, reservationId: String) {
        if (machineId <= 0 || date.isBlank()) return
        try {
            val scheduleRef = db.collection("machine_schedules")
                .document("${machineId}_${date}")
            val snapshot = scheduleRef.get().await()
            if (snapshot.exists()) {
                @Suppress("UNCHECKED_CAST")
                val slots = snapshot.get("slots") as? List<Map<String, String>> ?: emptyList()
                val updatedSlots = slots.filter { it["id"] != reservationId }
                scheduleRef.update("slots", updatedSlots).await()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Durumu günceller VE machine_schedules kilidini temizler.
     * Terminal durumlar (completed, not_attended, cancelled) için kullanılmalıdır.
     */
    suspend fun updateStatusAndCleanSchedule(reservationId: String, newStatus: String) {
        try {
            val doc = collection.document(reservationId).get().await()
            if (!doc.exists()) return
            val machineId = doc.getLong("machineId")?.toInt() ?: 0
            val date = doc.getString("date") ?: ""

            collection.document(reservationId).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAtMillis" to System.currentTimeMillis()
                )
            ).await()

            removeScheduleSlot(machineId, date, reservationId)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updateStatus(reservationId: String, newStatus: String) {
        try {
            val updates = mapOf(
                "status" to newStatus,
                "updatedAtMillis" to System.currentTimeMillis()
            )
            collection.document(reservationId).update(updates).await()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun updateReservation(reservationId: String, updates: Map<String, Any>) {
        try {
            collection.document(reservationId).update(updates).await()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun getReservationById(reservationId: String): Reservation? {
        return try {
            collection.document(reservationId).get().await().toObject(Reservation::class.java)
        } catch (e: Exception) {
            null
        }
    }

    // Real-time booked slots (SnapshotListener for live sync)
    fun getBookedSlotsFlow(machineId: Int, date: String): Flow<List<Reservation>> = callbackFlow {
        val listener = collection
            .whereEqualTo("machineId", machineId)
            .whereEqualTo("date", date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val filtered = snapshot.toObjects(Reservation::class.java)
                        .filter { it.status == "active" || it.status == "finished" }
                    trySend(filtered)
                }
            }
        awaitClose { listener.remove() }
    }

    // Legacy one-shot fetch (kept for backward compatibility)
    suspend fun getBookedSlots(machineId: Int, date: String): List<Reservation> {
        return try {
            collection
                .whereEqualTo("machineId", machineId)
                .whereEqualTo("date", date)
                .whereIn("status", listOf("active", "finished"))
                .get()
                .await()
                .toObjects(Reservation::class.java)
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getActiveReservationsByDate(date: String): List<Reservation> {
        return try {
            collection
                .whereEqualTo("date", date)
                .whereIn("status", listOf("active", "finished"))
                .get()
                .await()
                .toObjects(Reservation::class.java)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Belirli bir makinenin bugünden itibaren tüm aktif randevularını getirir.
     * Makine takvimi ekranında kullanılır.
     */
    suspend fun getUpcomingMachineReservations(machineId: Int): List<Reservation> {
        val todayDate = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        return try {
            collection
                .whereEqualTo("machineId", machineId)
                .get()
                .await()
                .toObjects(Reservation::class.java)
                .filter { it.status == "active" && !it.immediate && it.date >= todayDate }
                .sortedWith(compareBy({ it.date }, { it.startTime }))
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun getActiveReservations(phoneNumber: String): Flow<List<Reservation>> = callbackFlow {
        val listener = collection
            .whereEqualTo("phoneNumber", phoneNumber)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val reservations = snapshot.toObjects(Reservation::class.java)
                        .filter { it.status == "active" || it.status == "finished" }
                    trySend(reservations.sortedWith(compareBy({ it.date }, { it.startTime })))
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun hasActiveUsage(phoneNumber: String): Boolean {
        return try {
            val today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val snapshot = collection
                .whereEqualTo("phoneNumber", phoneNumber)
                .whereEqualTo("date", today)
                .whereIn("status", listOf("active", "finished"))
                .get()
                .await()
            !snapshot.isEmpty
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Aktif kullanım ve randevu bilgilerini döndürür (çıkış/hesap silme uyarısı için).
     * Hem çalışan makineleri hem de gelecek randevuları kontrol eder.
     */
    suspend fun getActiveUsageDetails(phoneNumber: String): Pair<List<String>, List<String>> {
        // first = çalışan makineler, second = bekleyen randevular
        return try {
            val today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val snapshot = collection
                .whereEqualTo("phoneNumber", phoneNumber)
                .whereIn("status", listOf("active", "finished"))
                .get()
                .await()
            
            val reservations = snapshot.toObjects(Reservation::class.java)
            
            // Çalışan makineler (immediate veya started)
            val runningMachines = reservations.filter { 
                it.immediate && it.date == today
            }.mapNotNull { res ->
                val machine = com.yunus.camasirhane.data.model.Machine.getById(res.machineId)
                machine?.name ?: "Makine ${res.machineId}"
            }.distinct()

            // Bekleyen randevular (henüz başlatılmamış, bugün veya gelecek)
            val pendingReservations = reservations.filter { 
                !it.immediate && it.status == "active" && it.date >= today
            }.mapNotNull { res ->
                val machine = com.yunus.camasirhane.data.model.Machine.getById(res.machineId)
                val machineName = machine?.name ?: "Makine ${res.machineId}"
                "$machineName (${res.date} ${res.startTime})"
            }.distinct()

            Pair(runningMachines, pendingReservations)
        } catch (e: Exception) {
            Pair(emptyList(), emptyList())
        }
    }

    fun getPastReservations(phoneNumber: String): Flow<List<Reservation>> = callbackFlow {
        val listener = collection
            .whereEqualTo("phoneNumber", phoneNumber)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val reservations = snapshot.toObjects(Reservation::class.java)
                        .filter { it.status == "cancelled" || it.status == "completed" || it.status == "not_attended" || it.status == "early_started" }
                        .sortedByDescending { it.date }
                    trySend(reservations)
                }
            }
        awaitClose { listener.remove() }
    }

    fun getReservationsByDate(date: String): Flow<List<Reservation>> = callbackFlow {
        val listener = collection
            .whereEqualTo("date", date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val filtered = snapshot.toObjects(Reservation::class.java)
                        .filter { it.status == "active" || it.status == "finished" }
                    trySend(filtered)
                }
            }
        awaitClose { listener.remove() }
    }

    fun getReservationDates(roomNumber: String): Flow<List<String>> = callbackFlow {
        val listener = collection
            .whereEqualTo("roomNumber", roomNumber)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val dates = snapshot.toObjects(Reservation::class.java)
                        .filter { it.status == "active" || it.status == "finished" }
                        .map { it.date }.distinct()
                    trySend(dates)
                }
            }
        awaitClose { listener.remove() }
    }

    // 7-day auto-cleanup
    suspend fun cleanupOldReservations() {
        try {
            val cutoff = java.time.LocalDate.now().minusDays(7).format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val oldDocs = collection
                .whereLessThan("date", cutoff)
                .get()
                .await()
            val processedSchedules = mutableSetOf<String>()
            for (doc in oldDocs.documents) {
                // Eski machine_schedules belgelerini de temizle
                val machineId = doc.getLong("machineId")?.toInt() ?: 0
                val date = doc.getString("date") ?: ""
                if (machineId > 0 && date.isNotBlank()) {
                    val key = "${machineId}_${date}"
                    if (processedSchedules.add(key)) {
                        try { db.collection("machine_schedules").document(key).delete().await() } catch (_: Exception) { }
                    }
                }
                doc.reference.delete().await()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * MADDE 2 FIX: "Unutkan Öğrenci" Kilitlenmesi
     * Süre bitmiş (finished) ama 15 dakikadır boşaltılmamış makineleri otomatik completed yap.
     * Bu sayede makine "Müsait" hale döner.
     */
    suspend fun autoCompleteStaleFinished() {
        try {
            val today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val snapshot = collection
                .whereEqualTo("date", today)
                .whereEqualTo("status", "finished")
                .get()
                .await()

            val now = System.currentTimeMillis()
            val timeoutMillis = 5 * 60 * 1000L // 5 dakika

            for (doc in snapshot.documents) {
                val startMillis = doc.getLong("startTimeMillis") ?: continue
                val durationMin = doc.getLong("durationMinutes")?.toInt() ?: continue
                val endMillis = startMillis + (durationMin * 60 * 1000L)

                // Makine süresi biteli 5 dk'yı geçmişse → otomatik completed
                if (now - endMillis >= timeoutMillis) {
                    val machineId = doc.getLong("machineId")?.toInt() ?: 0
                    val date = doc.getString("date") ?: ""
                    doc.reference.update(
                        mapOf(
                            "status" to "completed",
                            "updatedAtMillis" to now
                        )
                    ).await()
                    // machine_schedules kilidini de temizle
                    removeScheduleSlot(machineId, date, doc.id)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * MADDE 4 FIX: "Gelmeyen Randevu" Engeli (No-Show)
     * Randevu saatinin bitiş zamanı geçmiş ama hâlâ "active" ve "immediate=false" olan
     * (yani hiç başlatılmamış) randevuları otomatik "not_attended" yap.
     */
    suspend fun autoCancelNoShowReservations() {
        try {
            val today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val nowTime = java.time.LocalTime.now()

            val snapshot = collection
                .whereEqualTo("date", today)
                .whereEqualTo("status", "active")
                .get()
                .await()

            for (doc in snapshot.documents) {
                val isImmediate = doc.getBoolean("isImmediate") ?: false
                if (isImmediate) continue // Anlık kullanımlar zaten başlatılmış

                val startTimeStr = doc.getString("startTime") ?: continue
                try {
                    val startTime = java.time.LocalTime.parse(startTimeStr)
                    
                    // Randevunun BAŞLANGIÇ saati üzerinden 3 dakika geçmişse ve hâlâ başlatılmamışsa → no-show (iptal et)
                    if (nowTime.isAfter(startTime.plusMinutes(3))) {
                        val machineId = doc.getLong("machineId")?.toInt() ?: 0
                        val date = doc.getString("date") ?: ""
                        doc.reference.update(
                            mapOf(
                                "status" to "not_attended",
                                "updatedAtMillis" to System.currentTimeMillis()
                            )
                        ).await()
                        // machine_schedules kilidini de temizle
                        removeScheduleSlot(machineId, date, doc.id)
                    }
                } catch (_: Exception) { }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ═══════════════════════════════════════
    // 👤 User Management
    // ═══════════════════════════════════════

    suspend fun registerUser(user: User, password: String): Result<String> {
        return try {
            val existingPhone = usersCollection.whereEqualTo("phoneNumber", user.phoneNumber).get().await()
            val existingEmail = if (user.email.isNotBlank()) {
                usersCollection.whereEqualTo("email", user.email).get().await()
            } else null

            if (!existingPhone.isEmpty) {
                Result.failure(Exception("Bu telefon numarası zaten kayıtlı!"))
            } else if (existingEmail != null && !existingEmail.isEmpty) {
                Result.failure(Exception("Bu e-posta adresi zaten kayıtlı!"))
            } else {
                val doc = usersCollection.document()
                val userData = user.copy(
                    id = doc.id,
                    // passwordHash artık Firestore'a yazılmıyor — Firebase Auth yönetiyor
                    phoneVerified = true // Registration always follows a successful OTP
                )
                doc.set(userData).await()
                Result.success(doc.id)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Legacy register without password (for backward compatibility)
    suspend fun registerUser(user: User): Result<String> = registerUser(user, "")

    suspend fun getUserByPhone(phone: String): User? {
        return try {
            usersCollection.whereEqualTo("phoneNumber", phone).get().await()
                .toObjects(User::class.java).firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getUserByEmail(email: String): User? {
        return try {
            usersCollection.whereEqualTo("email", email).get().await()
                .toObjects(User::class.java).firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    suspend fun updateUser(phone: String, newName: String, newRoom: String, newEmail: String): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("phoneNumber", phone).get().await()
            if (snapshot.isEmpty) {
                Result.failure(Exception("Kullanıcı bulunamadı"))
            } else {
                val documentId = snapshot.documents.first().id
                usersCollection.document(documentId).update(
                    mapOf(
                        "name" to newName,
                        "roomNumber" to newRoom,
                        "email" to newEmail
                    )
                ).await()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setPhoneVerified(phone: String): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("phoneNumber", phone).get().await()
            if (snapshot.isEmpty) {
                Result.failure(Exception("Kullanıcı bulunamadı"))
            } else {
                val documentId = snapshot.documents.first().id
                usersCollection.document(documentId).update("phoneVerified", true).await()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setEmailVerified(email: String, status: Boolean): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("email", email).get().await()
            if (snapshot.isEmpty) {
                Result.failure(Exception("Kullanıcı bulunamadı"))
            } else {
                val documentId = snapshot.documents.first().id
                usersCollection.document(documentId).update("emailVerified", status).await()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateUserPhone(oldPhone: String, newPhone: String): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("phoneNumber", oldPhone).get().await()
            if (snapshot.isEmpty) {
                Result.failure(Exception("Kullanıcı bulunamadı"))
            } else {
                val documentId = snapshot.documents.first().id
                usersCollection.document(documentId).update("phoneNumber", newPhone).await()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updatePasswordHash(phone: String, newHash: String): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("phoneNumber", phone).get().await()
            if (snapshot.isEmpty) {
                Result.failure(Exception("Kullanıcı bulunamadı"))
            } else {
                val documentId = snapshot.documents.first().id
                usersCollection.document(documentId).update("passwordHash", newHash).await()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteUser(phone: String): Result<Unit> {
        return try {
            val snapshot = usersCollection.whereEqualTo("phoneNumber", phone).get().await()
            for (doc in snapshot.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ═══════════════════════════════════════
    // 🔐 Security Utilities
    // ═══════════════════════════════════════

    companion object {
        private const val SALT = "CamasirhaneTakip_2024_Secret"

        fun hashPassword(password: String): String {
            if (password.isBlank()) return ""
            val saltedPassword = password + SALT
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(saltedPassword.toByteArray(Charsets.UTF_8))
            return hashBytes.joinToString("") { "%02x".format(it) }
        }

        /**
         * Verifies a password against a hash, supporting legacy (unsalted) hashes for transition.
         */
        fun verifyPassword(password: String, storedHash: String): Boolean {
            if (password.isBlank() || storedHash.isBlank()) return false
            
            // Try modern salted hash first
            if (hashPassword(password) == storedHash) return true
            
            // Fallback to legacy unsalted hash
            val legacyDigest = MessageDigest.getInstance("SHA-256")
            val legacyHashBytes = legacyDigest.digest(password.toByteArray(Charsets.UTF_8))
            val legacyHash = legacyHashBytes.joinToString("") { "%02x".format(it) }
            
            return legacyHash == storedHash
        }

        fun toTitleCase(input: String): String {
            // 1. Önce bitişik yazılmış ad soyadı ayır (camelCase algılama)
            //    "AhmetYılmaz" → "Ahmet Yılmaz"
            //    "ahmetyılmaz" → "ahmetyılmaz" (küçük harfle yazılmışsa ayıramayız)
            //    Türkçe büyük harfleri de destekle: İ, Ö, Ü, Ş, Ç, Ğ
            val turkishUppercase = "A-ZİÖÜŞÇĞ"
            val turkishLowercase = "a-zıöüşçğ"
            
            val separated = input.trim().replace(
                Regex("([$turkishLowercase])([$turkishUppercase])"),
                "$1 $2"
            )
            
            // 2. Boşluklara göre böl ve her kelimenin ilk harfini büyük yap
            return separated.split("\\s+".toRegex()).joinToString(" ") { word ->
                word.lowercase(java.util.Locale("tr", "TR"))
                    .replaceFirstChar { it.uppercase(java.util.Locale("tr", "TR")) }
            }
        }
    }


}
