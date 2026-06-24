package com.yunus.camasirhane.feature.reservation

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.ui.components.*
import com.yunus.camasirhane.ui.theme.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationScreen(
    machineId: Int,
    onBack: () -> Unit,
    onReservationCreated: () -> Unit,
    viewModel: ReservationViewModel = viewModel()
) {
    var selectedMachineId by remember { mutableIntStateOf(machineId) }
    val machine = Machine.getById(selectedMachineId)
    val machineType = machine?.type
    val sameMachines = remember(machineType) {
        Machine.ALL_MACHINES.filter { it.type == machineType }
    }
    val bookedSlots by viewModel.bookedSlots.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isSuccess by viewModel.isSuccess.collectAsStateWithLifecycle()
    val foundSlot by viewModel.foundSlot.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val isCreating by viewModel.isCreating.collectAsStateWithLifecycle()

    var showFastSearchDialog by remember { mutableStateOf(false) }
    var searchDuration by remember { mutableIntStateOf(40) }

    val dates = remember { (0..6).map { LocalDate.now().plusDays(it.toLong()) } }
    var selectedDateIndex by remember { mutableIntStateOf(0) }
    var expandedHour by remember { mutableStateOf<Int?>(null) }
    val selectedSlots = remember { mutableStateListOf<Pair<String, String>>() }

    // Reaktif saat: her dakika güncellenir, geçmiş saatler otomatik filtrelenir
    var currentMinute by remember { mutableIntStateOf(LocalTime.now().hour * 60 + LocalTime.now().minute) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L) // 30 saniyede bir kontrol
            currentMinute = LocalTime.now().hour * 60 + LocalTime.now().minute
        }
    }

    val selectedDate = dates[selectedDateIndex]
    val dateStr = selectedDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
    val isToday = selectedDateIndex == 0

    // Makine veya tarih değiştiğinde slot'ları yenile
    LaunchedEffect(selectedMachineId, selectedDateIndex) {
        selectedSlots.clear()
        expandedHour = null
        viewModel.loadBookedSlots(selectedMachineId, dateStr)
    }

    LaunchedEffect(isSuccess) {
        if (isSuccess) {
            kotlinx.coroutines.delay(1000)
            onReservationCreated()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Inline header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = MaterialTheme.colorScheme.onBackground)
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    "Randevu Oluştur",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            
            IconButton(
                onClick = { showFastSearchDialog = true },
                modifier = Modifier
                    .background(AccentReservation.copy(alpha = 0.1f), CircleShape)
                    .padding(4.dp)
            ) {
                Icon(Icons.Default.Search, "En Yakın Randevu", tint = AccentReservation)
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Makine Seçici
                item {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (machineType == com.yunus.camasirhane.data.model.MachineType.WASHING) Icons.Default.LocalLaundryService else Icons.Default.Air,
                                contentDescription = null,
                                tint = AccentReservation,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Makine Seçin",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(sameMachines.size) { index ->
                                val m = sameMachines[index]
                                val isSelected = m.id == selectedMachineId
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedMachineId = m.id },
                                    label = {
                                        Text(
                                            m.name,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 14.sp
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentReservation.copy(alpha = 0.15f),
                                        selectedLabelColor = AccentReservation,
                                        selectedLeadingIconColor = AccentReservation
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                        selectedBorderColor = AccentReservation.copy(alpha = 0.5f),
                                        enabled = true,
                                        selected = isSelected
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }

                // Date Selection
                item {
                    SectionHeader(title = "Tarih Seçin", icon = Icons.Default.CalendarToday)
                    CalendarStrip(
                        dates = dates,
                        selectedDateIndex = selectedDateIndex,
                        onDateSelected = { selectedDateIndex = it }
                    )
                }

                // Hour Selection (LazyRow)
                item {
                    SectionHeader(title = "Saat Dilimi", icon = Icons.Default.Schedule)
                    
                    // currentMinute'e bağımlılık ekle: geçmiş saatler reaktif olarak filtrelenir
                    val filteredHours = remember(currentMinute, isToday, bookedSlots) {
                        if (isToday) {
                            val nowTime = LocalTime.of(currentMinute / 60, currentMinute % 60)
                            Reservation.HOURS.filter { hour ->
                                // Bu saatte en az bir slot'un başlangıç zamanı henüz geçmemiş olmalı
                                val slots = Reservation.getSlotsForHour(hour)
                                slots.any { (start, _) ->
                                    val slotStart = LocalTime.parse(start)
                                    slotStart.isAfter(nowTime)
                                }
                            }
                        } else {
                            Reservation.HOURS
                        }
                    }
                    
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(filteredHours) { hour ->
                            val isSelected = expandedHour == hour
                            val slots = Reservation.getSlotsForHour(hour)
                            val allBooked = slots.all { (start, end) -> viewModel.isSlotBooked(start, end) }
                            val hasAnyBooked = slots.any { (start, end) -> viewModel.isSlotBooked(start, end) }
                            
                            HourChip(
                                hour = hour,
                                isSelected = isSelected,
                                isFullyBooked = allBooked,
                                hasAnyBooked = hasAnyBooked,
                                onClick = { 
                                    if (!allBooked) {
                                        expandedHour = if (isSelected) null else hour
                                    }
                                }
                            )
                        }
                    }
                }

                // Minute Grid
                item {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = expandedHour != null,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            SectionHeader(title = "${expandedHour}:00 Dilimindeki Slotlar", icon = Icons.Default.Timer)
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            val slots = expandedHour?.let { hour ->
                                Reservation.getSlotsForHour(hour).filter { (start, end) ->
                                    if (isToday) {
                                        // Slot'un başlangıç zamanı geçmişse tamamen gizle
                                        val slotStart = LocalTime.parse(start)
                                        val nowTime = LocalTime.of(currentMinute / 60, currentMinute % 60)
                                        slotStart.isAfter(nowTime)
                                    } else true
                                }
                            } ?: emptyList()
                            
                            // Use FlowRow or custom grid since LazyVerticalGrid inside LazyColumn is problematic
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                slots.chunked(3).forEach { rowSlots ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rowSlots.forEach { slot ->
                                            val (start, end) = slot
                                            val isBooked = viewModel.isSlotBooked(start, end)
                                            val isSelected = selectedSlots.contains(slot)
                                            
                                            TimeSlotChip(
                                                startTime = start,
                                                endTime = end,
                                                isBooked = isBooked,
                                                isSelected = isSelected,
                                                onClick = { 
                                                    if (!isBooked) {
                                                        if (isSelected) {
                                                            selectedSlots.remove(slot)
                                                        } else {
                                                            // Ardışıklık kontrolü: seçili slotlarla bitişik mi?
                                                            if (selectedSlots.isEmpty()) {
                                                                selectedSlots.add(slot)
                                                            } else {
                                                                val canAdd = selectedSlots.any { existing ->
                                                                    existing.second == start || existing.first == end
                                                                }
                                                                if (canAdd) {
                                                                    selectedSlots.add(slot)
                                                                }
                                                                // Bitişik değilse sessizce ekleme (kullanıcı zaten görsel olarak anlıyor)
                                                            }
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        // Fill remaining space if row isn't full
                                        if (rowSlots.size < 3) {
                                            repeat(3 - rowSlots.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Error/Success Message
                item {
                    message?.let {
                        val color = if (isSuccess) AccentReservation else MaterialTheme.colorScheme.error
                        Text(
                            text = it,
                            color = color,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        )
                    }
                }
                
                item { Spacer(modifier = Modifier.height(100.dp)) }
            }

            // Bottom Confirmation Button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                val hasSelection = selectedSlots.isNotEmpty()
                val MIN_SLOTS = 2 // Minimum 20 dakika (2 x 10dk slot)
                val hasEnoughSlots = selectedSlots.size >= MIN_SLOTS
                
                Column {
                    // Minimum slot uyarısı
                    if (hasSelection && !hasEnoughSlots) {
                        Text(
                            text = "⚠️ Minimum ${MIN_SLOTS * 10} dakikalık randevu alabilirsiniz (${MIN_SLOTS - selectedSlots.size} slot daha seçin)",
                            color = Color(0xFFFF9800),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )
                    }
                    
                    Button(
                        onClick = {
                            if (hasSelection && hasEnoughSlots) {
                                val finalStart = selectedSlots.minOf { it.first }
                                val finalEnd = selectedSlots.maxOf { it.second }
                                viewModel.createReservation(selectedMachineId, dateStr, finalStart, finalEnd)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .neumorphic(cornerRadius = 18.dp, isPressed = isSuccess),
                        enabled = hasSelection && hasEnoughSlots && !isSuccess && !isCreating,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            disabledContainerColor = AccentPastelBlue.copy(alpha = 0.2f)
                        ),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (hasSelection && hasEnoughSlots && !isSuccess) {
                                        Brush.linearGradient(listOf(AccentPastelBlue, AccentPurple))
                                    } else {
                                        Brush.linearGradient(listOf(Color.Gray.copy(0.3f), Color.Gray.copy(0.2f)))
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSuccess) {
                                    Icon(Icons.Default.Check, null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Randevu Alındı!", fontWeight = FontWeight.ExtraBold, color = Color.White)
                                } else if (isCreating) {
                                    androidx.compose.material3.CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Oluşturuluyor...", fontWeight = FontWeight.ExtraBold, color = Color.White)
                                } else {
                                    Text(
                                        text = "RANDEVUYU ONAYLA",
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.5.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFastSearchDialog && machineType != null) {
        AlertDialog(
            onDismissRequest = { 
                showFastSearchDialog = false 
                viewModel.clearFoundSlot()
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FlashOn, null, tint = AccentReservation)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Hızlı Randevu Bul", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column {
                    if (foundSlot == null && !isSearching) {
                        Text("Size en uygun zaman dilimini sistem otomatik bulsun. Lütfen süreyi seçin:", fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val durations = listOf(20, 30, 40, 50, 60, 90, 120, 150, 180, 210, 240, 300)
                            durations.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { min ->
                                        FilterChip(
                                            selected = searchDuration == min,
                                            onClick = { searchDuration = min },
                                            label = { 
                                                val text = if (min < 60) "$min dk" else {
                                                    val h = min / 60
                                                    val m = min % 60
                                                    if (m == 0) "$h sa" else "${h}s ${m}d"
                                                }
                                                Text(text, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) 
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size < 3) {
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    } else if (isSearching) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = AccentReservation)
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Uygun boşluk aranıyor...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else if (foundSlot != null) {
                        val slot = foundSlot!!
                        Card(
                            colors = CardDefaults.cardColors(containerColor = AccentPastelBlue.copy(alpha = 0.15f)),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Şu randevu bulundu:", fontWeight = FontWeight.Bold, color = AccentReservation)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Makine: ${slot.machine.name}")
                                Text("Tarih: ${slot.date}")
                                Text("Saat: ${slot.startTime} - ${slot.endTime}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (foundSlot == null && !isSearching) {
                    Button(
                        onClick = { viewModel.findEarliestAvailableSlot(machineType, searchDuration) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentReservation)
                    ) {
                        Text("Ara")
                    }
                } else if (foundSlot != null) {
                    Button(
                        onClick = {
                            val s = foundSlot!!
                            viewModel.createReservation(s.machine.id, s.date, s.startTime, s.endTime)
                            showFastSearchDialog = false
                            viewModel.clearFoundSlot()
                        },
                        enabled = !isCreating,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentReservation)
                    ) {
                        if (isCreating) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Randevuyu Onayla")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { 
                    showFastSearchDialog = false 
                    viewModel.clearFoundSlot()
                }) {
                    Text("İptal", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
    }
}

@Composable
fun SectionHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        Icon(icon, null, modifier = Modifier.size(18.dp), tint = AccentReservation)
        Spacer(modifier = Modifier.width(8.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
fun HourChip(
    hour: Int,
    isSelected: Boolean,
    isFullyBooked: Boolean,
    hasAnyBooked: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(if (isSelected) AccentPastelBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    val textColor = if (isSelected) Color.White else if (isFullyBooked) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(width = 90.dp, height = 48.dp)
            .neumorphic(cornerRadius = 12.dp, isPressed = isSelected),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        enabled = !isFullyBooked
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = String.format(Locale.US, "%02d:00", hour),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = textColor
                )
                if (isFullyBooked) {
                    Text("DOLU", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AccentReservation)
                } else if (hasAnyBooked) {
                    Text("KISMİ DOLU", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9800))
                }
            }
        }
    }
}
