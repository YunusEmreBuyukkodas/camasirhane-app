# 🚀 Çamaşırhane Takip — Güncel Mimari ve Altyapı Raporu (V4.0)

**Tarih:** 24 Nisan 2026  
**Versiyon:** V4.0 — Zero-Fail (Sıfır Hata) Mimarisi  
**Platform:** Android (Jetpack Compose, Kotlin)  
**Backend:** Firebase (Auth, Firestore, App Check)

---

## 1. PROJE DOSYA YAPISI VE KATMANLAR

```
com.yunus.camasirhane/
├── LaundryApp.kt                      → Application sınıfı (Firebase init, crash logger)
├── MainActivity.kt                    → Giriş noktası (bildirim izni, internet overlay)
│
├── data/
│   ├── model/
│   │   ├── Machine.kt                 → Makine veri modeli (32 makine: 16 yıkama + 16 kurutma)
│   │   ├── Reservation.kt             → Randevu veri modeli
│   │   └── User.kt                    → Kullanıcı veri modeli (role: student/admin)
│   └── repository/
│       └── ReservationRepository.kt   → 🔑 TEK VERİ KAYNAĞI — Tüm Firestore CRUD operasyonları
│
├── feature/
│   ├── auth/
│   │   ├── LoginScreen.kt             → OTP telefon doğrulama ile giriş
│   │   └── LoginViewModel.kt          → Firebase Auth akışı
│   ├── home/
│   │   ├── HomeScreen.kt              → Ana ekran (makine kartları, tab'lar, diyaloglar)
│   │   └── HomeViewModel.kt           → Makine yönetimi, garbage collection, anlık başlatma
│   ├── reservation/
│   │   ├── ReservationScreen.kt       → Takvimli randevu alma UI
│   │   ├── ReservationViewModel.kt    → Randevu oluşturma + alarm zamanlama
│   │   ├── MyReservationsScreen.kt    → Randevularım (aktif/geçmiş/kullanılan)
│   │   └── MyReservationsViewModel.kt → Randevu iptal/boşalt/not_attended
│   ├── calendar/
│   │   └── CalendarScreen.kt          → Aylık takvim görünümü (gizlilik filtreli)
│   └── profile/
│       ├── ProfileScreen.kt           → Profil düzenleme, e-posta doğrulama, hesap silme
│       └── ProfileViewModel.kt        → Kullanıcı güncelleme operasyonları
│
├── notification/
│   ├── LaundryTimerService.kt         → ⏱️ Foreground Service — Çoklu makine geri sayım
│   ├── NotificationHelper.kt          → Bildirim oluşturucu + AlarmManager zamanlayıcı
│   ├── AlarmReceiver.kt               → BroadcastReceiver — Alarm tetikleyici
│   └── ReminderWorker.kt              → ⚠️ DEVRE DIŞI (ölü kod — WorkManager artık kullanılmıyor)
│
├── ui/
│   ├── components/
│   │   ├── MachineCard.kt             → Makine durum kartı (müsait/meşgul/bitti)
│   │   ├── ReservationItem.kt         → Randevu liste öğesi
│   │   └── OccupantDetailDialog.kt    → Meşgul makine detay popup'ı
│   ├── navigation/
│   │   └── NavGraph.kt                → Type-safe navigation (kotlinx.serialization)
│   └── theme/
│       ├── Theme.kt                   → Material3 tema (açık/koyu mod)
│       ├── Color.kt                   → Renk paleti
│       └── Neumorphism.kt             → Özel neumorphic modifier
│
└── util/
    └── NetworkMonitor.kt              → Gerçek zamanlı internet bağlantı takibi
```

---

## 2. VERİ AKIŞ MİMARİSİ

```
┌──────────────────────────────────────────────────────────────┐
│                        FIRESTORE                             │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────┐    │
│  │    users     │  │ reservations │  │ machine_schedules │    │
│  │  (kullanıcı) │  │  (randevular) │  │   (kilit slotları)│    │
│  └──────┬──────┘  └──────┬───────┘  └────────┬─────────┘    │
│         │                │                    │              │
│         └────────────────┼────────────────────┘              │
│                          │                                   │
│                    SnapshotListener                           │
│                    (Gerçek zamanlı)                           │
└──────────────────────────┼───────────────────────────────────┘
                           │
                           ▼
              ┌─────────────────────────┐
              │  ReservationRepository  │
              │    (Tek Veri Kaynağı)   │
              │                         │
              │  • createReservation()  │ ← Transaction + Schedule Lock
              │  • cancelReservation()  │ ← Transaction + Schedule Unlock
              │  • updateStatusAndCleanSchedule() │ ← Read + Update + removeScheduleSlot
              │  • autoCompleteStaleFinished()     │ ← Heartbeat
              │  • autoCancelNoShowReservations()  │ ← Heartbeat
              │  • removeScheduleSlot() │ ← Private helper (kilit temizleyici)
              └────────────┬────────────┘
                           │
              ┌────────────┼────────────────────────┐
              │            │                        │
              ▼            ▼                        ▼
     ┌──────────────┐ ┌──────────────┐  ┌────────────────────┐
     │ HomeViewModel │ │ Reservation  │  │ LaundryTimerService│
     │              │ │  ViewModel   │  │  (Foreground Svc)  │
     │ • Anlık      │ │ • Takvimli   │  │ • Geri sayım       │
     │   başlatma   │ │   randevu    │  │ • Bildirim         │
     │ • Heartbeat  │ │ • Slot yük.  │  │ • stopTimerInternal│
     │ • stopUsage  │ │              │  │   (TEK DB noktası) │
     └──────┬───────┘ └──────┬───────┘  └────────┬───────────┘
            │                │                   │
            └────────────────┼───────────────────┘
                             │
                             ▼
                    ┌─────────────────┐
                    │  Jetpack Compose │
                    │   UI Layer      │
                    │  (StateFlow →   │
                    │   collectAs...) │
                    └─────────────────┘
```

---

## 3. KRİTİK OPERASYONLAR — DETAYLI AKIŞLAR

### 3.1. Randevu Oluşturma (createReservation)

```
Kullanıcı "Onayla" →
  ├── ReservationViewModel.createReservation()
  │     ├── Reservation nesnesi oluştur
  │     └── repository.createReservation(reservation)
  │           ├── 🔒 db.runTransaction başlat
  │           │     ├── machine_schedules/{machineId}_{date} OKU
  │           │     ├── Mevcut slotlarla çakışma kontrolü (timesOverlap)
  │           │     ├── Çakışma varsa → FirestoreException(ABORTED) fırlat
  │           │     ├── Çakışma yoksa → Yeni slot'u listeye ekle
  │           │     ├── machine_schedules belgesini GÜNCELLE
  │           │     └── reservations belgesini OLUŞTUR
  │           └── 🔒 Transaction COMMIT (atomik)
  │
  └── Başarılı → scheduleReminder() (15 dk kala + tam zamanında alarm)
```

### 3.2. Anlık Başlatma (startImmediateUsage)

```
Kullanıcı süre seçip "Başlat" →
  ├── getMaxAvailableMinutes() → çakışma pre-check (15 dk buffer dahil)
  ├── Varsa aynı makinedeki planlı randevuları "early_started" yap
  ├── endTime = seçilenSüre + 15 dk tampon
  ├── repository.createReservation() → Transaction ile kilit al
  └── LaundryTimerService başlat (Foreground Service)
        └── Chronometer geri sayım + "Başladı" bildirimi
```

### 3.3. Makine Durdurma / Boşaltma (stopUsage → stopTimerInternal)

```
Kullanıcı "Durdur" veya "Boşalt" →
  ├── HomeViewModel.stopUsage()
  │     ├── Alarm'ları iptal et
  │     └── LaundryTimerService'e STOP_ACTION gönder
  │           (⚠️ DB işlemi YAPILMAZ — çift iptal önlenir)
  │
  └── LaundryTimerService.stopTimerInternal()
        ├── activeMachines map'inden çıkar
        ├── SharedPreferences güncelle
        ├── Bildirimi kapat
        ├── Süre dolmuş mu?
        │     ├── EVET → updateStatusAndCleanSchedule(id, "completed")
        │     │            ├── Reservation belgesini güncelle
        │     │            └── removeScheduleSlot() → Kilit temizle
        │     └── HAYIR → DB'den reservation çek
        │                  └── cancelReservation(res, actualEndTime)
        │                       ├── Transaction ile reservation iptal et
        │                       └── Schedule slotunu çıkar
        └── Aktif makine kalmadıysa → Servisi durdur
```

### 3.4. Randevu İptal (MyReservationsViewModel)

```
Kullanıcı "İptal Et" →
  ├── reservation.status == "finished"?
  │     ├── EVET → updateStatusAndCleanSchedule(id, "completed")
  │     └── HAYIR → cancelReservation(reservation)
  │                    └── Transaction ile kilit çıkar
  │
"Gelmeyeceğim" →
  └── updateStatusAndCleanSchedule(id, "not_attended")
```

---

## 4. MACHINE_SCHEDULES KİLİT YAŞAM DÖNGÜSÜ

```
            ┌──────────────────────────────────────────┐
            │          machine_schedules                │
            │          {machineId}_{date}               │
            │                                          │
            │  slots: [                                │
            │    {id: "abc", start: "10:00", end: "11:15"},  │
            │    {id: "xyz", start: "14:00", end: "15:25"},  │
            │  ]                                       │
            └──────────────────────────────────────────┘

            ➕ Slot EKLEME noktaları:
               └── createReservation() [Transaction]

            ➖ Slot ÇIKARMA noktaları:
               ├── cancelReservation() [Transaction]
               ├── updateStatusAndCleanSchedule() [removeScheduleSlot]
               ├── autoCompleteStaleFinished() [removeScheduleSlot]
               └── autoCancelNoShowReservations() [removeScheduleSlot]

            🗑️ Belge SİLME noktaları:
               └── cleanupOldReservations() [7 gün sonra toplu silme]
```

> **Altın Kural:** Her terminal durum değişikliğinde ilgili slot mutlaka temizlenir.
> Aksi halde **hayalet kilit** oluşur ve o zaman dilimi kalıcı olarak "dolu" görünür.

---

## 5. GARBAGE COLLECTION — OTO-TEMİZLİK SİSTEMİ

`HomeViewModel.init` bloğunda başlatılan sonsuz döngü (60 sn periyot):

```kotlin
viewModelScope.launch {
    while (true) {
        repository.autoCompleteStaleFinished()    // Unutkan öğrenci
        repository.autoCancelNoShowReservations()  // Gelmeyen öğrenci
        kotlinx.coroutines.delay(60_000L)
    }
}
```

| Senaryo | Koşul | Aksiyon | Schedule |
|:--------|:------|:--------|:---------|
| Unutkan Öğrenci | `finished` + 15 dk geçmiş | → `completed` | ➖ Kilit temizle |
| No-Show | `active` + `!isImmediate` + endTime geçmiş | → `not_attended` | ➖ Kilit temizle |
| Eski Veri | `date < 7 gün önce` | → Belge sil | 🗑️ Schedule sil |

---

## 6. BİLDİRİM MİMARİSİ

### 6.1. Anlık Kullanım Bildirimleri (Foreground Service)

| Durum | Bildirim | Öncelik |
|:------|:---------|:--------|
| Makine başladı | `🧺 Yıkama 3 Başladı!` | HIGH (sesli) |
| Çalışıyor | Chronometer geri sayım (ongoing) | DEFAULT (sessiz) |
| Bitti | `✅ 🧺 Yıkama 3 Bitti!` + "Boşalt" butonu | HIGH (sesli) |

### 6.2. Takvimli Randevu Bildirimleri (AlarmManager)

| Zamanlama | Tip | Mesaj |
|:----------|:----|:------|
| 15 dk kala | `reservation_reminder` | `⚠️ Yıkama 3 - 15 Dakika Kaldı!` |
| Tam zamanında | `reservation_start` | `🟢 Yıkama 3 - RANDEVU ZAMANI!` |

**AlarmManager Avantajı:** `setExactAndAllowWhileIdle()` ile cihaz Doze modunda bile tam saniyesinde uyanır.

---

## 7. LISTENER SIZINTISI ÖNLEMİ

| ViewModel | Flow | Job | İptal Tetikleyicisi |
|:----------|:-----|:----|:-------------------|
| `HomeViewModel` | `getReservationsByDate` | `reservationsJob` | `refreshData()` / `loadReservations()` |
| `ReservationViewModel` | `getBookedSlotsFlow` | `bookedSlotsJob` | `loadBookedSlots()` (tarih değişimi) |

**Pattern:**
```kotlin
private var myJob: Job? = null
fun loadData() {
    myJob?.cancel()  // Eski listener'ı iptal et
    myJob = repository.someFlow().onEach { ... }.launchIn(viewModelScope)
}
```

---

## 8. GÜVENLİK ALTYAPISI

| Katman | Mekanizma | Detay |
|:-------|:----------|:------|
| Kimlik Doğrulama | Firebase Auth | OTP (telefon) + E-posta doğrulama |
| API Güvenliği | Firebase App Check | Play Integrity ile yetkisiz erişim engeli |
| Veri Güvenliği | Firestore Rules | Rol bazlı okuma/yazma izinleri |
| Şifre Politikası | Firebase Auth only | Şifre Firestore'a **asla** yazılmaz |
| Crash Logging | UncaughtExceptionHandler | Fatal hataları loglar |
| Ağ Güvenliği | NetworkMonitor | Offline durumda UI overlay + işlem engeli |

---

## 9. SONUÇ — ZERO-FAIL GÜVENCELERİ

| # | Katman | Mekanizma | Risk |
|:--|:-------|:----------|:-----|
| 1 | 🛡️ Fiziksel | 15 Dk Tampon Süre | Çamaşır kavgası |
| 2 | ⚡ Sistem | AlarmManager + Chronometer | Bildirim gecikmesi |
| 3 | 🤖 Otonom | Heartbeat (60 sn) + GC | Zombi makine kilitleri |
| 4 | 🔐 Güvenlik | Firebase Auth + App Check | Yetkisiz erişim |
| 5 | 🔒 Dijital | Firestore Transaction + Schedule Lock | Race condition |
| 6 | 🧹 Hijyen | Job takibi + Tek sorumluluk DB | Listener sızıntısı + çift iptal |
| 7 | 📱 UX | NoInternetOverlay + dinamik bildirimler | Kullanıcı deneyimi |

---
*V4.0 — Zero-Fail Mimarisi | 24 Nisan 2026 | Uygulama prodüksiyona hazırdır.*
