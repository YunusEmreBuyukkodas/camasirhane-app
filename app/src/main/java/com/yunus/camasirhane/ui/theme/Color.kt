package com.yunus.camasirhane.ui.theme

import androidx.compose.ui.graphics.Color

// ══════════════════════════════════════════════
// 🌙 DEEP MIDNIGHT - Dark Theme Palette
// ══════════════════════════════════════════════
val DarkBackground = Color(0xFF0F0F14)
val DarkSurface = Color(0xFF16161D)
val DarkCard = Color(0xFF1C1C25)
val DarkShadowLight = Color(0xFF22222E)
val DarkShadowDark = Color(0xFF050508)

// ══════════════════════════════════════════════
// ☁️ SOFT CLOUD - Light Theme Palette
// ══════════════════════════════════════════════
val LightBackground = Color(0xFFF2F3F7)
val LightSurface = Color(0xFFE8E9EE)
val LightCard = Color(0xFFDFE0E6)
val LightShadowLight = Color(0xFFFFFFFF)
val LightShadowDark = Color(0xFFBBBCC5)

// ══════════════════════════════════════════════
// 🎨 Accent Colors (Shared across themes)
// ══════════════════════════════════════════════
val AccentPastelBlue = Color(0xFF007FFF) // Informational blue
val AccentReservation = Color(0xFF78C1D0) // Fixed reservation color
val AccentDeepBlue = Color(0xFF0056B3)   // Coordinated deeper azure
val AccentPastelPink = Color(0xFFFF8A8A)
val AccentPastelGreen = Color(0xFF5ED680)
val AccentOrange = Color(0xFFFFB347)
val AccentPurple = Color(0xFF9E91D5)
val AccentHeat = Color(0xFFFF8C69) // Warm Coral for Drying/Heat

// ══════════════════════════════════════════════
// 📝 Text Colors
// ══════════════════════════════════════════════
val TextPrimaryDark = Color(0xFFEEEEF0)
val TextSecondaryDark = Color(0xFF9090A8)
val TextPrimaryLight = Color(0xFF1A1A2E)
val TextSecondaryLight = Color(0xFF6B6B80)

// ══════════════════════════════════════════════
// 🔄 Neumorphic Compatibility Aliases
// ══════════════════════════════════════════════
val NeumorphicBackground = DarkBackground
val NeumorphicSurface = DarkSurface
val NeumorphicSurfaceDark = Color(0xFF101015)
val NeumorphicLightShadow = DarkShadowLight
val NeumorphicDarkShadow = DarkShadowDark

// ══════════════════════════════════════════════
// ✅ Status Colors
// ══════════════════════════════════════════════
val Available = AccentPastelGreen
val Occupied = AccentPastelPink

// Legacy aliases (used by existing code)
val TextPrimary = TextPrimaryDark
val TextSecondary = TextSecondaryDark
val AccentBlue = AccentPastelBlue
val AccentGreen = AccentPastelGreen
val AccentRed = AccentPastelPink
val AccentPink = AccentPastelPink
val GradientStart = AccentPastelBlue
val GradientEnd = AccentPurple
val CardBorder = Color(0xFF2A2A35)
val AccentDarkButton = Color(0xFF252530)

// Light-mode button equivalent
val AccentLightButton = Color(0xFFD5D6DD)
