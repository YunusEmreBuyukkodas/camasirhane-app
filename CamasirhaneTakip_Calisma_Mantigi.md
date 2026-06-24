# Çamaşırhane Takip Uygulaması — Detaylı Çalışma Mantığı (V4.0 — Zero-Fail)

Bu doküman, yurdun fiziksel koşullarına (öğrenci unutkanlığı, çakışmalar, donanım sınırlamaları) tam uyumlu biçimde geliştirilmiş **Çamaşırhane Takip** uygulamasının çalışma prensiplerini, veri akışını ve teknik mimarisini kapsamlı olarak açıklar.

> [!IMPORTANT]
> **V4.0 — Zero-Fail (Sıfır Hata) Güncellemeleri:**
> - `machine_schedules` koleksiyonu ile **çift katmanlı kilit mekanizması** oluşturuldu.
> - Tüm terminal durumlarda (completed, cancelled, not_attended) kilit slotu otomatik temizleniyor.
> - Listener sızıntıları (snapshot leak) önlendi — her flow bir `Job` ile takip ediliyor.
> - `stopUsage` akışında çift iptal (double-cancel) riski giderildi: DB operasyonları tek sorumluluk noktasına taşındı.
> - Ölü `WorkManager` kodları temizlendi; tüm bildirimler `AlarmManager` + `Foreground Service` üzerinden yönetiliyor.

---

## 1. Veritabanı (Firestore) Modeli

### 1.1. Users (Kullanıcılar) Koleksiyonu
Öğrencilerin kayıt bilgileri tutulur. Güvenlik politikası gereği **şifre Firestore'a yazılmaz**, Firebase Auth üzerinde barındırılır.

| Alan | Tip | Açıklama |
|:-----|:----|:---------|
| `id` | String | Firebase Auth UID |
| `name` | String | Öğrencinin adı soyadı (Title Case) |
| `roomNumber` | String | Oda numarası |
| `phoneNumber` | String | Telefon numarası (benzersiz login ID) |
| `email` | String | E-posta adresi |
| `role` | String | `"student"` veya `"admin"` |
| `emailVerified` | Boolean | E-posta doğrulama durumu |
| `phoneVerified` | Boolean | Telefon doğrulama durumu |

### 1.2. Reservations (Randevular/Kullanımlar) Koleksiyonu
Hem takvimli randevular hem anlık kullanımlar (`isImmediate`) aynı koleksiyonda yönetilir.

| Alan | Tip | Açıklama |
|:-----|:----|:---------|
| `id` | String | Otomatik UUID |
| `machineId` | Int | 1-16 (Yıkama), 17-32 (Kurutma) |
| `userName` / `roomNumber` / `phoneNumber` | String | İşlemi yapan öğrenci |
| `date` | String | `YYYY-MM-DD` formatı |
| `startTime` / `endTime` | String | Zaman sınırları (Örn: `"10:30"`, `"11:15"`) |
| `isImmediate` | Boolean | `true` = Anlık kullanım, `false` = Takvimli randevu |
| `status` | String | Durum bayrağı (aşağıda detaylı) |
| `startTimeMillis` | Long | Anlık başlatma epoch zamanı (geri sayım hesabı) |
| `durationMinutes` | Int | Kullanıcının seçtiği saf kullanım süresi |
| `updatedAtMillis` | Long | Son durum güncelleme zamanı |
| `createdAt` | Timestamp | Firestore sunucu zaman damgası |

### 1.3. Machine Schedules (Zamanlama Kilitleri) Koleksiyonu
Firestore Transaction sistemi tarafından yönetilir. Her belge `{machineId}_{date}` formatında oluşturulur.

| Alan | Tip | Açıklama |
|:-----|:----|:---------|
| `slots` | Array | Kilit listesi: `[{id, startTime, endTime}, ...]` |

**Yaşam döngüsü:**
- `createReservation()` → Slot **eklenir** (Transaction içinde atomik)
- `cancelReservation()` → Slot **çıkarılır** (Transaction içinde atomik)
- `updateStatusAndCleanSchedule()` → Slot **çıkarılır** (`removeScheduleSlot` helper)
- `autoCompleteStaleFinished()` → Slot **çıkarılır**
- `autoCancelNoShowReservations()` → Slot **çıkarılır**
- `cleanupOldReservations()` → 7 günden eski belge tamamen **silinir**

---

## 2. Zaman Yönetimi ve Tampon Süre (Buffer)

### 2.1. Anlık Kullanım — 15 Dakika Tampon Payı
Kullanıcı makineyi anlık başlattığında:
1. **UI:** Süre seçici (WheelPicker) sadece **10'un katları** sunar (10, 20, 30…)
2. **Minimum limitler:** Yıkama → **40 dk**, Kurutma → **30 dk**
3. **Timer:** Kullanıcının cihazında tam seçilen süre (ör: 40 dk) geri sayılır
4. **Firestore:** `endTime = seçilen süre + 15 dk tampon`. Takvime **55 dk meşgul** yazılır
5. **Sonuç:** Çamaşırını yıkayan kişi ile sıradaki öğrenci arasında 15 dk'lık "dokunulmaz boşaltma payı" oluşur

### 2.2. Takvimli Randevu Süresi
- Slotlar **10'ar dakikalık** birimlerle seçilir
- Minimum randevu süresi: **30 dakika (3 slot)**
- Slot doluluğu gerçek zamanlı (SnapshotListener) olarak takip edilir

### 2.3. Çakışma Önleme — İki Katmanlı Koruma

**Katman 1 — UI Validasyonu (`getMaxAvailableMinutes`):**
Anlık başlatmada, seçilen sürenin gelecekteki bir randevuya girip girmediği 15 dk tampon dahil kontrol edilir.

**Katman 2 — Firestore Transaction (`createReservation`):**
```
1. machine_schedules/{machineId}_{date} belgesini OKU ve KİLİTLE
2. Mevcut slot listesiyle çakışma analizi yap (timesOverlap)
3. Çakışma varsa → ABORTED hatası fırlat
4. Çakışma yoksa → Yeni slotu listeye ekle + Reservation belgesini yaz
5. İki yazma işlemi TEK ATOMİK PAKET olarak commit edilir
```
İki kullanıcı aynı anda "Başlat" dediğinde, veritabanı istekleri sıraya sokar ve makineyi sadece ilk basana teslim eder.

---

## 3. Durum (Status) Akış Şeması

Bir randevu/kullanım döngüsü şu `status` değerleriyle yaşar:

```
         ┌─────────────────────────────────────────────────┐
         │                    active                        │
         │  (Randevu bekliyor veya makine çalışıyor)        │
         └────────┬──────────┬──────────┬──────────────────┘
                  │          │          │
          Süre biter    Kullanıcı     Kullanıcı     Randevu saati
          (Timer=0)     durdurur     erken başlatır   geçer (no-show)
                  │          │          │                  │
                  ▼          ▼          ▼                  ▼
             finished    cancelled   early_started    not_attended
          (Boşaltma       (İptal)     (Erken başlama    (Sistem otomatik
           bekleniyor)                 → yeni active)     iptal eder)
                  │
        Kullanıcı boşaltır
        veya 15 dk geçer
                  │
                  ▼
             completed
          (Makine müsait)
```

**Terminal Durumlar** (schedule kilidi temizlenir):
- `completed` → Kullanıcı boşalttı veya sistem otomatik tamamladı
- `cancelled` → Kullanıcı kendi isteğiyle iptal etti
- `not_attended` → Kullanıcı randevusuna gelmedi

---

## 4. Arka Plan Servisleri ve Batarya Optimizasyonu

### 4.1. Geri Sayım Sayacı — `LaundryTimerService` (Foreground Service)

**Teknik Özellikler:**
- `ConcurrentHashMap` ile birden fazla makine eş zamanlı takip edilir
- Sayaç `setUsesChronometer(true)` + `setChronometerCountDown(true)` ile **Android OS çekirdeğine** devredilir (CPU uyandırma döngüsü yok)
- Bildirimler `setOngoing(true)` ile kaydırılarak silinemez
- Uygulama kill edilse bile `SharedPreferences` üzerinden timer state restore edilir

**Bildirim Yapısı:**
- Çalışan makineler tipe göre (Yıkama/Kurutma) **gruplandırılır**
- Her grup tek bildirimde gösterilir, chronometer ilk bitecek makineye kalibre edilir
- Makine bittiğinde **ayrı "Boşalt" bildirimi** çıkar (PRIORITY_HIGH)

**Servis Aksiyonları:**
| Action | Tetikleyen | İşlem |
|:-------|:-----------|:------|
| `null` (default) | Makine başlatma | Timer'ı başlat, state kaydet |
| `STOP_ACTION` | Boşalt/Durdur butonu | DB güncelle + schedule temizle + bildirimi kapat |
| `CANCEL_ACTION` | Bildirimden "İptal" | `updateStatusAndCleanSchedule(id, "not_attended")` |
| `ATTEND_ACTION` | Bildirimden "Geleceğim" | Sadece bildirimi kapat |
| `START_RESERVATION_ACTION` | Bildirimden "Başlat" | Randevuyu immediate'e dönüştür + timer başlat |

**`stopTimerInternal` Akışı (Tek Sorumluluk Noktası):**
```
1. activeMachines map'inden çıkar
2. SharedPreferences'ı güncelle
3. Bildirimi ekrandan temizle
4. Eğer süre dolmuşsa → updateStatusAndCleanSchedule(id, "completed")
5. Eğer erken durdurulduysa → DB'den reservation'ı çek → cancelReservation(res, actualEndTime)
6. Aktif makine kalmadıysa → servisi durdur
```

> [!NOTE]
> `HomeViewModel.stopUsage()` artık DB işlemi yapmaz. Sadece alarm'ları iptal edip servise `STOP_ACTION` gönderir. Tüm DB temizliği `stopTimerInternal`'de yapılır. Bu sayede çift iptal (double-cancel) riski ortadan kalkar.

### 4.2. Hatırlatıcı Bildirimler — AlarmManager
- `AlarmManager.setExactAndAllowWhileIdle()` ile DOZE modunda bile kesin zamanda uyanır
- **15 Dakika Kala** (`reservation_reminder`) ve **Tam Randevu Saatinde** (`reservation_start`) olmak üzere sadece 2 bildirim
- `AlarmReceiver` broadcast alıp `NotificationHelper.showReminderNotification()` çağırır

---

## 5. Oto-Temizlik ve Zombi Engelleme (Garbage Collection)

`HomeViewModel.init` bloğunda 60 saniyede bir çalışan kalp atışı (heartbeat):

### 5.1. `autoCompleteStaleFinished` — Unutkan Öğrenci
- `status = "finished"` olan makineleri tarar
- `startTimeMillis + durationMinutes + 15 dk` geçmişse → `completed` yapar
- **`machine_schedules` kilidini de temizler** (hayalet kilit önleyici)

### 5.2. `autoCancelNoShowReservations` — Gelmeyen Öğrenci (No-Show)
- `status = "active"` ve `isImmediate = false` olan randevuları tarar
- Randevunun `endTime` saati geçmişse → `not_attended` yapar
- **`machine_schedules` kilidini de temizler**

### 5.3. `cleanupOldReservations` — 7 Günlük Oto-Temizlik
- 7 günden eski tüm `reservations` belgelerini siler
- Karşılık gelen `machine_schedules` belgelerini de siler (set ile tekrar silmeyi önler)

---

## 6. Kilit Yönetimi — `machine_schedules` Tam Yaşam Döngüsü

Bu tablo, `machine_schedules` koleksiyonundaki slotların nerede eklenip nerede çıkarıldığını gösterir:

| Operasyon | Metod | Schedule İşlemi | Mekanizma |
|:----------|:------|:----------------|:----------|
| Randevu oluştur | `createReservation` | ➕ Slot ekle | Transaction (atomik) |
| Randevu iptal (kullanıcı) | `cancelReservation` | ➖ Slot çıkar | Transaction (atomik) |
| Boşalt / Süre bitti | `updateStatusAndCleanSchedule` | ➖ Slot çıkar | Read + Update + `removeScheduleSlot` |
| Timer'dan durdur | `stopTimerInternal` → `updateStatusAndCleanSchedule` | ➖ Slot çıkar | Service üzerinden |
| Timer'dan erken iptal | `stopTimerInternal` → `cancelReservation` | ➖ Slot çıkar | DB'den res çekip Transaction |
| Unutkan öğrenci (15 dk) | `autoCompleteStaleFinished` | ➖ Slot çıkar | Heartbeat → `removeScheduleSlot` |
| Gelmeyen öğrenci | `autoCancelNoShowReservations` | ➖ Slot çıkar | Heartbeat → `removeScheduleSlot` |
| 7 gün oto-temizlik | `cleanupOldReservations` | 🗑️ Belge sil | Batch delete |

> [!CAUTION]
> **Kritik Kural:** `machine_schedules` slotu temizlenmeden bir randevu terminal duruma geçirilmemelidir. Aksi halde o zaman dilimi sonsuza dek "dolu" görünür (hayalet kilit).

---

## 7. Listener Sızıntısı Önleme (Flow Job Takibi)

Firestore `SnapshotListener` kullanan her flow, bir `Job` değişkeniyle takip edilir:

| ViewModel | Flow | Job Değişkeni |
|:----------|:-----|:--------------|
| `HomeViewModel` | `getReservationsByDate(today)` | `reservationsJob` |
| `ReservationViewModel` | `getBookedSlotsFlow(machineId, date)` | `bookedSlotsJob` |

`refreshData()` veya `loadBookedSlots()` her çağrıldığında:
1. Önceki `job?.cancel()` ile eski listener iptal edilir
2. Yeni flow başlatılıp `job` güncellenir

Bu sayede pull-to-refresh veya tarih değişikliğinde biriken listener sızıntısı önlenir.

---

## 8. Navigasyon ve Ekran Yapısı

```
Login ──→ Home (Ana Sayfa)
              ├── Reservation (Randevu Al)
              ├── MyReservations (Randevularım)
              ├── Calendar (Takvim)
              └── Profile (Profil)
```

- **Bottom Navigation Bar:** Home, Randevularım, Takvim, Profil
- Login sonrası `popUpTo<Login>(inclusive = true)` ile geri tuşu login'e döndürmez
- `NoInternetOverlay`: İnternet yoksa tüm ekranların üstünde yarı saydam uyarı katmanı

---

## 9. Güvenlik Altyapısı

### 9.1. Firebase Authentication
- Şifreler Firestore'a **asla yazılmaz** — Firebase Auth yönetir
- OTP (telefon doğrulama) ve e-posta doğrulama destekli
- App Check (Play Integrity) ile yetkisiz API erişimi engellenir

### 9.2. Rol Tabanlı Erişim (RBAC)
- `User.role` → `"student"` veya `"admin"`
- `HomeUiState.isAdmin` ile UI koşullu render
- Giriş esnasında rol `SharedPreferences`'a cache'lenir

### 9.3. Global Crash Logger
- `Thread.setDefaultUncaughtExceptionHandler` ile yakalanmamış hatalar loglanır
- `LaundryApp.onCreate()` içinde kurulur

---

## 10. Özet — Zero-Fail Güvenceleri

| Katman | Mekanizma | Koruduğu Risk |
|:-------|:----------|:-------------|
| 🛡️ Fiziksel | 15 Dk Tampon Süre | Öğrenci kavgası / çamaşır çakışması |
| ⚡ Sistem | AlarmManager + Chronometer | Bildirim gecikmesi / batarya sömürüsü |
| 🤖 Otonom | Heartbeat + Garbage Collection | Makine zombi kilitleri |
| 🔐 Güvenlik | Firebase Auth + App Check + RBAC | Veri güvenliği / yetkisiz erişim |
| 🔒 Dijital | Firestore Transactions + Schedule Lock | Yarış durumu (race condition) |
| 🧹 Hijyen | Job takibi + Tek sorumluluk DB | Listener sızıntısı / çift iptal |

---
*Bu doküman V4.0 (Zero-Fail), uygulamanın 24 Nisan 2026 tarihli nihai optimize halini yansıtmaktadır.*
