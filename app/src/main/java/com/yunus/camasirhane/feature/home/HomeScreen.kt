package com.yunus.camasirhane.feature.home

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunus.camasirhane.R
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.ui.components.MachineCard
import com.yunus.camasirhane.ui.components.OccupantDetailDialog
import com.yunus.camasirhane.ui.theme.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onMachineClick: (Int) -> Unit,
    onMyReservationsClick: () -> Unit,
    onCalendarClick: () -> Unit,
    onProfileClick: () -> Unit,
    onLogout: () -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val today = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", java.util.Locale("tr", "TR")))
    
    var selectedMachineId by remember { mutableStateOf<Int?>(null) }
    var selectedOccupant by remember { mutableStateOf<Reservation?>(null) }
    var showUsageDialog by remember { mutableStateOf(false) }
    var showEarlyStartDialog by remember { mutableStateOf(false) }
    var earlyStartReservation by remember { mutableStateOf<Reservation?>(null) }
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var selectedScheduleMachineId by remember { mutableStateOf<Int?>(null) }

    // Periyodik saat kontrolü: 30 sn'de bir recompose tetikler → "Randevulu" durumu otomatik güncellenir
    var currentMinute by remember { mutableLongStateOf(System.currentTimeMillis() / 30000) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            currentMinute = System.currentTimeMillis() / 30000
        }
    }

    val selectedType = if (selectedTabIndex == 0) 
        com.yunus.camasirhane.data.model.MachineType.WASHING 
    else 
        com.yunus.camasirhane.data.model.MachineType.DRYING

    val filteredAllMachines = remember(uiState.machines, selectedTabIndex) {
        uiState.machines.filter { it.type == selectedType }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    
    // Hata mesajlarını Snackbar ile göster
    LaunchedEffect(uiState.error) {
        uiState.error?.let { error ->
            snackbarHostState.showSnackbar(error)
            viewModel.clearError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 20.dp)
    ) {
        // --- FIXED HEADER SECTION ---
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Çamaşırhane Takip",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = today.uppercase(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 📧 E-posta doğrulanmadı uyarı banneri (reaktif kontrol)
        var isEmailVerified by remember { mutableStateOf(
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.isEmailVerified ?: false
        ) }
        // Periyodik olarak yenile + pull-to-refresh'te de güncelle
        LaunchedEffect(uiState.isRefreshing) {
            while (true) {
                val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                user?.reload()?.addOnCompleteListener {
                    isEmailVerified = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.isEmailVerified ?: false
                }
                kotlinx.coroutines.delay(30_000L)
            }
        }
        if (!isEmailVerified) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onProfileClick() },
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFFF3E0),
                border = BorderStroke(1.dp, Color(0xFFFFB74D))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.MarkEmailUnread,
                        contentDescription = null,
                        tint = Color(0xFFE65100),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "E-posta doğrulanmadı",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFFE65100)
                        )
                        Text(
                            "Doğrulamak için buraya dokunun →",
                            fontSize = 12.sp,
                            color = Color(0xFFBF360C)
                        )
                    }
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = Color(0xFFE65100),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Summary Cards
        val availableMachinesCount = remember(filteredAllMachines, uiState.todayReservations) {
            filteredAllMachines.count { machine ->
                val activeRes = uiState.todayReservations.find { res ->
                    res.machineId == machine.id && (
                        res.status == "finished" || (
                            res.status == "active" && (
                                res.immediate || kotlin.runCatching {
                                    val start = java.time.LocalTime.parse(res.startTime)
                                    val end = java.time.LocalTime.parse(res.endTime)
                                    val now = java.time.LocalTime.now()
                                    if (end.isBefore(start)) {
                                        now.isAfter(start) || now.isBefore(end)
                                    } else {
                                        now.isAfter(start) && now.isBefore(end)
                                    }
                                }.getOrDefault(false)
                            )
                        )
                    )
                }
                activeRes == null
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .neumorphic(cornerRadius = 16.dp, isPressed = true)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val totalLabel = if (selectedTabIndex == 0) "TOPLAM YIKAMA" else "TOPLAM KURUTMA"
                    Text(totalLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("${filteredAllMachines.size}", color = if (selectedTabIndex == 0) AccentDeepBlue else AccentHeat, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .neumorphic(cornerRadius = 16.dp, isPressed = true)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val availableLabel = if (selectedTabIndex == 0) "MÜSAİT YIKAMA" else "MÜSAİT KURUTMA"
                    Text(availableLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("$availableMachinesCount", color = AccentPastelGreen, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Tabs
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .neumorphic(
                        cornerRadius = 12.dp,
                        isPressed = selectedTabIndex != 0,
                        offset = 4.dp,
                        blurRadius = 8.dp
                    )
                    .background(
                        if (selectedTabIndex == 0) AccentDeepBlue
                        else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { selectedTabIndex = 0 },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "YIKAMA",
                    color = if (selectedTabIndex == 0) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .neumorphic(
                        cornerRadius = 12.dp,
                        isPressed = selectedTabIndex != 1,
                        offset = 4.dp,
                        blurRadius = 8.dp
                    )
                    .background(
                        if (selectedTabIndex == 1) AccentHeat
                        else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { selectedTabIndex = 1 },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "KURUTMA",
                    color = if (selectedTabIndex == 1) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // --- SCROLLABLE SECTION with Pull-to-Refresh ---
        val pullRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refreshData() },
            modifier = Modifier.weight(1f),
            state = pullRefreshState,
            indicator = {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    modifier = Modifier.align(Alignment.TopCenter),
                    isRefreshing = uiState.isRefreshing,
                    state = pullRefreshState,
                    color = AccentDeepBlue,
                    containerColor = MaterialTheme.colorScheme.surface
                )
            }
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (uiState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally),
                        color = AccentDeepBlue,
                        strokeWidth = 4.dp,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        filteredAllMachines.forEach { machine ->
                            // En öncelikli: Zamanı bitmiş ama boşaltılması beklenen (status == finished)
                            // İkinci: Şu an zaman dilimi içerisinde olan veya anlık başlayan (status == active)
                            val activeRes = uiState.todayReservations.find { res ->
                                res.machineId == machine.id && (
                                    res.status == "finished" || (
                                        res.status == "active" && (
                                            res.immediate || kotlin.runCatching {
                                                val start = java.time.LocalTime.parse(res.startTime)
                                                val end = java.time.LocalTime.parse(res.endTime)
                                                val now = java.time.LocalTime.now()
                                                if (end.isBefore(start)) {
                                                    now.isAfter(start) || now.isBefore(end)
                                                } else {
                                                    now.isAfter(start) && now.isBefore(end)
                                                }
                                            }.getOrDefault(false)
                                        )
                                    )
                                )
                            }

                            // Yaklaşan randevu kontrolü: 15 dakika içindeki planlı randevuları bul
                            // currentMinute bağımlılığı: 30 sn'de bir otomatik güncellenir
                            val upcomingRes = if (activeRes == null) {
                                currentMinute // recompose tetikleyici
                                uiState.todayReservations.filter { res ->
                                    res.machineId == machine.id &&
                                    !res.immediate &&
                                    res.status == "active" &&
                                    kotlin.runCatching {
                                        val start = java.time.LocalTime.parse(res.startTime)
                                        val now = java.time.LocalTime.now()
                                        val minutesUntil = java.time.temporal.ChronoUnit.MINUTES.between(now, start)
                                        minutesUntil in 0..15
                                    }.getOrDefault(false)
                                }.minByOrNull { it.startTime }
                            } else null

                            val isMyUpcoming = upcomingRes?.userName == uiState.userName

                            MachineCard(
                                machine = machine,
                                activeUser = activeRes,
                                currentUserName = uiState.userName,
                                upcomingReservation = upcomingRes,
                                onStartNowClick = {
                                    if (activeRes == null) {
                                        if (upcomingRes != null && isMyUpcoming) {
                                            // Kullanıcının randevusu var
                                            val isInReservationWindow = kotlin.runCatching {
                                                val start = java.time.LocalTime.parse(upcomingRes.startTime)
                                                val end = java.time.LocalTime.parse(upcomingRes.endTime)
                                                val now = java.time.LocalTime.now()
                                                now.isAfter(start) && now.isBefore(end)
                                            }.getOrDefault(false)

                                            if (isInReservationWindow) {
                                                // Randevu zamanı içinde → direkt başlat
                                                viewModel.startReservationUsage(upcomingRes)
                                            } else {
                                                // Randevu zamanından önce → erken başlatma uyarısı
                                                earlyStartReservation = upcomingRes
                                                showEarlyStartDialog = true
                                            }
                                        } else {
                                            selectedMachineId = machine.id
                                            showUsageDialog = true
                                        }
                                    }
                                },
                                onReserveClick = {
                                    onMachineClick(machine.id)
                                },
                                onStopClick = { reservationId ->
                                    viewModel.stopUsage(reservationId)
                                },
                                onDetailClick = { occupant ->
                                    selectedOccupant = occupant
                                },
                                onScheduleClick = {
                                    viewModel.loadMachineSchedule(machine.id)
                                    selectedScheduleMachineId = machine.id
                                }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
        }
    }
    }

    if (showUsageDialog && selectedMachineId != null) {
        val machine = uiState.machines.find { it.id == selectedMachineId }
        val maxMinutes = viewModel.getMaxAvailableMinutes(selectedMachineId!!)
        UsageSelectionDialog(
            machineName = machine?.name ?: "",
            machineType = machine?.type ?: com.yunus.camasirhane.data.model.MachineType.WASHING,
            maxAvailableMinutes = if (maxMinutes < Int.MAX_VALUE) maxMinutes else null,
            onDismiss = { showUsageDialog = false },
            onStartNow = { duration ->
                viewModel.startImmediateUsage(selectedMachineId!!, duration)
                showUsageDialog = false
            }
        )
    }

    // Erken başlatma onay dialogu
    if (showEarlyStartDialog && earlyStartReservation != null) {
        val res = earlyStartReservation!!
        val machineName = com.yunus.camasirhane.data.model.Machine.getById(res.machineId)?.name ?: "Makine"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEarlyStartDialog = false },
            title = { Text("Erken Başlatma", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "$machineName için ${res.startTime} - ${res.endTime} saatleri arasında randevunuz var.\n\n" +
                    "Randevunuzu şimdi erken başlatmak istiyor musunuz?\n\n" +
                    "• Evet → Makine hemen çalışır, randevu slotları serbest kalır.\n" +
                    "• Hayır → Normal randevu zamanınız korunur."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.startReservationUsage(res)
                        showEarlyStartDialog = false
                        earlyStartReservation = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Evet, Başlat")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showEarlyStartDialog = false
                        earlyStartReservation = null
                    }
                ) {
                    Text("Hayır, Bekle")
                }
            }
        )
    }

    if (selectedOccupant != null) {
        OccupantDetailDialog(
            reservation = selectedOccupant!!,
            onDismiss = { selectedOccupant = null },
            onCallClick = { phone ->
                try {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                    context.startActivity(intent)
                } catch (e: Exception) {
                    // Handle failure if no dialer app
                }
            }
        )
    }

    // Veri yüklenirken ekranın üzerinde dönen işaret
    if (selectedScheduleMachineId != null && uiState.isScheduleLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = com.yunus.camasirhane.ui.theme.AccentReservation,
                strokeWidth = 4.dp
            )
        }
    }

    // Veri hazır olduğunda paneli aç
    if (selectedScheduleMachineId != null && !uiState.isScheduleLoading) {
        val machine = uiState.machines.find { it.id == selectedScheduleMachineId }
        val upcomingResList = uiState.machineSchedule

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { 
                selectedScheduleMachineId = null 
                viewModel.clearMachineSchedule()
            },
            title = {
                Text("${machine?.name ?: "Makine"} Gelecek Randevular", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                if (upcomingResList.isEmpty()) {
                    Text("Bu makine için gelecek randevu bulunmuyor.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val grouped = upcomingResList.groupBy { it.date }
                    val expandedDates = remember { mutableStateMapOf<String, Boolean>() }
                    
                    androidx.compose.foundation.lazy.LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)
                    ) {
                        grouped.forEach { (dateStr, items) ->
                            item(key = "header_$dateStr") {
                                val formattedDate = try {
                                    val date = java.time.LocalDate.parse(dateStr, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
                                    date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy EEEE", java.util.Locale("tr", "TR")))
                                } catch (e: Exception) { dateStr }
                                
                                val isExpanded = expandedDates[dateStr] ?: false
                                
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .clickable { expandedDates[dateStr] = !isExpanded },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = formattedDate,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${items.size} randevu",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                            
                            val isExpanded = expandedDates[dateStr] ?: false
                            if (isExpanded) {
                                items(
                                    count = items.size,
                                    key = { index -> items[index].id }
                                ) { index ->
                                    val res = items[index]
                                    Card(
                                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("${res.startTime} - ${res.endTime}", fontWeight = FontWeight.ExtraBold, color = com.yunus.camasirhane.ui.theme.AccentReservation)
                                            val resFirstName = res.userName.split(" ").firstOrNull() ?: ""
                                            Text(resFirstName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { 
                    selectedScheduleMachineId = null 
                    viewModel.clearMachineSchedule()
                }) {
                    Text("Kapat", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
fun UsageSelectionDialog(
    machineName: String,
    machineType: com.yunus.camasirhane.data.model.MachineType,
    maxAvailableMinutes: Int? = null,
    onDismiss: () -> Unit,
    onStartNow: (Int) -> Unit
) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(0) } // Now represents the actual value (0, 10, 20...)
    val totalMinutes = hours * 60 + minutes
    
    val exceedsLimit = maxAvailableMinutes != null && totalMinutes > maxAvailableMinutes
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = machineName,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Kullanım süresini (saat : dakika) olarak belirleyin",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // Süre sınırı uyarısı
                if (maxAvailableMinutes != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val limitH = maxAvailableMinutes / 60
                    val limitM = maxAvailableMinutes % 60
                    val limitText = if (limitH > 0) "${limitH}sa ${limitM}dk" else "${limitM}dk"
                    Text(
                        text = "⚠️ Bu makinede $limitText sonra başka birinin randevusu var",
                        fontSize = 12.sp,
                        color = Color(0xFFFF9800),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WheelPicker(
                        items = (0..5).toList(),
                        initialItem = hours,
                        label = "saat",
                        onItemSelected = { hours = it }
                    )
                    Text(
                        text = ":",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    val minuteOptions = (0..59).toList()
                    WheelPicker(
                        items = minuteOptions,
                        initialItem = minutes,
                        label = "dk",
                        onItemSelected = { minutes = it }
                    )
                }
                
                // Süre aşımı uyarısı
                if (exceedsLimit && totalMinutes > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "❌ Seçilen süre randevuyla çakışıyor!",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
                
                Button(
                    onClick = { if (totalMinutes > 0 && !exceedsLimit) onStartNow(totalMinutes) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = totalMinutes > 0 && !exceedsLimit,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    if (totalMinutes > 0) {
                        val h = totalMinutes / 60
                        val m = totalMinutes % 60
                        Text("Başlat (${String.format("%02d:%02d", h, m)})")
                    } else {
                        Text("Süre Seçin")
                    }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
fun WheelPicker(
    items: List<Int>,
    initialItem: Int,
    label: String,
    onItemSelected: (Int) -> Unit
) {
    val itemHeight = 40.dp
    val visibleItems = 3
    val itemCount = items.size
    // Repeat items many times for circular effect
    val repeatCount = 1000
    val totalItems = itemCount * repeatCount
    val middleStart = (repeatCount / 2) * itemCount + items.indexOf(initialItem)

    val state = rememberLazyListState(initialFirstVisibleItemIndex = middleStart)
    val snappingLayoutCursor = rememberSnapFlingBehavior(lazyListState = state)

    // snapshotFlow ile hem ilk açılışta hem kaydırmada doğru değeri yakala
    LaunchedEffect(Unit) {
        snapshotFlow { state.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                val actualIndex = index % itemCount
                if (actualIndex in items.indices) {
                    onItemSelected(items[actualIndex])
                }
            }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .height(itemHeight * visibleItems)
                .width(60.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            )

            LazyColumn(
                state = state,
                flingBehavior = snappingLayoutCursor,
                contentPadding = PaddingValues(vertical = itemHeight),
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(totalItems) { index ->
                    val actualItem = items[index % itemCount]
                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format("%02d", actualItem),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }
        Text(text = label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
