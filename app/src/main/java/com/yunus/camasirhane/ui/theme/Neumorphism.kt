package com.yunus.camasirhane.ui.theme

import android.graphics.BlurMaskFilter
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Creates a neumorphic soft-UI shadow effect that adapts to Light/Dark mode.
 * Light shadows go top-left, dark shadows go bottom-right.
 */
fun Modifier.neumorphic(
    cornerRadius: Dp = 16.dp,
    lightShadowColor: Color? = null,
    darkShadowColor: Color? = null,
    blurRadius: Dp = 10.dp,
    offset: Dp = 5.dp,
    isPressed: Boolean = false
): Modifier = composed {
    val isDark = LocalThemeIsDark.current

    // Adaptive shadow colors based on current theme
    val actualLightShadow = lightShadowColor ?: if (isDark) DarkShadowLight else LightShadowLight
    val actualDarkShadow = darkShadowColor ?: if (isDark) DarkShadowDark else LightShadowDark

    this.drawBehind {
        if (isPressed) {
            // Pressed state: no outer shadows (inset effect)
            return@drawBehind
        }

        val cornerRadiusPx = cornerRadius.toPx()
        val blurRadiusPx = blurRadius.toPx()
        val offsetPx = offset.toPx()

        val paintLight = Paint().apply {
            color = actualLightShadow
            asFrameworkPaint().maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
        }

        val paintDark = Paint().apply {
            color = actualDarkShadow
            asFrameworkPaint().maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
        }

        drawIntoCanvas { canvas ->
            val width = size.width
            val height = size.height

            // Dark Shadow (Bottom-Right)
            canvas.translate(offsetPx, offsetPx)
            canvas.drawRoundRect(0f, 0f, width, height, cornerRadiusPx, cornerRadiusPx, paintDark)
            canvas.translate(-offsetPx, -offsetPx)

            // Light Shadow (Top-Left)
            canvas.translate(-offsetPx, -offsetPx)
            canvas.drawRoundRect(0f, 0f, width, height, cornerRadiusPx, cornerRadiusPx, paintLight)
            canvas.translate(offsetPx, offsetPx)
        }
    }
}
