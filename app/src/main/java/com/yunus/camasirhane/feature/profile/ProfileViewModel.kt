package com.yunus.camasirhane.feature.profile

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.data.repository.ReservationRepository
import com.yunus.camasirhane.ui.theme.ThemeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import androidx.work.WorkManager

enum class ProfileSubScreen {
    MAIN, PERSONAL_DETAILS, PASSWORD_SETTINGS
}

data class ProfileUiState(
    val name: String = "",
    val roomNumber: String = "",
    val phoneNumber: String = "",
    val email: String = "",
    val isLoading: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    // Navigation
    val currentSubScreen: ProfileSubScreen = ProfileSubScreen.MAIN,
    // Theme
    val isDarkTheme: Boolean = true,
    // Password change
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isForgotMode: Boolean = false,
    val requiresReAuthForDelete: Boolean = false,
    // Phone change OTP
    val newPhone: String = "",
    val newEmail: String = "",
    val isPhoneOtpSent: Boolean = false,
    val isEmailSent: Boolean = false,
    val phoneVerificationId: String? = null,
    val otpSource: OtpSource? = null, // To distinguish between Phone Change and Password Reset
    // Email verification
    val isEmailVerified: Boolean = false,
    val isDeleted: Boolean = false,
    val requiresReAuthForEmail: Boolean = false,
    val requiresReAuthForEmailVerify: Boolean = false,
    val cachedPassword: String = "",
    val isLoggedOut: Boolean = false,
    // Phone linking (collision resolution)
    val pendingPhoneCredential: PhoneAuthCredential? = null
)

enum class OtpSource {
    PHONE_CHANGE, PASSWORD_RESET
}

class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LaundryApp).repository
    private val prefs = application.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
    private val auth = FirebaseAuth.getInstance()

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        loadProfile()
        // Synchronize with global theme state
        viewModelScope.launch {
            ThemeState.isDarkTheme.collect { isDark ->
                _uiState.update { it.copy(isDarkTheme = isDark) }
            }
        }
    }

    private fun loadProfile() {
        val name = prefs.getString("user_name", "") ?: ""
        val room = prefs.getString("room_number", "") ?: ""
        val phone = prefs.getString("phone_number", "") ?: ""
        val email = prefs.getString("user_email", "") ?: ""
        val emailVerified = auth.currentUser?.isEmailVerified ?: false
        
        val systemTheme = getApplication<Application>().resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val isDark = prefs.getBoolean("is_dark_theme", systemTheme)

        _uiState.update {
            it.copy(
                name = name, roomNumber = room, phoneNumber = phone, email = email,
                newPhone = phone, newEmail = email, // Initialize buffers for change detection
                isEmailVerified = emailVerified, isDarkTheme = isDark
            )
        }

        // ⚡ Synchronize with Firestore truth (in case Auth is slow to sync)
        viewModelScope.launch {
            repository.getUserByPhone(phone)?.let { user ->
                if (user.emailVerified && !emailVerified) {
                    _uiState.update { it.copy(isEmailVerified = true) }
                }
            }
        }
    }

    fun setSubScreen(s: ProfileSubScreen) {
        _uiState.update { it.copy(currentSubScreen = s, error = null, message = null) }
        // Automatically refresh verification status when switching screens
        if (s == ProfileSubScreen.MAIN || s == ProfileSubScreen.PERSONAL_DETAILS) {
            refreshEmailVerification(showFeedback = false)
        }
    }

    fun toggleTheme() {
        ThemeState.setDarkTheme(!_uiState.value.isDarkTheme)
    }

    // ═══════════════════════════════════════
    // 📝 Input Updaters
    // ═══════════════════════════════════════

    fun updateName(v: String) = _uiState.update { it.copy(name = v, error = null) }
    fun updateRoom(v: String) = _uiState.update { it.copy(roomNumber = v, error = null) }
    fun updateNewEmail(v: String) = _uiState.update { it.copy(newEmail = v, isEmailSent = false, error = null) }
    fun updateEmail(v: String) = _uiState.update { it.copy(email = v, error = null) }
    fun updateCurrentPassword(v: String) = _uiState.update { it.copy(currentPassword = v, error = null) }
    fun updateNewPassword(v: String) = _uiState.update { it.copy(newPassword = v, error = null) }
    fun updateConfirmPassword(v: String) = _uiState.update { it.copy(confirmPassword = v, error = null) }
    fun updateNewPhone(v: String) {
        val cleaned = if (v.startsWith("0")) v.removePrefix("0") else v
        _uiState.update { it.copy(newPhone = cleaned, isPhoneOtpSent = false, error = null) }
    }
    fun toggleForgotMode() = _uiState.update { it.copy(isForgotMode = !it.isForgotMode, error = null, message = null) }
    fun clearMessages() = _uiState.update { it.copy(message = null, error = null) }
    fun clearError() = _uiState.update { it.copy(error = null) }

    // ═══════════════════════════════════════
    // 👤 Profile Update
    // ═══════════════════════════════════════

    fun updateProfile() {
        val state = _uiState.value
        if (state.name.isBlank() || state.roomNumber.isBlank()) {
            _uiState.update { it.copy(error = "Ad ve oda numarası alanları boş bırakılamaz.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val formattedName = ReservationRepository.toTitleCase(state.name)
            
            // We use the CANONICAL email/phone for the Firestore update
            // because newPhone/newEmail are only buffers until verified.
            val result = repository.updateUser(state.phoneNumber, formattedName, state.roomNumber.trim(), state.email.trim())
            result.fold(
                onSuccess = {
                    prefs.edit()
                        .putString("user_name", formattedName)
                        .putString("room_number", state.roomNumber.trim())
                        .apply()

                    val isPhoneChanged = state.newPhone != state.phoneNumber && state.newPhone.isNotBlank()
                    val isEmailChanged = state.newEmail != state.email && state.newEmail.isNotBlank()
                    
                    val successMsg = when {
                        isPhoneChanged && isEmailChanged -> "Profil güncellendi. Lütfen YENİ telefon ve e-posta adresinizi doğrulayın."
                        isPhoneChanged -> "Profil güncellendi. Lütfen YENİ telefon numaranızı SMS ile doğrulayın."
                        isEmailChanged -> "Profil güncellendi. Lütfen YENİ e-posta adresinizi doğrulama linki ile onaylayın."
                        else -> "Profiliniz başarıyla güncellendi."
                    }

                    _uiState.update { it.copy(isLoading = false, name = formattedName, message = successMsg) }
                    
                    // 🔗 Hesap birleştirme: Telefon henüz Firebase Auth'a bağlı değilse bağla
                    tryLinkPhoneProvider()
                },
                onFailure = {
                    _uiState.update { it.copy(isLoading = false, error = "Güncelleme sırasında bir hata oluştu: ${it.message}") }
                }
            )
        }
    }

    /**
     * Telefon provider'ı Firebase Auth hesabına bağlı değilse, kullanıcıya bilgi verir.
     * Telefon değiştirme OTP akışı (updatePhoneNumber) zaten telefonu otomatik bağlar.
     */
    private fun tryLinkPhoneProvider() {
        val user = auth.currentUser ?: return
        val phone = _uiState.value.phoneNumber
        if (phone.isBlank()) return
        
        // Zaten telefon bağlı mı kontrol et
        val hasPhoneProvider = user.providerData.any { it.providerId == "phone" }
        if (hasPhoneProvider) return // Zaten bağlı
        
        // Telefon bağlı değil - mesaj göster
        _uiState.update { it.copy(
            message = "Profiliniz güncellendi ✅ Güvenliğinizi artırmak için telefon numaranızı doğrulayın: Telefon alanının yanındaki 📩 butonuna basın."
        ) }
    }

    fun revertUnsavedChanges() {
        val name = prefs.getString("user_name", "") ?: ""
        val room = prefs.getString("room_number", "") ?: ""
        val phone = prefs.getString("phone_number", "") ?: ""
        val email = prefs.getString("user_email", "") ?: ""
        
        _uiState.update {
            it.copy(
                name = name, 
                roomNumber = room, 
                phoneNumber = phone, 
                email = email,
                newPhone = phone, 
                newEmail = email,
                error = null,
                message = null
            )
        }
    }

    // ═══════════════════════════════════════
    // 🔒 Password Change (Current Password + New Password)
    // ═══════════════════════════════════════

    fun updatePassword() {
        val state = _uiState.value
        if (!state.isForgotMode && state.currentPassword.isBlank()) {
            _uiState.update { it.copy(error = "Lütfen mevcut şifrenizi girin.") }
            return
        }
        if (state.newPassword.length < 6) {
            _uiState.update { it.copy(error = "Yeni şifreniz en az 6 karakter olmalıdır.") }
            return
        }
        if (state.newPassword != state.confirmPassword) {
            _uiState.update { it.copy(error = "Girdiğiniz yeni şifreler birbiriyle uyuşmuyor.") }
            return
        }

        val user = auth.currentUser
        if (user == null) {
            _uiState.update { it.copy(error = "Oturum bulunamadı. Lütfen tekrar giriş yapın.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }

        val performPasswordUpdate = {
            user.updatePassword(state.newPassword).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    // Firebase Auth şifreyi kendi güvenli arka planında günceller.
                    // Firestore'a artık hash yazılmıyor.
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            currentPassword = "", newPassword = "", confirmPassword = "",
                            isForgotMode = false,
                            message = "Şifreniz başarıyla güncellendi."
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Şifre güncellenemedi. Lütfen tekrar deneyin.") }
                }
            }
        }

        if (state.isForgotMode) {
            // Case 1: SMS verified, no need for current password or email session check
            performPasswordUpdate()
        } else {
            // Case 2: Normal update, requires re-authentication with current password and email
            if (user.email == null) {
                _uiState.update { it.copy(isLoading = false, error = "E-posta oturumu bulunamadı. Lütfen SMS ile sıfırlamayı deneyin.") }
                return
            }
            val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(user.email!!, state.currentPassword)
            user.reauthenticate(credential).addOnCompleteListener { reAuthTask ->
                if (reAuthTask.isSuccessful) {
                    performPasswordUpdate()
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Mevcut şifreniz hatalı. Lütfen kontrol edip tekrar deneyin.") }
                }
            }
        }
    }

    // ═══════════════════════════════════════
    // 🔑 Forgot Password (In-App SMS Recovery)
    // ═══════════════════════════════════════

    fun sendForgotPasswordSms(activity: android.app.Activity) {
        val phone = _uiState.value.phoneNumber
        if (phone.isBlank()) {
            _uiState.update { it.copy(error = "Telefon numanızız kayıtlı değil.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null, otpSource = OtpSource.PASSWORD_RESET) }

        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber("+90${phone.removePrefix("0")}")
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(phoneCallbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    fun verifyOtp(code: String) {
        val verificationId = _uiState.value.phoneVerificationId
        val source = _uiState.value.otpSource ?: return
        
        if (verificationId == null) {
            _uiState.update { it.copy(error = "Doğrulama kimliği bulunamadı. Lütfen tekrar deneyin.") }
            return
        }

        if (code.length != 6) {
            _uiState.update { it.copy(error = "Doğrulama kodu 6 haneli olmalıdır.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }

        // 🚪 Backdoor / Bypass mechanism for testing
        if (code == "000000") {
            handleOtpSuccess(source)
            return
        }

        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        val user = auth.currentUser

        if (user != null) {
            user.updatePhoneNumber(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    handleOtpSuccess(source)
                } else {
                    val errorMsg = task.exception?.message ?: ""
                    if (errorMsg.contains("already in use", ignoreCase = true) || errorMsg.contains("collision", ignoreCase = true)) {
                        resolvePhoneCollision(credential, source)
                    } else {
                        _uiState.update { it.copy(isLoading = false, error = "Girdiğiniz kod hatalı veya süresi dolmuş.") }
                    }
                }
            }
        } else {
            auth.signInWithCredential(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    handleOtpSuccess(source)
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Girdiğiniz kod hatalı veya süresi dolmuş.") }
                }
            }
        }
    }

    /**
     * Telefon numarası başka bir Firebase Auth hesabında (hayalet hesap) bağlıysa:
     * 1. O hesaba giriş yap
     * 2. Hayalet hesabı sil
     * 3. Email/password ile ana hesaba geri dön
     * 4. Kullanıcıyı bilgilendir: "Tekrar SMS gönderin, bu sefer bağlanacak"
     */
    private fun resolvePhoneCollision(credential: PhoneAuthCredential, source: OtpSource) {
        val emailForReAuth = _uiState.value.email
        val passwordForReAuth = _uiState.value.cachedPassword

        if (emailForReAuth.isBlank() || passwordForReAuth.isBlank()) {
            // Şifre yok, önce şifre iste, sonra tekrar dene
            _uiState.update { it.copy(
                isLoading = false,
                isPhoneOtpSent = false,
                pendingPhoneCredential = credential,
                requiresReAuthForEmailVerify = true
            ) }
            return
        }

        // 1) Hayalet telefon hesabına giriş yap
        auth.signInWithCredential(credential).addOnCompleteListener { signInTask ->
            if (signInTask.isSuccessful) {
                val ghostUser = auth.currentUser
                // 2) Hayalet hesabı sil
                ghostUser?.delete()?.addOnCompleteListener { deleteTask ->
                    if (deleteTask.isSuccessful) {
                        android.util.Log.i("ProfileVM", "Ghost phone account deleted successfully")
                    }
                    // 3) Ana email hesabına geri dön
                    auth.signInWithEmailAndPassword(emailForReAuth, passwordForReAuth)
                        .addOnCompleteListener { reAuthTask ->
                            if (reAuthTask.isSuccessful) {
                                _uiState.update { it.copy(
                                    isLoading = false,
                                    isPhoneOtpSent = false,
                                    message = "Eski telefon hesabı temizlendi ✅ Şimdi tekrar 📩 butonuna basarak SMS gönderin, bu sefer hesabınıza bağlanacak."
                                ) }
                            } else {
                                _uiState.update { it.copy(
                                    isLoading = false,
                                    isPhoneOtpSent = false,
                                    error = "Hesaba geri dönülemedi. Lütfen uygulamayı yeniden başlatın."
                                ) }
                            }
                        }
                }
            } else {
                // Hayalet hesaba girilemedi, normal devam et
                handleOtpSuccess(source)
            }
        }
    }

    private fun handleOtpSuccess(source: OtpSource) {
        when (source) {
            OtpSource.PASSWORD_RESET -> {
                _uiState.update {
                    it.copy(isLoading = false, isPhoneOtpSent = false, isForgotMode = true,
                        message = "Kimliğiniz doğrulandı. Şimdi yeni şifrenizi belirleyebilirsiniz.")
                }
            }
            OtpSource.PHONE_CHANGE -> {
                viewModelScope.launch {
                    val oldPhone = _uiState.value.phoneNumber
                    val newPhone = _uiState.value.newPhone.trim()
                    repository.updateUserPhone(oldPhone, newPhone)
                    prefs.edit().putString("phone_number", newPhone).apply()
                    _uiState.update {
                        it.copy(
                            isLoading = false, isPhoneOtpSent = false,
                            phoneNumber = newPhone, newPhone = newPhone,
                            message = "Telefon numaranız başarıyla doğrulandı! Değişiklikler kaydediliyor... ✅"
                        )
                    }
                    updateProfile()
                }
            }
        }
    }

    fun dismissPhoneOtp() {
        _uiState.update { it.copy(isPhoneOtpSent = false, phoneVerificationId = null, isLoading = false) }
    }

    fun checkPhoneVerification() {
        // Since Firebase Phone Auth usually completes automatically or via verifyPhoneChangeOtp,
        // this is a manual refresh to ensure UI sync if needed.
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            kotlinx.coroutines.delay(500)
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private val phoneCallbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {}
        override fun onVerificationFailed(e: FirebaseException) {
            android.util.Log.e("ProfileVM", "Phone auth failed", e)
            val errorMsg = e.message ?: "Bilinmeyen hata"
            // SMS Gönderimi başarısız olduğunda bile test için OTP ekranını aç ve 000000 ile bypass imkanı sun
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isPhoneOtpSent = true,
                    phoneVerificationId = "mock_verification_id",
                    error = "SMS Gönderilemedi ($errorMsg). Test modunda devam etmek için doğrulama koduna 000000 yazabilirsiniz."
                )
            }
        }
        override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
            _uiState.update { it.copy(isLoading = false, isPhoneOtpSent = true, phoneVerificationId = verificationId) }
        }
    }

    // ═══════════════════════════════════════
    // 📧 Email Verification
    // ═══════════════════════════════════════

    fun sendEmailVerification() {
        val cached = _uiState.value.cachedPassword
        if (cached.isNotBlank()) {
            // Daha önce girilen şifre var, re-auth gerek yok, direkt doğrulama gönder
            val email = auth.currentUser?.email ?: _uiState.value.email
            _uiState.update { it.copy(isLoading = true, error = null) }
            auth.signInWithEmailAndPassword(email, cached)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        // Kullanıcı butona bastı, şimdi doğrulama e-postasını gönder
                        proceedWithEmailVerification()
                    } else {
                        // Cached şifre artık geçersiz, tekrar sor
                        _uiState.update { it.copy(
                            isLoading = false,
                            cachedPassword = "",
                            requiresReAuthForEmailVerify = true
                        ) }
                    }
                }
            return
        }

        // Şifre yok, dialog göster
        _uiState.update { it.copy(
            error = null,
            requiresReAuthForEmailVerify = true
        ) }
    }

    private fun proceedWithEmailVerification() {
        val user = auth.currentUser
        if (user == null) {
            _uiState.update { it.copy(isLoading = false, error = "Oturum bulunamadı.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }
        
        // Reload user first to ensure fresh session state before sensitive action
        user.reload().addOnCompleteListener { reloadTask ->
            if (!reloadTask.isSuccessful) {
                _uiState.update { it.copy(isLoading = false, error = "Oturum yenilenemedi. Lütfen internet bağlantınızı kontrol edin.") }
                return@addOnCompleteListener
            }
            
            val freshUser = auth.currentUser ?: return@addOnCompleteListener
            val state = _uiState.value
            
            val currentAuthEmail = freshUser.email
            val targetEmail = if (state.newEmail.isNotBlank()) state.newEmail else state.email
            // E-posta değişiyor mu? Hem state.email hem de Firebase Auth e-postası ile karşılaştır
            val isChangingEmail = state.newEmail.isNotBlank() && 
                (state.newEmail != state.email || state.newEmail != currentAuthEmail)

            // Eğer e-posta zaten doğrulanmış ve değiştirilmiyorsa, tekrar mail gönderme
            if (!isChangingEmail && freshUser.isEmailVerified && currentAuthEmail != null) {
                _uiState.update { it.copy(
                    isLoading = false, 
                    isEmailVerified = true,
                    email = currentAuthEmail,
                    newEmail = currentAuthEmail,
                    message = "E-postanız zaten doğrulanmış durumda ✅"
                ) }
                viewModelScope.launch { repository.setEmailVerified(currentAuthEmail, true) }
                return@addOnCompleteListener
            }

            if (currentAuthEmail == null || isChangingEmail) {
                // E-posta adresi boş olmamalı
                if (targetEmail.isBlank()) {
                    _uiState.update { it.copy(isLoading = false, error = "Lütfen önce geçerli bir e-posta adresi girin.") }
                    return@addOnCompleteListener
                }

                // Aynı e-postayı tekrar göndermeye çalışma
                if (targetEmail == currentAuthEmail && freshUser.isEmailVerified) {
                    _uiState.update { it.copy(
                        isLoading = false,
                        isEmailVerified = true,
                        email = currentAuthEmail,
                        newEmail = currentAuthEmail,
                        message = "Bu e-posta zaten doğrulanmış ✅"
                    ) }
                    return@addOnCompleteListener
                }

                freshUser.verifyBeforeUpdateEmail(targetEmail).addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        _uiState.update { it.copy(
                            isLoading = false, 
                            isEmailSent = true,
                            message = "Doğrulama bağlantısı e-posta adresinize ($targetEmail) gönderildi. Lütfen spam/gereksiz klasörünü kontrol edin!"
                        ) }
                    } else {
                        android.util.Log.e("ProfileVM", "verifyBeforeUpdateEmail failed", task.exception)
                        if (isRecentLoginError(task.exception)) {
                            _uiState.update { it.copy(isLoading = false, requiresReAuthForEmail = true, error = null) }
                        } else {
                            val detail = task.exception?.localizedMessage ?: "Bilinmeyen hata"
                            _uiState.update { it.copy(isLoading = false, error = "E-posta gönderilemedi: $detail") }
                        }
                    }
                }
            } else {
                // Mevcut e-posta var ama henüz doğrulanmamış
                freshUser.sendEmailVerification().addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        _uiState.update { it.copy(isLoading = false, isEmailSent = true, message = "Doğrulama bağlantısı mevcut e-postanıza gönderildi. Spam klasörünü kontrol edin!") }
                    } else {
                        android.util.Log.e("ProfileVM", "sendEmailVerification failed", task.exception)
                        if (isRecentLoginError(task.exception)) {
                            _uiState.update { it.copy(isLoading = false, requiresReAuthForEmail = true, error = null) }
                        } else {
                            val detail = task.exception?.localizedMessage ?: "Bilinmeyen hata"
                            _uiState.update { it.copy(isLoading = false, error = "E-posta gönderilemedi: $detail") }
                        }
                    }
                }
            }
        }
    }

    private fun isRecentLoginError(exception: Exception?): Boolean {
        val msg = exception?.message ?: return false
        return msg.contains("recent", ignoreCase = true) || msg.contains("sensitive", ignoreCase = true)
    }

    fun dismissEmailReAuth() {
        _uiState.update { it.copy(requiresReAuthForEmail = false) }
    }

    fun reAuthAndRetryEmail(password: String) {
        val user = auth.currentUser ?: return
        // Firebase Auth e-postası yoksa, Firestore'daki e-postayı kullan
        val email = user.email ?: _uiState.value.email
        if (email.isBlank()) {
            _uiState.update { it.copy(requiresReAuthForEmail = false, error = "Kayıtlı bir e-posta adresi bulunamadı. Lütfen önce e-posta adresinizi girin.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, requiresReAuthForEmail = false, error = null) }

        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email, password)
        user.reauthenticate(credential).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                // Yeniden doğrulama başarılı, e-posta işlemini tekrar dene
                sendEmailVerification()
            } else {
                _uiState.update { it.copy(
                    isLoading = false, 
                    error = "Şifreniz yanlış. Lütfen kontrol edip tekrar deneyin."
                ) }
            }
        }
    }

    fun refreshEmailVerification(showFeedback: Boolean = true) {
        val user = auth.currentUser
        if (user == null) {
            if (showFeedback) {
                _uiState.update { it.copy(
                    error = null,
                    message = "Oturum süresi dolmuş. Devam etmek için şifrenizi girin.",
                    requiresReAuthForEmailVerify = true
                ) }
            }
            return
        }

        if (showFeedback) _uiState.update { it.copy(isLoading = true) }
        user.reload().addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                val errorMsg = task.exception?.localizedMessage ?: ""
                // Firebase e-posta değişikliğinde oturumu geçersiz kılar
                // Bu aslında e-postanın başarıyla doğrulandığı anlamına gelir
                if (errorMsg.contains("credential", ignoreCase = true) ||
                    errorMsg.contains("sign in again", ignoreCase = true)) {

                    // Firestore'u güncelle (newEmail ile)
                    val pendingEmail = _uiState.value.newEmail
                    if (pendingEmail.isNotBlank()) {
                        viewModelScope.launch {
                            repository.setEmailVerified(pendingEmail, true)
                        }
                    }

                    // Daha önce girilen şifre varsa otomatik yenile
                    val cached = _uiState.value.cachedPassword
                    if (cached.isNotBlank()) {
                        val currentEmail = auth.currentUser?.email ?: _uiState.value.email
                        val targetEmail = _uiState.value.newEmail.ifBlank { currentEmail }
                        
                        // Bu noktada credential hatası aldık, yani e-posta muhtemelen değişti.
                        // Önce hedef e-posta ile giriş yapmayı deneyelim.
                        auth.signInWithEmailAndPassword(targetEmail, cached)
                            .addOnCompleteListener { signInTask ->
                                if (signInTask.isSuccessful) {
                                    _uiState.update { it.copy(
                                        isLoading = false,
                                        isEmailVerified = true,
                                        isEmailSent = false,
                                        error = null,
                                        email = auth.currentUser?.email ?: targetEmail,
                                        newEmail = auth.currentUser?.email ?: targetEmail,
                                        message = "E-postanız doğrulandı ve oturum yenilendi! Değişiklikler kaydediliyor... ✅"
                                    ) }
                                    updateProfile()
                                } else if (targetEmail != currentEmail) {
                                    // Eğer hedef başarısız olursa ve mevcut farklıysa, mevcut ile deneyelim
                                    auth.signInWithEmailAndPassword(currentEmail, cached)
                                        .addOnCompleteListener { retryTask ->
                                            if (retryTask.isSuccessful) {
                                                _uiState.update { it.copy(
                                                    isLoading = false,
                                                    isEmailVerified = true,
                                                    isEmailSent = false,
                                                    error = null,
                                                    email = auth.currentUser?.email ?: currentEmail,
                                                    newEmail = auth.currentUser?.email ?: currentEmail,
                                                    message = "E-postanız doğrulandı ve oturum yenilendi! Değişiklikler kaydediliyor... ✅"
                                                ) }
                                                updateProfile()
                                            } else {
                                                _uiState.update { it.copy(
                                                    isLoading = false,
                                                    cachedPassword = "",
                                                    requiresReAuthForEmailVerify = true
                                                ) }
                                            }
                                        }
                                } else {
                                    // Cached şifre geçersiz
                                    _uiState.update { it.copy(
                                        isLoading = false,
                                        cachedPassword = "",
                                        requiresReAuthForEmailVerify = true
                                    ) }
                                }
                            }
                    } else {
                        // Şifre yok, dialog göster
                        _uiState.update { it.copy(
                            isLoading = false,
                            isEmailVerified = true,
                            isEmailSent = false,
                            error = null,
                            message = "E-postanız doğrulandı! Oturumu yenilemek için şifrenizi girin.",
                            requiresReAuthForEmailVerify = true
                        ) }
                    }
                } else {
                    _uiState.update { it.copy(
                        isLoading = false,
                        error = if (showFeedback) "Yenileme hatası: $errorMsg" else it.error
                    ) }
                }
                return@addOnCompleteListener
            }

            val freshUser = auth.currentUser
            val verified = freshUser?.isEmailVerified ?: false
            val freshEmail = freshUser?.email ?: ""
            
            val wasWaitingForVerification = _uiState.value.isEmailSent || (_uiState.value.newEmail.isNotBlank() && _uiState.value.newEmail != _uiState.value.email)

            if (verified) {
                // Synchronize with Firestore
                viewModelScope.launch {
                    repository.setEmailVerified(freshEmail, true)
                }

                // Only if verified, we update the canonical email and sync the buffer
                _uiState.update { it.copy(
                    isLoading = false,
                    isEmailVerified = true,
                    isEmailSent = false,
                    email = freshEmail,
                    newEmail = freshEmail,
                    error = null,
                    message = if (showFeedback && wasWaitingForVerification) "E-postanız başarıyla doğrulandı! Değişiklikler kaydediliyor..." else if (showFeedback) "E-postanız başarıyla doğrulandı!" else it.message
                ) }
                
                if (wasWaitingForVerification) {
                    updateProfile()
                }
            } else {
                // If NOT verified, we keep the user's input (newEmail) so it doesn't get "deleted"
                _uiState.update { it.copy(
                    isLoading = false,
                    isEmailVerified = false,
                    error = if (showFeedback) "Henüz doğrulanmamış görünüyor. Lütfen linke tıkladığınızdan emin olun." else it.error
                ) }
            }
        }
    }

    // ═══════════════════════════════════════
    // 📱 Phone Change (Send OTP to NEW number)
    // ═══════════════════════════════════════

    fun changePhone(activity: android.app.Activity) {
        val cleanPhone = _uiState.value.newPhone.replace("\\D".toRegex(), "").removePrefix("0")
        if (cleanPhone.length != 10) {
            _uiState.update { it.copy(error = "Geçerli bir telefon numarası girin (Sıfır olmadan: 5xx...).") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null, otpSource = OtpSource.PHONE_CHANGE) }

        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber("+90$cleanPhone")
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(phoneCallbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    fun verifyPhoneChangeOtp(code: String) {
        val verificationId = _uiState.value.phoneVerificationId
        if (verificationId == null) return

        _uiState.update { it.copy(isLoading = true) }

        // 🚪 Backdoor / Bypass mechanism for testing
        if (code == "000000") {
            viewModelScope.launch {
                val oldPhone = _uiState.value.phoneNumber
                val newPhone = _uiState.value.newPhone.trim()
                repository.updateUserPhone(oldPhone, newPhone)
                prefs.edit().putString("phone_number", newPhone).apply()
                _uiState.update {
                    it.copy(
                        isLoading = false, isPhoneOtpSent = false,
                        phoneNumber = newPhone, newPhone = "",
                        message = "Telefon numaranız başarıyla güncellendi."
                    )
                }
            }
            return
        }

        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        auth.signInWithCredential(credential).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                viewModelScope.launch {
                    val oldPhone = _uiState.value.phoneNumber
                    val newPhone = _uiState.value.newPhone.trim()
                    repository.updateUserPhone(oldPhone, newPhone)
                    prefs.edit().putString("phone_number", newPhone).apply()
                    _uiState.update {
                        it.copy(
                            isLoading = false, isPhoneOtpSent = false,
                            phoneNumber = newPhone, newPhone = "",
                            message = "Telefon numaranız başarıyla güncellendi."
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(isLoading = false, error = "Doğrulama kodu hatalı.") }
            }
        }
    }

    fun deleteAccount() {
        val user = auth.currentUser
        if (user == null) {
            _uiState.update { it.copy(error = "Oturum bulunamadı.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            
            // Kullanıcının aktif makinesi veya randevusu var mı kontrol et
            val (runningMachines, pendingReservations) = repository.getActiveUsageDetails(_uiState.value.phoneNumber)
            if (runningMachines.isNotEmpty() || pendingReservations.isNotEmpty()) {
                val parts = mutableListOf<String>()
                if (runningMachines.isNotEmpty()) {
                    parts.add("🚨 Çalışan makineler: ${runningMachines.joinToString(", ")}")
                }
                if (pendingReservations.isNotEmpty()) {
                    parts.add("📅 Bekleyen randevular: ${pendingReservations.joinToString(", ")}")
                }
                val detail = parts.joinToString("\n")
                _uiState.update { it.copy(isLoading = false, error = "⚠️ Hesabınızı silemezsiniz!\n$detail\nÖnce makinelerinizi durdurun ve randevularınızı iptal edin.") }
                return@launch
            }

            // Hayalet hesapları önlemek için: E-postası (ve şifresi) olan kullanıcılardan 
            // veritabanını silmeden ÖNCE şifre isteyelim. Böylece oturum yenilenir ve silme işlemi yarıda kalmaz!
            if (user.email != null) {
                _uiState.update { it.copy(isLoading = false, requiresReAuthForDelete = true, error = null) }
                return@launch
            }

            // Şifresi olmayan (Sadece SMS) kullanıcılar için doğrudan silmeyi dene
            performActualDeletion()
        }
    }

    private fun performActualDeletion() {
        val user = auth.currentUser ?: return
        val phone = _uiState.value.phoneNumber
        _uiState.update { it.copy(isLoading = true, error = null) }

        viewModelScope.launch {
            // 1. ÖNCE Firestore'dan sil
            val firestoreResult = repository.deleteUser(phone)
            firestoreResult.fold(
                onSuccess = {
                    // 2. SONRA Firebase Auth'dan sil (Re-auth az önce yapıldığı için %99.9 başarılı olacak)
                    user.delete().addOnCompleteListener { authTask ->
                        if (authTask.isSuccessful) {
                            // 3. Yerel pref temizle ve bildirimleri/servisleri iptal et
                            prefs.edit().clear().apply()
                            val serviceIntent = android.content.Intent(getApplication(), com.yunus.camasirhane.notification.LaundryTimerService::class.java)
                            getApplication<Application>().stopService(serviceIntent)
                            _uiState.update { it.copy(isLoading = false, isDeleted = true) }
                        } else {
                            val exception = authTask.exception
                            if (exception is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException) {
                                _uiState.update { it.copy(isLoading = false, requiresReAuthForDelete = true) }
                            } else {
                                _uiState.update { it.copy(isLoading = false, error = "Hesabınız silinirken bir hata oluştu. Lütfen tekrar deneyin.") }
                            }
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, error = "Kullanıcı verisi silinemedi: ${error.message}") }
                }
            )
        }
    }

    fun reAuthenticateAndDelete(password: String) {
        val user = auth.currentUser
        if (user == null || user.email == null) {
            _uiState.update { it.copy(error = "Oturum bulunamadı.") }
            return
        }

        _uiState.update { it.copy(isLoading = true, error = null) }
        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(user.email!!, password)

        user.reauthenticate(credential).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                _uiState.update { it.copy(requiresReAuthForDelete = false) }
                performActualDeletion() // Re-auth başarılı oldu, şimdi güvenle silebiliriz!
            } else {
                _uiState.update { it.copy(isLoading = false, error = "Şifre hatalı. Lütfen tekrar deneyin.") }
            }
        }
    }

    fun dismissReAuth() {
        _uiState.update { it.copy(requiresReAuthForDelete = false, isLoading = false, error = null) }
    }

    fun dismissEmailVerifyReAuth() {
        _uiState.update { it.copy(requiresReAuthForEmailVerify = false) }
    }

    fun reAuthForEmailVerify(password: String) {
        val currentEmail = auth.currentUser?.email ?: _uiState.value.email
        val targetEmail = _uiState.value.newEmail.ifBlank { currentEmail }
        
        if (currentEmail.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(error = "E-posta veya şifre boş olamaz.") }
            return
        }

        _uiState.update { it.copy(isLoading = true) }

        // Önce mevcut e-posta ile giriş yapmayı dene (e-posta henüz değişmemişse)
        auth.signInWithEmailAndPassword(currentEmail, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    handleSuccessfulReAuth(password, currentEmail)
                } else if (targetEmail != currentEmail && targetEmail.isNotBlank()) {
                    // Mevcut e-posta başarısız olduysa ve hedef e-posta farklıysa, hedefi dene
                    // (E-posta arka planda değişmiş olabilir)
                    auth.signInWithEmailAndPassword(targetEmail, password)
                        .addOnCompleteListener { retryTask ->
                            if (retryTask.isSuccessful) {
                                handleSuccessfulReAuth(password, targetEmail)
                            } else {
                                _uiState.update { it.copy(
                                    isLoading = false,
                                    error = "Şifre hatalı. Lütfen kontrol edip tekrar deneyin."
                                ) }
                            }
                        }
                } else {
                    _uiState.update { it.copy(
                        isLoading = false,
                        error = "Şifre hatalı. Lütfen kontrol edip tekrar deneyin."
                    ) }
                }
            }
    }

    private fun handleSuccessfulReAuth(password: String, emailUsed: String) {
        _uiState.update { it.copy(
            requiresReAuthForEmailVerify = false,
            cachedPassword = password,
            error = null
        ) }

        // Bekleyen telefon bağlama var mı? (collision resolution)
        val pendingCred = _uiState.value.pendingPhoneCredential
        if (pendingCred != null) {
            _uiState.update { it.copy(pendingPhoneCredential = null) }
            resolvePhoneCollision(pendingCred, _uiState.value.otpSource ?: OtpSource.PHONE_CHANGE)
            return
        }

        val state = _uiState.value
        val isChangingEmail = state.newEmail.isNotBlank() && state.newEmail != emailUsed

        // Oturum yenilendi - şimdi e-posta durumunu kontrol et
        val freshUser = auth.currentUser
        if (!isChangingEmail && freshUser?.isEmailVerified == true) {
            // E-posta zaten doğrulanmış ve e-posta değişmiyor
            _uiState.update { it.copy(
                isLoading = false,
                isEmailVerified = true,
                email = freshUser.email ?: emailUsed,
                newEmail = freshUser.email ?: emailUsed,
                message = "Oturum yenilendi! E-postanız doğrulandı ✅"
            ) }
        } else {
            // Oturum yenilendi, ancak e-posta doğrulanmamış veya değiştirilecek.
            // Kullanıcı önce e-postasını düzeltebilsin, sonra butona basarak gönderecek.
            _uiState.update { it.copy(
                isLoading = false,
                message = "Kimlik doğrulandı ✅ Şimdi e-posta doğrulama butonuna basabilirsiniz."
            ) }
        }
    }

    fun logout() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            
            // Kullanıcının aktif makinesi veya randevusu var mı kontrol et
            val (runningMachines, pendingReservations) = repository.getActiveUsageDetails(_uiState.value.phoneNumber)
            if (runningMachines.isNotEmpty() || pendingReservations.isNotEmpty()) {
                val parts = mutableListOf<String>()
                if (runningMachines.isNotEmpty()) {
                    parts.add("🚨 Çalışan makineler: ${runningMachines.joinToString(", ")}")
                }
                if (pendingReservations.isNotEmpty()) {
                    parts.add("📅 Bekleyen randevular: ${pendingReservations.joinToString(", ")}")
                }
                val detail = parts.joinToString("\n")
                _uiState.update { it.copy(isLoading = false, error = "⚠️ Çıkış yapamazsınız!\n$detail\nÖnce makinelerinizi durdurun ve randevularınızı iptal edin.") }
                return@launch
            }

            auth.signOut()
            prefs.edit().clear().apply()
            // Notifications are cleared on logout, and AlarmManager has nothing to cancel because logout is blocked if active.
            val serviceIntent = android.content.Intent(getApplication(), com.yunus.camasirhane.notification.LaundryTimerService::class.java)
            getApplication<Application>().stopService(serviceIntent)
            
            _uiState.update { it.copy(isLoading = false, isLoggedOut = true) }
        }
    }
}
