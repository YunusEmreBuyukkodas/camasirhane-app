package com.yunus.camasirhane.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.Air
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.ui.theme.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ReservationItem(
    reservation: Reservation,
    showCancelButton: Boolean = true,
    onCancel: (() -> Unit)? = null,
    onNotAttended: (() -> Unit)? = null,
    onAttend: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("user_prefs", android.content.Context.MODE_PRIVATE) }
    
    var isConfirmed by remember(reservation.id) { 
        mutableStateOf(prefs.getBoolean("confirmed_${reservation.id}", false)) 
    }
    
    DisposableEffect(reservation.id) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
            if (key == "confirmed_${reservation.id}") {
                isConfirmed = sharedPreferences.getBoolean(key, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val machine = Machine.getById(reservation.machineId)
    
    val isTemporallyPast = try {
        val date = LocalDate.parse(reservation.date, DateTimeFormatter.ISO_LOCAL_DATE)
        val endTime = LocalTime.parse(reservation.endTime)
        date.isBefore(LocalDate.now()) || (date == LocalDate.now() && LocalTime.now().isAfter(endTime))
    } catch (e: Exception) { false }

    val isActuallyActive = reservation.status == "active" && (!isTemporallyPast || reservation.immediate)
    val isLive = isActuallyActive || reservation.status == "finished"
    val isExpiredReservation = reservation.status == "active" && isTemporallyPast && !reservation.immediate
    val isDimmed = reservation.status == "cancelled" || reservation.status == "not_attended" || reservation.status == "early_started" || isExpiredReservation

    val isNear = try {
        val date = LocalDate.parse(reservation.date, DateTimeFormatter.ISO_LOCAL_DATE)
        val startTime = LocalTime.parse(reservation.startTime)
        val now = LocalTime.now()
        date == LocalDate.now() && java.time.temporal.ChronoUnit.MINUTES.between(now, startTime) in -60..60
    } catch (e: Exception) { false }

    Card(
        modifier = Modifier.fillMaxWidth().neumorphic(cornerRadius = 16.dp, isPressed = !isLive),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDimmed) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(
            1.dp,
            if (isDimmed) MaterialTheme.colorScheme.outline.copy(alpha = 0.3f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Makine ikonu
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = if (isLive) listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f))
                            else listOf(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f), MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
                        )
                    ).neumorphic(cornerRadius = 12.dp, isPressed = true),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (machine?.type == com.yunus.camasirhane.data.model.MachineType.DRYING) Icons.Default.Air else Icons.Default.LocalLaundryService,
                    contentDescription = null,
                    tint = if (isLive) AccentReservation else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = machine?.name ?: "Makine ${reservation.machineId}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = if (isDimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
                )
                
                if (isLive) {
                    val isImmediate = reservation.immediate
                    val tagText = if (isImmediate) "⚡ ELLE BAŞLATILDI (ÇALIŞIYOR)" else "📅 OLUŞTURULAN RANDEVU"
                    val tagColor = if (isImmediate) MaterialTheme.colorScheme.tertiary else AccentReservation
                    
                    Text(
                        text = tagText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tagColor,
                        modifier = Modifier
                            .padding(top = 2.dp, bottom = 4.dp)
                            .background(tagColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.height(2.dp))
                }

                val formattedDate = try {
                    val date = LocalDate.parse(reservation.date, DateTimeFormatter.ISO_LOCAL_DATE)
                    date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy EEEE", Locale("tr", "TR")))
                } catch (e: Exception) { reservation.date }

                Text(
                    text = formattedDate,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Süre gösterimi: anlık kullanım için gerçek süreyi hesapla
                val timeDisplay = "${reservation.startTime} - ${reservation.endTime}"
                val durationText = if (reservation.immediate && reservation.startTimeMillis > 0 && reservation.updatedAtMillis > 0) {
                    val usedMillis = reservation.updatedAtMillis - reservation.startTimeMillis
                    val usedMin = usedMillis / 60000
                    val usedSec = (usedMillis % 60000) / 1000
                    if (usedMin > 0) " ($usedMin dk)" else " (${usedSec} sn)"
                } else ""

                Text(
                    text = timeDisplay + durationText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDimmed) MaterialTheme.colorScheme.onSurfaceVariant else AccentReservation
                )
            }

            if (showCancelButton && onCancel != null) {
                if (isActuallyActive) {
                    if (!reservation.immediate && isNear && onAttend != null && onNotAttended != null) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.width(IntrinsicSize.Max)
                        ) {
                            if (!isConfirmed) {
                                Button(
                                    onClick = {
                                        prefs.edit().putBoolean("confirmed_${reservation.id}", true).apply()
                                        onAttend?.invoke()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp).fillMaxWidth()
                                ) {
                                    Text(text = "Gideceğim", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            } else {
                                Text(
                                    text = "✅ Katılım Onaylandı", 
                                    fontSize = 11.sp, 
                                    fontWeight = FontWeight.Bold, 
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(bottom = 6.dp).align(Alignment.CenterHorizontally)
                                )
                            }
                            Button(
                                onClick = onNotAttended,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp).fillMaxWidth()
                            ) {
                                Text(text = "Gidemeyeceğim", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    } else if (reservation.immediate) {
                        Button(
                            onClick = onCancel,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(text = "Durdur", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onCancel,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(text = "İptal Et", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (reservation.status == "finished") {
                    Button(
                        onClick = onCancel,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(text = "Boşalt", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!isLive && !showCancelButton) {
                val (statusText, statusColor) = when (reservation.status) {
                    "cancelled" -> (if (reservation.immediate) "Yarım Kaldı" else "Randevu İptali") to MaterialTheme.colorScheme.error
                    "completed" -> (if (reservation.immediate) "Makine Boşaltıldı" else "Randevu Başarıyla Tamamlandı") to MaterialTheme.colorScheme.tertiary
                    "not_attended" -> "Randevuya Gidilmedi" to MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    "early_started" -> "Randevu Önceden Başlatıldı" to MaterialTheme.colorScheme.primary
                    else -> (if (!reservation.immediate && isTemporallyPast) "Randevuya Gidilmedi" else "Geçmiş") to (if (!reservation.immediate && isTemporallyPast) MaterialTheme.colorScheme.error.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    color = statusColor,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
