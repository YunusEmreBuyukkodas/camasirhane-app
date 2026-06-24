package com.yunus.camasirhane.feature.auth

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
import com.yunus.camasirhane.data.model.User
import com.yunus.camasirhane.data.repository.ReservationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

data class LoginUiState(
    val name: String = "",
    val roomNumber: String = "",
    val phoneNumber: String = "",
    val email: String = "",
    val loginInput: String = "",
    val passwordInput: String = "",
    val confirmPasswordInput: String = "",
    val forgotInput: String = "",
    val isRegisterMode: Boolean = false,
    val isForgotMode: Boolean = false,
    val isResetPasswordMode: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val loginSuccess: Boolean = false,
    val isOtpSent: Boolean = false,
    val verificationId: String? = null,
    val pendingUser: User? = null,
    val pendingPhoneCredential: PhoneAuthCredential? = null,
    val otpPurpose: String = "" // "register", "login", "forgot"
)

class LoginViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as LaundryApp).repository
    private val prefs = application.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
    private val auth = FirebaseAuth.getInstance()

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    // ═══════════════════════════════════════
    // 📝 Input Updaters (with phone zero guard)
    // ═══════════════════════════════════════

    fun updateName(name: String) = _uiState.update { it.copy(name = name, error = null) }
    fun updateRoom(room: String) = _uiState.update { it.copy(roomNumber = room, error = null) }
    fun updateEmail(email: String) = _uiState.update { it.copy(email = email, error = null) }
    // Phone number and generic input with leading zero guard
    fun updateLoginInput(input: String) {
        val cleaned = if (input.startsWith("0") && !input.contains("@")) input.removePrefix("0") else input
        _uiState.update { it.copy(loginInput = cleaned, error = null) }
    }
    
    fun updateForgotInput(input: String) {
        val cleaned = if (input.startsWith("0") && !input.contains("@")) input.removePrefix("0") else input
        _uiState.update { it.copy(forgotInput = cleaned, error = null) }
    }

    fun updatePasswordInput(input: String) = _uiState.update { it.copy(passwordInput = input, error = null) }
    fun updateConfirmPasswordInput(input: String) = _uiState.update { it.copy(confirmPasswordInput = input, error = null) }

    // Phone number with leading zero guard
    fun updatePhone(phone: String) {
        val cleaned = if (phone.startsWith("0")) phone.removePrefix("0") else phone
        _uiState.update { it.copy(phoneNumber = cleaned, error = null) }
    }

    fun toggleMode() = _uiState.update {
        it.copy(isRegisterMode = !it.isRegisterMode, isForgotMode = false, isResetPasswordMode = false, error = null, infoMessage = null)
    }

    fun toggleForgotMode() = _uiState.update {
        it.copy(isForgotMode = !it.isForgotMode, isRegisterMode = false, isResetPasswordMode = false, error = null, infoMessage = null)
    }

    // ═══════════════════════════════════════
    // 🎯 Main Action Router
    // ═══════════════════════════════════════

    fun onAction(activity: android.app.Activity) {
        val state = _uiState.value
        when {
            state.isResetPasswordMode -> updateUserPassword(state.passwordInput, state.confirmPasswordInput)
            state.isForgotMode -> forgotPassword(state, activity)
            state.isRegisterMode -> register(state, activity)
            else -> login(state, activity)
        }
    }

    // ═══════════════════════════════════════
    // 📱 SMS OTP Callbacks
    // ═══════════════════════════════════════

    private val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            _uiState.update { it.copy(isLoading = false) }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            android.util.Log.e("LoginVM", "Phone auth failed", e)
            val errorMsg = e.message ?: "Bilinmeyen hata"
            // SMS Gönderimi başarısız olduğunda bile test için OTP ekranını aç ve 000000 ile bypass imkanı sun
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isOtpSent = true,
                    verificationId = "mock_verification_id",
                    error = "SMS Gönderilemedi ($errorMsg). Test modunda devam etmek için doğrulama koduna 000000 yazabilirsiniz."
                )
            }
        }

        override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
            _uiState.update { it.copy(isLoading = false, isOtpSent = true, verificationId = verificationId, error = null) }
        }
    }

    // ═══════════════════════════════════════
    // 📝 Registration Flow (Info -> SMS OTP -> Firebase Auth -> Save)
    // ═══════════════════════════════════════

    private fun register(state: LoginUiState, activity: android.app.Activity) {
        if (state.name.isBlank() || state.roomNumber.isBlank() || state.phoneNumber.isBlank() || state.email.isBlank() || state.passwordInput.isBlank()) {
            _uiState.update { it.copy(error = "Lütfen tüm alanları eksiksiz doldurun.") }
            return
        }
        if (state.passwordInput.length < 6) {
            _uiState.update { it.copy(error = "Şifreniz güvenlik için en az 6 karakter olmalıdır.") }
            return
        }

        val cleanPhone = state.phoneNumber.replace("\\D".toRegex(), "").removePrefix("0")
        if (cleanPhone.length != 10) {
            _uiState.update { it.copy(error = "Lütfen geçerli bir 10 haneli telefon numarası girin (Örn: 5051234567).") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            val existingUser = repository.getUserByPhone(cleanPhone)
            if (existingUser != null) {
                _uiState.update { it.copy(isLoading = false, error = "Bu telefon numarası zaten kayıtlı. Lütfen giriş yapın.", isRegisterMode = false) }
                return@launch
            }

            // Prepare user with Title Case name
            val formattedName = ReservationRepository.toTitleCase(state.name)
            val pending = User(
                name = formattedName,
                roomNumber = state.roomNumber.trim(),
                phoneNumber = cleanPhone,
                email = state.email.trim()
            )
            _uiState.update { it.copy(pendingUser = pending, otpPurpose = "register") }

            // Send SMS OTP to phone for verification
            startPhoneAuth("+90$cleanPhone", activity)
        }
    }

    // ═══════════════════════════════════════
    // 🔑 Login Flow (Email/Phone + Password -> SMS OTP -> Complete)
    // ═══════════════════════════════════════

    private fun login(state: LoginUiState, activity: android.app.Activity) {
        val input = state.loginInput.trim()
        val pwd = state.passwordInput
        if (input.isBlank() || pwd.isBlank()) {
            _uiState.update { it.copy(error = "Lütfen e-posta veya telefon numaranızı ve şifrenizi girin.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val isEmail = input.contains("@")

            if (isEmail) {
                // --- EMAIL + PASSWORD VERIFICATION FLOW ---
                val userToLogin = repository.getUserByEmail(input)
                if (userToLogin == null) {
                    _uiState.update { it.copy(
                        isLoading = false, 
                        isRegisterMode = true,
                        email = input,
                        error = "Hesabınız bulunamadı, lütfen kayıt olun. Bilgileriniz otomatik dolduruldu."
                    ) }
                    return@launch
                }

                auth.signInWithEmailAndPassword(input, pwd).addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val fbUser = auth.currentUser
                        if (fbUser != null && fbUser.isEmailVerified) {
                            // Doğrulanmış e-posta, başarılı giriş
                            _uiState.update { it.copy(pendingUser = userToLogin) }
                            completeAuth()
                        } else {
                            // E-posta henüz doğrulanmamış
                            fbUser?.sendEmailVerification()
                            _uiState.update { it.copy(
                                isLoading = false,
                                infoMessage = "Giriş yapmak için önce e-postanızı doğrulamanız gerekmektedir. Lütfen e-postanıza (ve spam klasörüne) gönderilen doğrulama bağlantısına tıklayın."
                            ) }
                            auth.signOut() // Güvenlik için, tam giriş yapmadan atıyoruz.
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false, error = "Şifre hatalı veya hesap geçersiz.") }
                    }
                }
            } else {
                // --- PHONE + PASSWORD FLOW ---
                val user = repository.getUserByPhone(input)
                if (user == null) {
                    _uiState.update { it.copy(
                        isLoading = false,
                        isRegisterMode = true,
                        phoneNumber = input,
                        error = "Hesabınız bulunamadı, lütfen kayıt olun. Bilgileriniz otomatik dolduruldu."
                    ) }
                    return@launch
                }
                _uiState.update { it.copy(pendingUser = user) }
                val emailToLogin = user.email

                // Şifreyi doğrula
                auth.signInWithEmailAndPassword(emailToLogin, pwd)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            if (user.phoneVerified) {
                                // Zaten bir kez onaylanmış, direkt gir
                                completeAuth()
                            } else {
                                // Hiç onaylanmamış, bir kez mahsus OTP gönder
                                _uiState.update { it.copy(otpPurpose = "login") }
                                startPhoneAuth("+90${user.phoneNumber.removePrefix("0")}", activity)
                            }
                        } else {
                            _uiState.update { it.copy(isLoading = false, error = "Şifre hatalı veya hesap bulunamadı. Lütfen bilgilerinizi kontrol edin.") }
                        }
                    }
            }
        }
    }

    // ═══════════════════════════════════════
    // 🔒 Forgot Password Flow
    // ═══════════════════════════════════════

    private fun forgotPassword(state: LoginUiState, activity: android.app.Activity) {
        val input = state.forgotInput.trim()
        if (input.isBlank()) {
            _uiState.update { it.copy(error = "Lütfen kayıtlı e-posta adresinizi veya telefon numaranızı girin.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val isEmail = input.contains("@")

            if (isEmail) {
                val user = repository.getUserByEmail(input)
                if (user != null) {
                    auth.sendPasswordResetEmail(input).addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            _uiState.update { it.copy(
                                isLoading = false,
                                infoMessage = "Bağlantı Gönderildi", // ⚡ User requested change
                                error = null
                            ) }
                        } else {
                            _uiState.update { it.copy(
                                isLoading = false,
                                error = "E-posta gönderilemedi. Lütfen internet bağlantınızı kontrol edip tekrar deneyin."
                            ) }
                        }
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Bu e-posta adresine kayıtlı bir hesap bulunamadı.") }
                }
            } else {
                val cleanPhone = input.replace("\\D".toRegex(), "").removePrefix("0")
                if (cleanPhone.length != 10) {
                    _uiState.update { it.copy(isLoading = false, error = "Lütfen geçerli bir 10 haneli telefon numarası girin.") }
                    return@launch
                }
                
                val user = repository.getUserByPhone(cleanPhone)
                if (user != null) {
                    _uiState.update { it.copy(pendingUser = user, otpPurpose = "forgot") }
                    startPhoneAuth("+90$cleanPhone", activity)
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Bu numaraya kayıtlı bir hesap bulunamadı.") }
                }
            }
        }
    }

    // ═══════════════════════════════════════
    // 📱 Phone Auth Helpers
    // ═══════════════════════════════════════

    private fun startPhoneAuth(phone: String, activity: android.app.Activity) {
        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    fun verifyOtp(code: String) {
        val verificationId = _uiState.value.verificationId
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
            if (_uiState.value.otpPurpose == "register") {
                _uiState.update { it.copy(pendingPhoneCredential = null) }
            }
            handleAuthSuccess()
            return
        }

        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        
        // KAYIT işleminde: Telefon credential'ını SAKLA, giriş yapma!
        // Önce e-posta hesabı oluşturulacak, sonra telefon bağlanacak.
        if (_uiState.value.otpPurpose == "register") {
            _uiState.update { it.copy(pendingPhoneCredential = credential) }
            handleAuthSuccess()
            return
        }
        
        // GİRİŞ ve ŞİFRE SIFIRLAMA: Normal signInWithCredential
        auth.signInWithCredential(credential)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    handleAuthSuccess()
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Girdiğiniz kod hatalı veya süresi dolmuş. Lütfen tekrar deneyin.") }
                }
            }
    }

    private fun handleAuthSuccess() {
        when (_uiState.value.otpPurpose) {
            "forgot" -> {
                _uiState.update { it.copy(
                    isLoading = false, 
                    isOtpSent = false, 
                    isForgotMode = false, 
                    isResetPasswordMode = true,
                    passwordInput = "", 
                    confirmPasswordInput = "" 
                ) }
            }
            "register" -> {
                completeRegistration()
            }
            "login" -> {
                val user = _uiState.value.pendingUser
                if (user != null) {
                    viewModelScope.launch {
                        repository.setPhoneVerified(user.phoneNumber)
                        completeAuth()
                    }
                } else {
                    completeAuth()
                }
            }
            else -> {
                _uiState.update { it.copy(isLoading = false, isOtpSent = false, isForgotMode = false, isResetPasswordMode = true) }
            }
        }
    }

    fun dismissOtp() {
        _uiState.update { it.copy(isOtpSent = false, verificationId = null, isLoading = false, error = null) }
    }

    // ═══════════════════════════════════════
    // ✅ Auth Completion
    // ═══════════════════════════════════════

    private fun completeRegistration() {
        val pending = _uiState.value.pendingUser ?: return
        val password = _uiState.value.passwordInput
        val phoneCredential = _uiState.value.pendingPhoneCredential

        // 1) Önce e-posta/şifre hesabı oluştur
        auth.createUserWithEmailAndPassword(pending.email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val firebaseUser = auth.currentUser
                    
                    // 2) E-posta doğrulama linki gönder
                    firebaseUser?.sendEmailVerification()

                    // 3) Telefon credential'ını aynı hesaba bağla (TEK HESAP!)
                    if (phoneCredential != null && firebaseUser != null) {
                        firebaseUser.linkWithCredential(phoneCredential)
                            .addOnCompleteListener { linkTask ->
                                // Link başarılı veya başarısız olsun, hesabı kaydet
                                // (Bazı durumlarda telefon zaten başka hesapta olabilir)
                                if (!linkTask.isSuccessful) {
                                    android.util.Log.w("LoginVM", "Phone linking failed (non-critical)", linkTask.exception)
                                }
                                finishRegistration(pending, password)
                            }
                    } else {
                        // Bypass modunda credential olmayabilir, direkt kaydet
                        finishRegistration(pending, password)
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, error = "Hesap oluşturulamadı. Lütfen bilgilerinizi kontrol edip tekrar deneyin.") }
                }
            }
    }

    private fun finishRegistration(pending: User, password: String) {
        viewModelScope.launch {
            repository.registerUser(pending, password)
            saveToPrefs(pending.name, pending.roomNumber, pending.phoneNumber, pending.email, pending.role)
            _uiState.update { it.copy(isLoading = false, isOtpSent = false, pendingPhoneCredential = null, loginSuccess = true) }
        }
    }

    private fun completeAuth() {
        val pending = _uiState.value.pendingUser ?: return
        viewModelScope.launch {
            saveToPrefs(pending.name, pending.roomNumber, pending.phoneNumber, pending.email, pending.role)
            
            // Ensure user data exists in Firestore (re-create if lost)
            val existingUser = repository.getUserByPhone(pending.phoneNumber)
            if (existingUser == null) {
                // User data was lost in Firestore — re-create it
                val password = _uiState.value.passwordInput
                repository.registerUser(pending, password)
            }
            
            _uiState.update { it.copy(isLoading = false, isOtpSent = false, loginSuccess = true) }
        }
    }

    private fun updateUserPassword(pwd1: String, pwd2: String) {
        val user = auth.currentUser
        if (user == null) {
            _uiState.update { it.copy(error = "Oturum bulunamadı. Lütfen tekrar giriş yapın.") }
            return
        }
        if (pwd1.isBlank() || pwd1.length < 6) {
            _uiState.update { it.copy(error = "Yeni şifreniz güvenlik için en az 6 karakter olmalıdır.") }
            return
        }
        if (pwd1 != pwd2) {
            _uiState.update { it.copy(error = "Girdiğiniz şifreler birbiriyle uyuşmuyor.") }
            return
        }

        _uiState.update { it.copy(isLoading = true) }
        user.updatePassword(pwd1).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                completeAuth()
            } else {
                _uiState.update { it.copy(isLoading = false, error = "Şifre güncellenemedi. Lütfen daha sonra tekrar deneyin.") }
            }
        }
    }

    // ═══════════════════════════════════════
    // Email Link handling (legacy, kept for deep link support)
    // ═══════════════════════════════════════

    fun handleIntent(intent: android.content.Intent) {
        val emailLink = intent.data?.toString()
        if (emailLink != null && auth.isSignInWithEmailLink(emailLink)) {
            val email = prefs.getString("email_link_auth", null)
            if (email == null) {
                _uiState.update { it.copy(error = "Cihazda kayıtlı e-posta bulunamadı. Lütfen tekrar deneyin.") }
                return
            }

            _uiState.update { it.copy(isLoading = true, error = null) }
            auth.signInWithEmailLink(email, emailLink)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        viewModelScope.launch {
                            val user = repository.getUserByEmail(email)
                            if (user != null) {
                                _uiState.update { it.copy(pendingUser = user) }
                                completeAuth()
                            } else {
                                _uiState.update { it.copy(isLoading = false, error = "Kayıtlı kullanıcı verisi bulunamadı.") }
                            }
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false, error = "Bağlantı geçersiz veya süresi dolmuş.") }
                    }
                }
        }
    }

    // ═══════════════════════════════════════
    // 🔧 Utilities
    // ═══════════════════════════════════════

    fun clearMessages() = _uiState.update { it.copy(error = null, infoMessage = null) }
    fun clearError() = _uiState.update { it.copy(error = null) }

    private fun saveToPrefs(name: String, room: String, phone: String, email: String, role: String = "student") {
        val formattedName = com.yunus.camasirhane.data.repository.ReservationRepository.toTitleCase(name)
        prefs.edit()
            .putString("user_name", formattedName)
            .putString("room_number", room.trim())
            .putString("phone_number", phone.trim())
            .putString("user_email", email.trim())
            .putString("user_role", role)
            .apply()
    }
}
