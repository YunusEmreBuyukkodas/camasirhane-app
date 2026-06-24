package com.yunus.camasirhane.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunus.camasirhane.data.model.Machine
import com.yunus.camasirhane.data.model.MachineType
import com.yunus.camasirhane.data.model.Reservation
import com.yunus.camasirhane.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun MachineCard(
    machine: Machine,
    activeUser: Reservation? = null,
    currentUserName: String = "",
    upcomingReservation: Reservation? = null,
    onStartNowClick: () -> Unit,
    onReserveClick: () -> Unit,
    onStopClick: (String) -> Unit = {},
    onDetailClick: (Reservation) -> Unit = {},
    onScheduleClick: (Int) -> Unit = {}
) {
    val isOccupied = activeUser != null
    val isMyMachine = activeUser?.userName == currentUserName
    val hasUpcomingRes = upcomingReservation != null
    val isMyReservation = upcomingReservation?.userName == currentUserName
    val isDark = LocalThemeIsDark.current

    val actionButtonBg = if (isDark) AccentDarkButton else AccentLightButton
    val reserveButtonBg = AccentReservation

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = (isOccupied && !isMyMachine) || (hasUpcomingRes && !isMyReservation)
            ) {
                if (activeUser != null) onDetailClick(activeUser)
                else if (upcomingReservation != null) onDetailClick(upcomingReservation)
            }
    ) {
        var remainingTimeText by remember(activeUser, isOccupied) { mutableStateOf("") }
        var isFinished by remember(activeUser, isOccupied) { mutableStateOf(activeUser?.status == "finished") }

        LaunchedEffect(activeUser, isOccupied) {
            if (activeUser?.status == "finished") {
                isFinished = true
                remainingTimeText = "Süre bitti"
                return@LaunchedEffect
            }
            
            if (isOccupied && activeUser != null && activeUser.startTimeMillis > 0) {
                val total = activeUser.durationMinutes * 60 * 1000L
                val initialElapsed = System.currentTimeMillis() - activeUser.startTimeMillis
                // Cihaz saat farkını telafi et: kalan süreyi hesapla, ama seçilen süreden fazla gösterme
                val initialRemaining = (total - initialElapsed).coerceIn(0L, total)
                val localStartTime = System.currentTimeMillis()

                if (initialRemaining <= 0L) {
                    remainingTimeText = "Süre bitti"
                    isFinished = true
                } else {
                    while (true) {
                        val localElapsed = System.currentTimeMillis() - localStartTime
                        val remMillis = initialRemaining - localElapsed

                        if (remMillis > 0) {
                            val h = remMillis / 3600000
                            val m = (remMillis % 3600000) / 60000
                            val s = (remMillis % 60000) / 1000
                            remainingTimeText = String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d kaldı", h, m, s)
                            isFinished = false
                        } else {
                            remainingTimeText = "Süre bitti"
                            isFinished = true
                            break
                        }
                        delay(1000L)
                    }
                }
            } else {
                remainingTimeText = ""
                isFinished = false
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                .neumorphic(cornerRadius = 20.dp)
                .padding(20.dp)
        ) {
            // Top Section (Icon + Info)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val iconColor = when {
                    isOccupied -> AccentPastelPink
                    machine.type == MachineType.DRYING -> AccentHeat
                    else -> AccentDeepBlue
                }

                // Machine icon with status color
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .neumorphic(cornerRadius = 16.dp, isPressed = true)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (machine.type == MachineType.WASHING)
                            Icons.Default.LocalLaundryService else Icons.Default.Air,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = machine.name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isOccupied) {
                            Text(
                                text = if (isFinished) "Boşaltılmalı" else "Meşgul",
                                color = AccentPastelPink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (remainingTimeText.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(remainingTimeText, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        } else if (hasUpcomingRes) {
                            val isInWindow = kotlin.runCatching {
                                val start = java.time.LocalTime.parse(upcomingReservation!!.startTime)
                                val end = java.time.LocalTime.parse(upcomingReservation.endTime)
                                val now = java.time.LocalTime.now()
                                now.isAfter(start) && now.isBefore(end)
                            }.getOrDefault(false)

                            if (isMyReservation) {
                                if (isInWindow) {
                                    Text("🟢 Randevu saatiniz geldi!", color = AccentPastelGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text("Lütfen makineyi başlatınız", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                } else {
                                    Text("Randevunuz Var", color = AccentReservation, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "${upcomingReservation?.startTime} - ${upcomingReservation?.endTime}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                            } else {
                                Text("Randevulu", color = Color(0xFFFF9800), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.width(6.dp))
                                val resFirstName = upcomingReservation?.userName?.split(" ")?.firstOrNull() ?: ""
                                Text(
                                    "$resFirstName • ${upcomingReservation?.startTime} - ${upcomingReservation?.endTime}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                        } else {
                            Text("Müsait", color = AccentPastelGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // "Kullanan bilgisi için tıklayın" uyarısı
                    if ((isOccupied && !isMyMachine) || (hasUpcomingRes && !isMyReservation)) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isOccupied) "ℹ️ Kullanan bilgisi için tıklayın" else "ℹ️ Randevu bilgisi için tıklayın",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            fontSize = 11.sp
                        )
                    }
                    
                    // Her durumda gösterilecek randevu takvimi linki
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onScheduleClick(machine.id) },
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                        contentPadding = PaddingValues(0.dp),
                        border = BorderStroke(1.dp, AccentReservation.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentReservation)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Makine Takvimini İncele", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bottom Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // START/STOP Button with press animation
                val startInteraction = remember { MutableInteractionSource() }
                val isStartPressed by startInteraction.collectIsPressedAsState()
                val startScale by animateFloatAsState(
                    targetValue = if (isStartPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "startScale"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .scale(startScale)
                        .background(
                            when {
                                !isOccupied && !hasUpcomingRes -> AccentPastelGreen
                                !isOccupied && hasUpcomingRes && isMyReservation -> AccentPastelGreen
                                !isOccupied && hasUpcomingRes && !isMyReservation -> actionButtonBg
                                isMyMachine && isFinished -> Color(0xFFFFC107) // Sarı - Boşalt
                                isMyMachine -> AccentPastelPink.copy(alpha = 0.2f)
                                else -> actionButtonBg
                            },
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(
                            interactionSource = startInteraction,
                            indication = null,
                            enabled = (!isOccupied && (!hasUpcomingRes || isMyReservation)) || isMyMachine
                        ) {
                            if (isMyMachine) onStopClick(activeUser!!.id)
                            else if (!isOccupied) onStartNowClick()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when {
                                !isOccupied -> Icons.Default.PlayArrow
                                isMyMachine && isFinished -> Icons.Default.Done
                                isMyMachine -> Icons.Default.Stop
                                else -> Icons.Default.PlayArrow
                            },
                            contentDescription = null,
                            tint = if (!isOccupied) Color.White
                                   else if (isMyMachine && isFinished) Color(0xFF3E2723)
                                   else if (isMyMachine) AccentPastelPink 
                                   else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                isMyMachine && isFinished -> "BOŞALT"
                                isMyMachine -> "DURDUR"
                                isOccupied -> "MEŞGUL"
                                hasUpcomingRes && !isMyReservation -> "RANDEVULU"
                                else -> "BAŞLAT"
                            },
                            color = when {
                                !isOccupied && (!hasUpcomingRes || isMyReservation) -> Color.White
                                isMyMachine && isFinished -> Color(0xFF3E2723)
                                isMyMachine -> AccentPastelPink
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // RESERVE Button with press animation
                val reserveInteraction = remember { MutableInteractionSource() }
                val isReservePressed by reserveInteraction.collectIsPressedAsState()
                val reserveScale by animateFloatAsState(
                    targetValue = if (isReservePressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "reserveScale"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .scale(reserveScale)
                        .background(reserveButtonBg, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = reserveInteraction,
                            indication = null
                        ) { onReserveClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "RANDEVU",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
