package com.yunus.camasirhane.feature.profile

import android.app.Activity
import com.yunus.camasirhane.util.findActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunus.camasirhane.ui.theme.*
import com.yunus.camasirhane.ui.theme.AccentOrange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    padding: PaddingValues,
    viewModel: ProfileViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Handle back press based on sub-screen
    val handleBack = {
        if (uiState.currentSubScreen == ProfileSubScreen.MAIN) {
            onBack()
        } else {
            viewModel.revertUnsavedChanges()
            viewModel.setSubScreen(ProfileSubScreen.MAIN)
        }
    }

    BackHandler(enabled = uiState.currentSubScreen != ProfileSubScreen.MAIN) {
        handleBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
    ) {
        // Custom inline header - no panel, fully integrated
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = handleBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Geri",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = when(uiState.currentSubScreen) {
                    ProfileSubScreen.MAIN -> "Profil"
                    ProfileSubScreen.PERSONAL_DETAILS -> "Kişisel Bilgiler"
                    ProfileSubScreen.PASSWORD_SETTINGS -> "Güvenlik"
                },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        AnimatedContent(
            targetState = uiState.currentSubScreen,
            transitionSpec = {
                if (targetState != ProfileSubScreen.MAIN) {
                    slideInHorizontally { it } + fadeIn() togetherWith slideOutHorizontally { -it } + fadeOut()
                } else {
                    slideInHorizontally { -it } + fadeIn() togetherWith slideOutHorizontally { it } + fadeOut()
                }.using(SizeTransform(clip = false))
            },
            label = "ProfileNavigation",
            modifier = Modifier.fillMaxSize()
        ) { subScreen ->
            when (subScreen) {
                ProfileSubScreen.MAIN -> MainMenu(uiState, viewModel, onLogout, onDeleteClick = { showDeleteConfirm = true })
                ProfileSubScreen.PERSONAL_DETAILS -> PersonalDetailsScreen(uiState, viewModel)
                ProfileSubScreen.PASSWORD_SETTINGS -> PasswordSettingsScreen(uiState, viewModel)
            }
        }
    }

    // Common OTP Dialog
    if (uiState.isPhoneOtpSent) {
        PhoneOtpDialog(uiState, viewModel)
    }

    // Account Deletion Confirmation
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Hesabı Sil?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = { Text("Hesabınızı silmek istediğinizden emin misiniz? Bu işlem geri alınamaz ve tüm verileriniz kalıcı olarak temizlenir.") },
            confirmButton = {
                Button(
                    onClick = { 
                        showDeleteConfirm = false
                        viewModel.deleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Evet, Sil", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Vazgeç", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Re-authentication for Delete (Firebase Security Requirement)
    if (uiState.requiresReAuthForDelete) {
        var password by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissReAuth() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Güvenlik Onayı", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Hesabınızı silmek için lütfen mevcut şifrenizi tekrar girerek doğrulama yapın.")
                    
                    if (uiState.error != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = uiState.error!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Şifre") },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) "Şifreyi Gizle" else "Şifreyi Göster"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                    
                    if (uiState.isLoading) {
                        Spacer(modifier = Modifier.height(16.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.reAuthenticateAndDelete(password) },
                    enabled = password.length >= 6 && !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Doğrula ve Sil", color = MaterialTheme.colorScheme.onError)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissReAuth() }, enabled = !uiState.isLoading) {
                    Text("İptal")
                }
            }
        )
    }

    // Handle Deletion Success
    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) {
            onLogout()
        }
    }

    // Handle Logout Success
    LaunchedEffect(uiState.isLoggedOut) {
        if (uiState.isLoggedOut) {
            onLogout()
        }
    }

    // Re-authentication for Email Verification (Firebase Security Requirement)
    if (uiState.requiresReAuthForEmail) {
        var password by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissEmailReAuth() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Güvenlik Doğrulaması", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("E-posta işlemi için kimliğinizi doğrulamanız gerekiyor. Lütfen şifrenizi girin.")
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Şifre") },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.reAuthAndRetryEmail(password) },
                    enabled = password.length >= 6
                ) {
                    Text("Doğrula ve Devam Et")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissEmailReAuth() }) {
                    Text("İptal")
                }
            }
        )
    }

    // Re-authentication for session restore
    if (uiState.requiresReAuthForEmailVerify) {
        var password by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }

        // Capture errors from ViewModel into the dialog
        LaunchedEffect(uiState.error) {
            if (uiState.requiresReAuthForEmailVerify && uiState.error != null) {
                dialogError = uiState.error
                viewModel.clearError()
            }
        }

        AlertDialog(
            onDismissRequest = { viewModel.dismissEmailVerifyReAuth() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("🔐 Kimlik Doğrulama", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Devam etmek için şifrenizi girin.")
                    Spacer(modifier = Modifier.height(12.dp))

                    // Hata mesajı dialog içinde göster
                    if (dialogError != null) {
                        Text(
                            text = dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(8.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; dialogError = null },
                        label = { Text("Şifre") },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster"
                                )
                            }
                        },
                        isError = dialogError != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.reAuthForEmailVerify(password) },
                    enabled = password.length >= 6 && !uiState.isLoading
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Doğrula")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissEmailVerifyReAuth() }) {
                    Text("İptal")
                }
            }
        )
    }
}

@Composable
fun MainMenu(
    uiState: ProfileUiState,
    viewModel: ProfileViewModel,
    onLogout: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        
        // Profile Header
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = uiState.name.take(1).uppercase(),
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = uiState.name, 
            fontSize = 22.sp, 
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = uiState.phoneNumber, 
            fontSize = 15.sp, 
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(32.dp))
        
        // Email Verification Warning Banner
        if (!uiState.isEmailVerified) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentOrange.copy(alpha = 0.15f))
                    .border(1.dp, AccentOrange.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .clickable { viewModel.setSubScreen(ProfileSubScreen.PERSONAL_DETAILS) }
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(AccentOrange.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MarkEmailUnread, null, tint = AccentOrange, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "E-posta Doğrulanmadı", 
                            fontWeight = FontWeight.Bold, 
                            fontSize = 15.sp, 
                            color = AccentOrange
                        )
                        Text(
                            text = "Güvenliğiniz için lütfen e-postanızı doğrulayın.", 
                            fontSize = 12.sp, 
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = AccentOrange.copy(alpha = 0.6f))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Menu Groups
        SettingsGroup(title = "Kullanıcı Ayarları") {
            SettingsItem(
                icon = Icons.Default.Person,
                title = "Kişisel Bilgiler",
                subtitle = "Ad, oda ve iletişim bilgileri",
                onClick = { viewModel.setSubScreen(ProfileSubScreen.PERSONAL_DETAILS) }
            )
            SettingsItem(
                icon = Icons.Default.Security,
                title = "Güvenlik ve Şifre",
                subtitle = "Şifre değiştirme ve kurtarma",
                onClick = { viewModel.setSubScreen(ProfileSubScreen.PASSWORD_SETTINGS) }
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        SettingsGroup(title = "Uygulama Ayarları") {
            SettingsToggleItem(
                icon = if (uiState.isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                title = "Tema",
                checked = uiState.isDarkTheme,
                onCheckedChange = { viewModel.toggleTheme() }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Hata/uyarı mesajı (çıkış veya hesap silme engellendiğinde)
        if (uiState.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                    .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = uiState.error!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        Button(
            onClick = { 
                viewModel.logout()
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.error
            ),
            shape = RoundedCornerShape(16.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, null, tint = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.width(12.dp))
            Text("Çıkış Yap", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        }

        Spacer(modifier = Modifier.height(16.dp))
        
        TextButton(
            onClick = onDeleteClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Hesabımı Sil", 
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f), 
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun PersonalDetailsScreen(uiState: ProfileUiState, viewModel: ProfileViewModel) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        
        // ⚡ Geri bildirim mesajları artık en tepede
        if (uiState.message != null) {
            InfoBanner(message = uiState.message!!, isError = false)
        }
        if (uiState.error != null) {
            InfoBanner(message = uiState.error!!, isError = true)
        }
        
        ProfileTextField(
            value = uiState.name,
            onValueChange = { viewModel.updateName(it) },
            label = "Ad Soyad",
            icon = Icons.Default.Person,
            placeholder = "Örn: Ahmet Yılmaz",
            supportingText = "Adınızı ve soyadınızı ayrı ayrı yazınız"
        )
        
        ProfileTextField(
            value = uiState.roomNumber,
            onValueChange = { viewModel.updateRoom(it) },
            label = "Oda Numarası",
            icon = Icons.Default.MeetingRoom,
            keyboardType = KeyboardType.Number
        )
        
        ProfileTextField(
            value = uiState.newPhone,
            onValueChange = { viewModel.updateNewPhone(it) },
            label = "Telefon",
            icon = Icons.Default.Phone,
            keyboardType = KeyboardType.Phone,
            prefix = { Text("+90 ", color = MaterialTheme.colorScheme.onSurface) },
            trailingIcon = {
                if (uiState.newPhone != uiState.phoneNumber && uiState.newPhone.isNotBlank()) {
                    if (!uiState.isPhoneOtpSent) {
                        // Step 1: Send SMS Button
                        IconButton(
                            onClick = { 
                                val activity = context.findActivity()
                                if (activity != null) viewModel.changePhone(activity)
                            },
                            enabled = uiState.newPhone.length >= 10 && !uiState.isLoading,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Sms, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    } else {
                        // Step 2: Verify/Check Button (After Send)
                        IconButton(
                            onClick = { viewModel.checkPhoneVerification() },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f))
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                } else if (uiState.newPhone == uiState.phoneNumber) {
                    // Verified Badge (newPhone == phoneNumber)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(AccentPastelGreen.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = AccentPastelGreen, modifier = Modifier.size(20.dp))
                    }
                }
            }
        )

        if (uiState.newPhone != uiState.phoneNumber && uiState.newPhone.isNotBlank()) {
            Text(
                text = if (uiState.isPhoneOtpSent) 
                    "📱 SMS gönderildi. Doğruladıktan sonra ↻ butonuna basarak durumu kontrol edin."
                else 
                    "⚠️ Yeni numaranızı doğrulamak için yanındaki 📩 butonuna basarak SMS kodu gönderin.",
                color = AccentOrange,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp
            )
        }

        ProfileTextField(
            value = uiState.newEmail,
            onValueChange = { viewModel.updateNewEmail(it) },
            label = "E-posta",
            icon = Icons.Default.Email,
            keyboardType = KeyboardType.Email,
            trailingIcon = {
                val isEmailChanged = uiState.newEmail != uiState.email && uiState.newEmail.isNotBlank()
                val needsVerification = !uiState.isEmailVerified || isEmailChanged

                if (needsVerification) {
                    if (!uiState.isEmailSent) {
                        // Step 1: Send Verification Button
                        IconButton(
                            onClick = { viewModel.sendEmailVerification() },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (isEmailChanged) AccentOrange else MaterialTheme.colorScheme.error)
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    if (isEmailChanged) Icons.Default.Send else Icons.Default.MarkEmailUnread, 
                                    null, tint = Color.White, modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        // Step 2: Refresh/Check Button (After Send)
                        IconButton(
                            onClick = { viewModel.refreshEmailVerification() },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f))
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                } else {
                    // Verified Badge
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(AccentPastelGreen.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = AccentPastelGreen, modifier = Modifier.size(20.dp))
                    }
                }
            }
        )

        // E-posta buton açıklaması
        val isEmailChanged = uiState.newEmail != uiState.email && uiState.newEmail.isNotBlank()
        val needsVerification = !uiState.isEmailVerified || isEmailChanged
        if (needsVerification) {
            Text(
                text = if (uiState.isEmailSent)
                    "📧 E-postanıza doğrulama bağlantısı gönderildi. Onayladıktan sonra ↻ butonuna basarak durumu kontrol edin."
                else if (isEmailChanged)
                    "✉️ Yeni e-postanızı kaydetmek için yanındaki 📩 butonuna basarak doğrulama bağlantısı gönderin."
                else
                    "🔒 E-postanızı doğrulamak için yanındaki butona basın. Doğrulama bağlantısı gönderilecektir.",
                color = if (isEmailChanged) AccentOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = { viewModel.updateProfile() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = !uiState.isLoading,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text("Değişiklikleri Kaydet", fontWeight = FontWeight.Bold, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun PasswordSettingsScreen(uiState: ProfileUiState, viewModel: ProfileViewModel) {
    val context = LocalContext.current
    var currentPassVisible by remember { mutableStateOf(false) }
    var newPassVisible by remember { mutableStateOf(false) }
    var confirmPassVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        
        Text("Şifre Değiştir", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)

        // ⚡ Geri bildirim mesajları artık en tepede
        if (uiState.message != null) {
            InfoBanner(message = uiState.message!!, isError = false)
        }
        if (uiState.error != null) {
            InfoBanner(message = uiState.error!!, isError = true)
        }

        if (!uiState.isForgotMode) {
            ProfileTextField(
                value = uiState.currentPassword,
                onValueChange = { viewModel.updateCurrentPassword(it) },
                label = "Mevcut Şifre",
                icon = Icons.Default.Lock,
                isPassword = true,
                isPasswordVisible = currentPassVisible,
                onTogglePassword = { currentPassVisible = !currentPassVisible }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentPastelGreen.copy(alpha = 0.15f))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, null, tint = AccentPastelGreen)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "SMS ile doğrulandı. Yeni şifrenizi girin.", 
                        fontSize = 14.sp, 
                        fontWeight = FontWeight.Medium, 
                        color = AccentPastelGreen
                    )
                }
            }
        }

        ProfileTextField(
            value = uiState.newPassword,
            onValueChange = { viewModel.updateNewPassword(it) },
            label = "Yeni Şifre",
            icon = Icons.Default.VpnKey,
            isPassword = true,
            isPasswordVisible = newPassVisible,
            onTogglePassword = { newPassVisible = !newPassVisible }
        )

        ProfileTextField(
            value = uiState.confirmPassword,
            onValueChange = { viewModel.updateConfirmPassword(it) },
            label = "Yeni Şifre (Tekrar)",
            icon = Icons.Default.VpnKey,
            isPassword = true,
            isPasswordVisible = confirmPassVisible,
            onTogglePassword = { confirmPassVisible = !confirmPassVisible }
        )

        Button(
            onClick = { viewModel.updatePassword() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = !uiState.isLoading,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text("Şifreyi Güncelle", fontWeight = FontWeight.Bold, color = Color.White)
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(AccentOrange.copy(alpha = 0.12f))
                .padding(16.dp)
        ) {
            Column {
                Text("Şifremi Unuttum", fontWeight = FontWeight.Bold, color = AccentOrange)
                Text(
                    text = "Mevcut şifrenizi hatırlamıyorsanız SMS ile doğrulama yaparak yeni bir şifre belirleyebilirsiniz.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
                Button(
                    onClick = { 
                        val activity = context.findActivity()
                        if (activity != null) viewModel.sendForgotPasswordSms(activity)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !uiState.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentOrange),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                        } else {
                            Icon(Icons.Default.Sms, null, tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("SMS ile Şifre Sıfırla", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            text = title.uppercase(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp)
        )
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(vertical = 4.dp)
        ) {
            content()
        }
    }
}

@Composable
fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title, 
                fontWeight = FontWeight.Bold, 
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle, 
                fontSize = 13.sp, 
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight, 
            contentDescription = null, 
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
    }
}

@Composable
fun SettingsToggleItem(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (!checked) AccentOrange
                    else AccentPastelBlue
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon, 
                contentDescription = null, 
                tint = Color.White, 
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title, 
            fontWeight = FontWeight.Bold, 
            fontSize = 16.sp, 
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = {
                Icon(
                    imageVector = if (checked) Icons.Default.DarkMode else Icons.Default.LightMode,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                    tint = Color.White
                )
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = AccentPastelBlue,
                checkedTrackColor = Color(0xFF001F3F).copy(alpha = 0.9f), // Deep Navy for dark track
                checkedBorderColor = AccentPastelBlue.copy(alpha = 0.5f),
                checkedIconColor = Color.White,
                uncheckedThumbColor = AccentOrange,
                uncheckedTrackColor = AccentOrange.copy(alpha = 0.2f),
                uncheckedBorderColor = AccentOrange.copy(alpha = 0.4f),
                uncheckedIconColor = Color.White
            )
        )
    }
}

@Composable
fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    isPasswordVisible: Boolean = false,
    onTogglePassword: () -> Unit = {},
    prefix: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    placeholder: String? = null,
    supportingText: String? = null
) {
    val isDark = LocalThemeIsDark.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = if (isDark) Color.White else Color.Black) },
        placeholder = placeholder?.let { { Text(it, color = if (isDark) TextSecondaryDark else Color.Gray) } },
        supportingText = supportingText?.let { st -> { Text(st, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp) } },
        leadingIcon = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)) },
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = onTogglePassword) {
                    Icon(
                        imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (isPasswordVisible) "Gizle" else "Göster",
                        tint = if (isDark) TextSecondaryDark else Color.Black.copy(alpha = 0.6f)
                    )
                }
            }
        } else trailingIcon,
        prefix = prefix,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (isPassword && !isPasswordVisible) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = if (isDark) Color.White else Color.Black
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = if (isDark) Color.White else Color.Black,
            unfocusedTextColor = if (isDark) Color.White else Color.Black,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = if (isDark) TextSecondaryDark else Color.Black,
            focusedContainerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f) else Color(0xFFE8EAF0),
            unfocusedContainerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f) else Color(0xFFE8EAF0).copy(alpha = 0.8f),
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
    )
}

@Composable
fun PhoneOtpDialog(uiState: ProfileUiState, viewModel: ProfileViewModel) {
    var otpCode by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }

    // Capture errors from ViewModel into the dialog
    LaunchedEffect(uiState.error) {
        if (uiState.isPhoneOtpSent && uiState.error != null) {
            dialogError = uiState.error
            viewModel.clearError()
        }
    }

    AlertDialog(
        onDismissRequest = { viewModel.dismissPhoneOtp() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { 
            Text(
                text = "Güvenlik Doğrulaması", 
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            ) 
        },
        text = {
            Column {
                Text(
                    text = (if (uiState.otpSource == OtpSource.PHONE_CHANGE) 
                        "Yeni numaranıza gönderilen 6 haneli kodu girin." 
                    else 
                        "Sıfırlama işlemi için telefonunuza gönderilen kodu girin.") + "\n(Test için 000000 kullanabilirsiniz.)",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                
                if (dialogError != null) {
                    Text(
                        text = dialogError!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(8.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                OutlinedTextField(
                    value = otpCode,
                    onValueChange = { 
                        if (it.length <= 6) otpCode = it 
                        dialogError = null // Kullanıcı yeni kod girmeye başladığında hatayı temizle
                    },
                    label = { Text("Doğrulama Kodu") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = dialogError != null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.verifyOtp(otpCode) },
                enabled = otpCode.length == 6 && !uiState.isLoading,
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Text("Doğrula", color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissPhoneOtp() }) {
                Text("İptal", color = MaterialTheme.colorScheme.secondary)
            }
        }
    )
}

@Composable
fun InfoBanner(message: String, isError: Boolean) {
    val containerColor = if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f) else AccentPastelGreen.copy(alpha = 0.15f)
    val contentColor = if (isError) MaterialTheme.colorScheme.error else AccentPastelGreen
    val icon = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .border(1.dp, contentColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = message, color = contentColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
