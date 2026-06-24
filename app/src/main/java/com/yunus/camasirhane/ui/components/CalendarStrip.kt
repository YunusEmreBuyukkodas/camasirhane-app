package com.yunus.camasirhane.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunus.camasirhane.ui.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CalendarStrip(
    dates: List<LocalDate>,
    selectedDateIndex: Int,
    onDateSelected: (Int) -> Unit
) {
    val listState = rememberLazyListState()

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp)
    ) {
        itemsIndexed(dates) { index, date ->
            val isSelected = index == selectedDateIndex
            CalendarItem(
                date = date,
                isSelected = isSelected,
                isToday = index == 0,
                isTomorrow = index == 1,
                onClick = { onDateSelected(index) }
            )
        }
    }
}

@Composable
private fun CalendarItem(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    isTomorrow: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) AccentPastelBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        label = "bgColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
        label = "contentColor"
    )
    val width by animateDpAsState(
        targetValue = if (isSelected) 75.dp else 65.dp,
        label = "width"
    )

    Column(
        modifier = Modifier
            .width(width)
            .height(95.dp)
            .neumorphic(cornerRadius = 20.dp, isPressed = isSelected)
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = date.format(DateTimeFormatter.ofPattern("EEE", Locale("tr"))).uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = contentColor.copy(alpha = 0.7f),
            letterSpacing = 1.sp
        )

        Text(
            text = date.dayOfMonth.toString(),
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = contentColor
        )

        val subText = when {
            isToday -> "BUGÜN"
            isTomorrow -> "YARIN"
            else -> date.format(DateTimeFormatter.ofPattern("MMM", Locale("tr"))).uppercase()
        }

        Text(
            text = subText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = if (isSelected) Color.White.copy(alpha = 0.9f) else AccentReservation
        )
    }
}
