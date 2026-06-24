package com.yunus.camasirhane

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.yunus.camasirhane.ui.navigation.NavGraph
import com.yunus.camasirhane.ui.theme.CamasirAppTheme
import com.yunus.camasirhane.ui.theme.ThemeState
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // ⚡ Görev yöneticisi (Recents/Task Switcher) için ismi bitişik yap
        val taskDesc = android.app.ActivityManager.TaskDescription(getString(R.string.app_name))
        setTaskDescription(taskDesc)
        setTitle(getString(R.string.app_name))
        
        // Initialize centralized theme system with persistence
        ThemeState.initialize(this)
        
        enableEdgeToEdge()
        
        setContent {
            val isDarkTheme by ThemeState.isDarkTheme.collectAsState()
            val context = LocalContext.current
            
            // New Robust Auth Check
            var isInitializing by remember { mutableStateOf(true) }
            var startDestination by remember { mutableStateOf<com.yunus.camasirhane.ui.navigation.Route?>(null) }

            LaunchedEffect(Unit) {
                val prefs = context.getSharedPreferences("user_prefs", android.content.Context.MODE_PRIVATE)
                val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
                
                kotlinx.coroutines.delay(300) 
                
                val hasLocalUser = !prefs.getString("user_name", null).isNullOrBlank()
                val user = auth.currentUser
                
                if (hasLocalUser && user != null) {
                    var isUserValid = true
                    
                    // 1) Firebase Auth kontrolü
                    try {
                        kotlinx.coroutines.withTimeoutOrNull(5000) {
                            user.reload().await()
                        }
                        if (auth.currentUser == null) isUserValid = false
                    } catch (e: com.google.firebase.auth.FirebaseAuthInvalidUserException) {
                        isUserValid = false
                    } catch (_: Exception) { /* İnternet yok, Firestore'a bak */ }
                    
                    // 2) Firestore users kontrolü (ZORLA SUNUCUDAN, cache'den değil!)
                    if (isUserValid) {
                        val phone = prefs.getString("phone_number", "") ?: ""
                        if (phone.isNotBlank()) {
                            try {
                                val result = kotlinx.coroutines.withTimeoutOrNull(5000) {
                                    com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                        .collection("users")
                                        .whereEqualTo("phoneNumber", phone)
                                        .get(com.google.firebase.firestore.Source.SERVER)
                                        .await()
                                }
                                // result null = timeout (internet yok), geç
                                // result boş = kullanıcı gerçekten silinmiş, çıkış yap
                                if (result != null && result.isEmpty) {
                                    isUserValid = false
                                }
                            } catch (_: Exception) {
                                // İnternet yok, offline modda devam et
                            }
                        }
                    }
                    
                    if (isUserValid) {
                        startDestination = com.yunus.camasirhane.ui.navigation.Route.Home
                    } else {
                        prefs.edit().clear().apply()
                        auth.signOut()
                        startDestination = com.yunus.camasirhane.ui.navigation.Route.Login
                    }
                } else if (hasLocalUser && user == null) {
                    prefs.edit().clear().apply()
                    startDestination = com.yunus.camasirhane.ui.navigation.Route.Login
                } else {
                    startDestination = com.yunus.camasirhane.ui.navigation.Route.Login
                }
                isInitializing = false
            }

            var hasNotificationPermission by remember {
                mutableStateOf(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                    } else true
                )
            }
            
            var showPermissionDialog by remember { mutableStateOf(false) }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { isGranted ->
                    hasNotificationPermission = isGranted
                    showPermissionDialog = false
                }
            )

            // Show rationale or trigger request on startup
            LaunchedEffect(hasNotificationPermission) {
                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    showPermissionDialog = true
                }
            }

            if (showPermissionDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { /* Don't dismiss by clicking outside */ },
                    title = { androidx.compose.material3.Text("Bildirim İzni") },
                    text = { androidx.compose.material3.Text("Makinelerin durumunu takip edebilmek için bu uygulamanın bildirim göndermesine izin vermeniz gerekiyor.") },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        ) {
                            androidx.compose.material3.Text("İzin Ver")
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            CamasirAppTheme(isDarkTheme = isDarkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        if (isInitializing || startDestination == null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            NavGraph(startDestination = startDestination!!)
                        }
                    }
                    
                    // 🌐 İnternet yoksa tüm ekranı kaplayan engelleme katmanı
                    com.yunus.camasirhane.ui.components.NoInternetOverlay()
                }
            }
        }
    }
}
