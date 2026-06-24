package com.yunus.camasirhane.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunus.camasirhane.ui.theme.*

@Composable
fun TimeSlotChip(
    startTime: String,
    endTime: String,
    isBooked: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isBooked -> androidx.compose.material3.MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
            isSelected -> androidx.compose.material3.MaterialTheme.colorScheme.primary
            else -> androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant
        },
        label = "bgColor"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isBooked -> androidx.compose.material3.MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
            isSelected -> androidx.compose.material3.MaterialTheme.colorScheme.primary
            else -> androidx.compose.material3.MaterialTheme.colorScheme.outline
        },
        label = "borderColor"
    )

    val textColor = when {
        isBooked -> androidx.compose.material3.MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
        isSelected -> androidx.compose.material3.MaterialTheme.colorScheme.onBackground
        else -> androidx.compose.material3.MaterialTheme.colorScheme.onBackground
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = !isBooked, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isBooked) Icons.Default.Block else Icons.Default.AccessTime,
                contentDescription = null,
                tint = if (isBooked) textColor else if (isSelected) textColor else AccentReservation,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$startTime - $endTime",
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
                textAlign = TextAlign.Center
            )
        }
    }
}
