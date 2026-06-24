package com.yunus.camasirhane.feature.reservation

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunus.camasirhane.ui.components.ReservationItem
import com.yunus.camasirhane.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyReservationsScreen(
    onBack: () -> Unit,
    viewModel: MyReservationsViewModel = viewModel()
) {
    val upcomingReservations by viewModel.upcomingReservations.collectAsStateWithLifecycle(initialValue = emptyList())
    val usedReservations by viewModel.usedReservations.collectAsStateWithLifecycle(initialValue = emptyList())
    val pastReservations by viewModel.pastReservations.collectAsStateWithLifecycle(initialValue = emptyList())
    val cancelMessage by viewModel.cancelMessage.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }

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
                "Randevularım",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            // Tab bar
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = AccentReservation,
                indicator = { tabPositions ->
                    if (selectedTab < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = AccentReservation
                        )
                    }
                },
                divider = {}
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            text = "Kullanılan (${usedReservations.size})",
                            fontWeight = FontWeight.Bold,
                            color = if (selectedTab == 0) AccentReservation else MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            text = "Yaklaşan (${upcomingReservations.size})",
                            fontWeight = FontWeight.Bold,
                            color = if (selectedTab == 1) AccentReservation else MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Text(
                            text = "Geçmiş (${pastReservations.size})",
                            fontWeight = FontWeight.Bold,
                            color = if (selectedTab == 2) AccentReservation else MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp
                        )
                    }
                )
            }

            // Mesaj Alanı
            AnimatedVisibility(visible = cancelMessage != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                        .neumorphic(cornerRadius = 12.dp, isPressed = true),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = cancelMessage ?: "",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
                LaunchedEffect(cancelMessage) {
                    kotlinx.coroutines.delay(2000)
                    viewModel.clearMessage()
                }
            }

            val displayList = when (selectedTab) {
                0 -> usedReservations
                1 -> upcomingReservations
                else -> pastReservations
            }

            val emptyMessage = when (selectedTab) {
                0 -> "Şu an kullanılan makineniz yok"
                1 -> "Yaklaşan randevunuz yok"
                else -> "Geçmiş randevunuz yok"
            }
            
            val emptyIcon = when (selectedTab) {
                0 -> Icons.Default.LocalLaundryService
                1 -> Icons.Default.EventBusy
                else -> Icons.Default.History
            }

            if (displayList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = emptyIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = emptyMessage,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp)
                ) {
                    items(displayList, key = { it.id }) { reservation ->
                        ReservationItem(
                            reservation = reservation,
                            showCancelButton = selectedTab == 0 || selectedTab == 1,
                            onCancel = {
                                viewModel.cancelReservation(reservation)
                            },
                            onNotAttended = {
                                viewModel.notAttendedReservation(reservation)
                            },
                            onAttend = {
                                viewModel.attendReservation(reservation)
                            }
                        )
                    }
                }
            }
        }
    }
}
