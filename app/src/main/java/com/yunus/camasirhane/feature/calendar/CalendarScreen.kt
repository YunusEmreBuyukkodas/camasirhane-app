package com.yunus.camasirhane.feature.calendar

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yunus.camasirhane.LaundryApp
import com.yunus.camasirhane.ui.components.ReservationItem
import com.yunus.camasirhane.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as LaundryApp
    val prefs = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
    val roomNumber = prefs.getString("room_number", "") ?: ""
    val userName = prefs.getString("user_name", "") ?: ""

    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(LocalDate.now()) }

    val reservationDates by app.repository.getReservationDates(roomNumber)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val selectedDateStr = selectedDate?.format(DateTimeFormatter.ISO_LOCAL_DATE)
    val selectedDateReservationsFlow = remember(selectedDateStr) {
        selectedDateStr?.let { app.repository.getReservationsByDate(it) }
    }
    val selectedDateReservations = selectedDateReservationsFlow?.let {
        it.collectAsStateWithLifecycle(initialValue = emptyList()).value
    } ?: emptyList()
    
    // Gizlilik: Kendi randevularımızı ve başkalarınını ayır
    val myReservations = selectedDateReservations.filter { it.userName == userName }
    val othersReservations = selectedDateReservations.filter { it.userName != userName }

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
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                "Takvim",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Ay navigasyonu
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val canGoBack = currentMonth.isAfter(YearMonth.now())
                    IconButton(
                        onClick = { if (canGoBack) currentMonth = currentMonth.minusMonths(1) },
                        enabled = canGoBack
                    ) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Önceki Ay", tint = if (canGoBack) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                    }
                    Text(
                        text = "${currentMonth.month.getDisplayName(TextStyle.FULL, Locale("tr")).replaceFirstChar { it.uppercase() }} ${currentMonth.year}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Sonraki Ay", tint = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }

            // Gün başlıkları
            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    val days = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
                    days.forEach { day ->
                        Text(
                            text = day,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Takvim grid
            item {
                val firstDay = currentMonth.atDay(1)
                val daysInMonth = currentMonth.lengthOfMonth()
                val startDayOfWeek = firstDay.dayOfWeek.value - 1

                val totalCells = startDayOfWeek + daysInMonth
                val rows = (totalCells + 6) / 7

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in 0 until rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (col in 0..6) {
                                val cellIndex = row * 7 + col
                                val dayNumber = cellIndex - startDayOfWeek + 1

                                if (dayNumber in 1..daysInMonth) {
                                    val date = currentMonth.atDay(dayNumber)
                                    val dStr = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
                                    val hasReservation = reservationDates.contains(dStr)
                                    val isToday = date == LocalDate.now()
                                    val isSelected = date == selectedDate

                                    val isPast = date.isBefore(LocalDate.now())

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .neumorphic(cornerRadius = 12.dp, isPressed = !isSelected)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                when {
                                                    isSelected -> MaterialTheme.colorScheme.primary
                                                    isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                                    isPast -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            )
                                            .clickable(enabled = !isPast) { selectedDate = date },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "$dayNumber",
                                                fontSize = 14.sp,
                                                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.background
                                                else if (isToday) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onBackground
                                            )
                                            if (hasReservation) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isSelected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.secondary
                                                        )
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Seçili günün randevuları
            if (selectedDate != null) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "📋 ${selectedDate!!.format(DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale("tr")))}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (selectedDateReservations.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth().neumorphic(cornerRadius = 16.dp, isPressed = true),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Bu tarihte randevu yok",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                } else {
                    // Kendi randevularım tam detaylı
                    items(myReservations) { reservation ->
                        ReservationItem(
                            reservation = reservation,
                            showCancelButton = false
                        )
                    }
                    // Başkalarının randevuları gizli (sadece zaman bilgisi)
                    items(othersReservations) { reservation ->
                        val machine = com.yunus.camasirhane.data.model.Machine.getById(reservation.machineId)
                        Card(
                            modifier = Modifier.fillMaxWidth().neumorphic(cornerRadius = 16.dp, isPressed = true),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = machine?.name ?: "Makine ${reservation.machineId}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${reservation.startTime} - ${reservation.endTime}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "DOLU",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
