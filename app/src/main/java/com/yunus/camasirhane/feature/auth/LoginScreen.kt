package com.yunus.camasirhane.feature.auth

import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunus.camasirhane.R
import com.yunus.camasirhane.ui.theme.*
import com.yunus.camasirhane.util.findActivity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    viewModel: LoginViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    
    // ⚡ FIXED: Observe the LocalThemeIsDark directly for instant reactivity
    val isDarkTheme = LocalThemeIsDark.current

    LaunchedEffect(uiState.loginSuccess) {
        if (uiState.loginSuccess) {
            onLoginSuccess()
        }
    }

    val activity = context.findActivity()
    LaunchedEffect(activity?.intent) {
        val intent = activity?.intent
        if (intent != null && intent.data != null) {
            viewModel.handleIntent(intent)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 30.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            // Theme Toggle (Top End)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(
                    onClick = { ThemeState.setDarkTheme(!isDarkTheme) },
                    modifier = Modifier
                        .size(44.dp)
                        .neumorphic(cornerRadius = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.WbSunny else Icons.Default.DarkMode,
                        contentDescription = "Tema",
                        tint = if (isDarkTheme) Color.Yellow else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Pulsing Logo
            val infiniteTransition = rememberInfiniteTransition(label = "Pulse")
            val logoScale by infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2000, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "LogoScale"
            )

            Box(
                modifier = Modifier
                    .size(90.dp)
                    .scale(logoScale)
                    .neumorphic(cornerRadius = 24.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(AccentPastelBlue, AccentPurple))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_logo_new),
                    contentDescription = null,
                    modifier = Modifier.size(70.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Headers
            val authMode = when {
                uiState.isRegisterMode -> "REGISTER"
                uiState.isForgotMode -> "FORGOT"
                uiState.isResetPasswordMode -> "RESET"
                else -> "LOGIN"
            }

            AnimatedContent(targetState = authMode, label = "Header") { mode ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when(mode) {
                            "REGISTER" -> "Yeni Hesap"
                            "FORGOT" -> "Şifre Sıfırla"
                            "RESET" -> "Yeni Şifre"
                            else -> "Hoş Geldiniz"
                        },
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isDarkTheme) Color.White else Color.Black // ⚡ FORCED HIGH CONTRAST
                    )
                    Text(
                        text = when(mode) {
                            "REGISTER" -> "Hızlıca randevu almaya başlayın."
                            else -> "Devam etmek için bilgilerinizi girin."
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDarkTheme) TextSecondaryDark else Color(0xFF444444) // ⚡ FIXED CONTRAST
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // ⚡ Geri bildirim mesajları (Hata ve Bilgi) artık en tepede
            InfoBanner(message = uiState.error, isError = true)
            InfoBanner(message = uiState.infoMessage, isError = false)

            // Form Fields
            AnimatedContent(targetState = authMode, label = "Form") { mode ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (mode) {
                        "RESET" -> ResetPasswordForm(uiState, viewModel)
                        "FORGOT" -> ForgotForm(uiState, viewModel)
                        "REGISTER" -> RegisterForm(uiState, viewModel)
                        else -> LoginForm(uiState, viewModel)
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Action Button
            Button(
                onClick = {
                    val act = context.findActivity()
                    if (act != null) viewModel.onAction(act)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .neumorphic(cornerRadius = 18.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                contentPadding = PaddingValues(0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(AccentPastelBlue, AccentPurple))),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    
                    val text = when(authMode) {
                        "REGISTER" -> "KAYIT OL"
                        "FORGOT" -> if (uiState.forgotInput.contains("@")) "BAĞLANTI GÖNDER" else "KOD GÖNDER" // ⚡ Dynamic text
                        "RESET" -> "ŞİFREYİ GÜNCELLE"
                        else -> "GİRİŞ YAP"
                    }
                    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 1.sp)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Secondary Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (authMode == "LOGIN") {
                    TextButton(onClick = { viewModel.toggleMode() }) {
                        Text("Üye Ol", fontWeight = FontWeight.Bold, color = AccentPastelBlue, fontSize = 15.sp)
                    }
                    Text("|", color = if (isDarkTheme) Color.White.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.3f), modifier = Modifier.padding(horizontal = 8.dp))
                    TextButton(onClick = { viewModel.toggleForgotMode() }) {
                        Text("Şifremi Unuttum", fontWeight = FontWeight.Bold, color = if (isDarkTheme) TextSecondaryDark else Color(0xFF555555), fontSize = 15.sp)
                    }
                } else {
                    TextButton(onClick = { 
                        if (uiState.isRegisterMode) viewModel.toggleMode()
                        else viewModel.toggleForgotMode()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack, 
                            null, 
                            modifier = Modifier.size(16.dp),
                            tint = if (isDarkTheme) Color.White else Color.Black
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Geri Dön", fontWeight = FontWeight.Bold, color = if (isDarkTheme) Color.White else Color.Black)
                    }
                }
            }

            Spacer(modifier = Modifier.height(40.dp))
        }
    }

    // OTP Dialog
    if (uiState.isOtpSent) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissOtp() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("SMS Doğrulama", fontWeight = FontWeight.ExtraBold, color = if (isDarkTheme) Color.White else Color.Black) },
            text = {
                Column {
                    Text("Telefonunuza gönderilen kodu girin.\n(Test için 000000 kullanabilirsiniz.)", color = if (isDarkTheme) TextSecondaryDark else Color(0xFF444444))
                    Spacer(modifier = Modifier.height(20.dp))
                    var code by remember { mutableStateOf("") }
                    AuthTextField(
                        value = code,
                        onValueChange = { if (it.length <= 6) code = it },
                        label = "Kod",
                        icon = Icons.Default.LockOpen,
                        keyboardType = KeyboardType.Number
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = { viewModel.verifyOtp(code) },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        enabled = code.length == 6 && !uiState.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPastelBlue)
                    ) {
                        if (uiState.isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                        else Text("Doğrula", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
fun LoginForm(state: LoginUiState, viewModel: LoginViewModel) {
    var passVisible by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AuthTextField(value = state.loginInput, onValueChange = { viewModel.updateLoginInput(it) }, label = "E-posta veya Telefon", icon = Icons.Default.Person)
        AuthTextField(
            value = state.passwordInput, onValueChange = { viewModel.updatePasswordInput(it) }, label = "Şifre", icon = Icons.Default.Lock,
            isPassword = true, passwordVisible = passVisible, onTogglePassword = { passVisible = !passVisible }
        )
    }
}

@Composable
fun RegisterForm(state: LoginUiState, viewModel: LoginViewModel) {
    var passVisible by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AuthTextField(
            value = state.name,
            onValueChange = { viewModel.updateName(it) },
            label = "Ad Soyad",
            icon = Icons.Default.Badge,
            placeholder = "Örn: Ahmet Yılmaz",
            supportingText = "Adınızı ve soyadınızı ayrı ayrı yazınız"
        )
        AuthTextField(value = state.roomNumber, onValueChange = { viewModel.updateRoom(it) }, label = "Oda No", icon = Icons.Default.MeetingRoom, keyboardType = KeyboardType.Number)
        AuthTextField(value = state.phoneNumber, onValueChange = { viewModel.updatePhone(it) }, label = "Telefon (5xx...)", icon = Icons.Default.Phone, keyboardType = KeyboardType.Phone)
        AuthTextField(value = state.email, onValueChange = { viewModel.updateEmail(it) }, label = "E-posta", icon = Icons.Default.Email, keyboardType = KeyboardType.Email)
        AuthTextField(
            value = state.passwordInput, onValueChange = { viewModel.updatePasswordInput(it) }, label = "Şifre", icon = Icons.Default.VpnKey,
            isPassword = true, passwordVisible = passVisible, onTogglePassword = { passVisible = !passVisible }
        )
    }
}

@Composable
fun ForgotForm(state: LoginUiState, viewModel: LoginViewModel) {
    AuthTextField(value = state.forgotInput, onValueChange = { viewModel.updateForgotInput(it) }, label = "Telefon veya E-posta", icon = Icons.Default.ContactSupport)
}

@Composable
fun ResetPasswordForm(state: LoginUiState, viewModel: LoginViewModel) {
    var passVisible by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AuthTextField(value = state.passwordInput, onValueChange = { viewModel.updatePasswordInput(it) }, label = "Yeni Şifre", icon = Icons.Default.Lock, isPassword = true, passwordVisible = passVisible, onTogglePassword = { passVisible = !passVisible })
        AuthTextField(value = state.confirmPasswordInput, onValueChange = { viewModel.updateConfirmPasswordInput(it) }, label = "Tekrar Yeni Şifre", icon = Icons.Default.Lock, isPassword = true, passwordVisible = passVisible, onTogglePassword = { passVisible = !passVisible })
    }
}

@Composable
fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: () -> Unit = {},
    keyboardType: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
    supportingText: String? = null
) {
    val isDark = LocalThemeIsDark.current
    val textColor = if (isDark) Color.White else Color.Black
    val containerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f) else Color(0xFFF2F4F7)

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = if (isDark) Color.White else Color.Black) },
        placeholder = placeholder?.let { { Text(it, color = if (isDark) TextSecondaryDark else Color.Gray) } },
        supportingText = supportingText?.let { { Text(it, color = AccentPastelBlue, fontSize = 11.sp) } },
        leadingIcon = { Icon(icon, null, tint = AccentPastelBlue, modifier = Modifier.size(20.dp)) },
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = onTogglePassword) {
                    Icon(
                        if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        null,
                        tint = if (isDark) TextSecondaryDark else Color.Black.copy(alpha = 0.7f)
                    )
                }
            }
        } else null,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = if (isDark) Color.White else Color.Black
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = if (isDark) Color.White else Color.Black,
            unfocusedTextColor = if (isDark) Color.White else Color.Black,
            focusedContainerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color(0xFFE8EAF0),
            unfocusedContainerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color(0xFFE8EAF0).copy(alpha = 0.8f),
            focusedLabelColor = AccentPastelBlue,
            unfocusedLabelColor = if (isDark) TextSecondaryDark else Color.Black,
            cursorColor = AccentPastelBlue,
            focusedBorderColor = AccentPastelBlue,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        )
    )
}

@Composable
fun InfoBanner(message: String?, isError: Boolean) {
    val isDarkTheme = LocalThemeIsDark.current
    androidx.compose.animation.AnimatedVisibility(
        visible = message != null,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
    ) {
        message?.let { msg ->
            val bgColor = if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f) else Color(0xFFC8E6C9).copy(alpha = 0.15f)
            val borderColor = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.5f) else Color(0xFFC8E6C9).copy(alpha = 0.5f)
            val contentColor = if (isError) MaterialTheme.colorScheme.error else (if (isDarkTheme) Color(0xFFA5D6A7) else Color(0xFF1B5E20))
            val icon = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Icon(icon, null, tint = contentColor, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = msg, color = contentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
