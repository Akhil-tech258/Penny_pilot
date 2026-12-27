package com.privacyexpense.tracker.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val BgWarmWhite = Color(0xFFFFFFFF)
val GlowAmber = Color(0xFFFDE8C0)
val AvatarPeach = Color(0xFFF4D3A1)
val AccentGold = Color(0xFFE5B869)
val TextBlack = Color(0xFF000000)
val TextSecondary = Color(0xFF6B7280)
val TableBorderBlack = Color(0xFF000000)

val CatFood = Color(0xFFF97316)
val CatGroceries = Color(0xFF10B981)
val CatClothes = Color(0xFF3B82F6)
val CatTravel = Color(0xFF06B6D4)
val CatCollege = Color(0xFFEF4444)
val CatOthers = Color(0xFF8B5CF6)

@Immutable
data class PennyColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val borderSubtle: Color,
    val glow: Color,
    val peach: Color,
    val onPeach: Color,
    val gold: Color,
    val onGold: Color,
    val debit: Color,
    val credit: Color,
    val errorBg: Color,
    val errorBorder: Color,
    val errorText: Color,
    val successBg: Color,
    val successBorder: Color,
    val successText: Color,
    val warningText: Color,
    val scrim: Color
)

val LightPennyColors = PennyColors(
    isDark = false,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFAFAFA),
    surfaceElevated = Color(0xFFF3F4F6),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF6B7280),
    border = Color(0xFF000000),
    borderSubtle = Color(0xFFE5E7EB),
    glow = Color(0xFFFDE8C0),
    peach = Color(0xFFF4D3A1),
    onPeach = Color(0xFF12100E),
    gold = Color(0xFFE5B869),
    onGold = Color(0xFF12100E),
    debit = Color(0xFFDC2626),
    credit = Color(0xFF059669),
    errorBg = Color(0xFFFEF2F2),
    errorBorder = Color(0xFFFCA5A5),
    errorText = Color(0xFF991B1B),
    successBg = Color(0xFFECFDF5),
    successBorder = Color(0xFFA7F3D0),
    successText = Color(0xFF065F46),
    warningText = Color(0xFFD97706),
    scrim = Color(0x66000000)
)

val DarkPennyColors = PennyColors(
    isDark = true,
    background = Color(0xFF12100E),
    surface = Color(0xFF1C1916),
    surfaceElevated = Color(0xFF26211D),
    textPrimary = Color(0xFFF5EFE6),
    textSecondary = Color(0xFFA89F94),
    border = Color(0xFFE5B869),
    borderSubtle = Color(0xFF3A332C),
    glow = Color(0xFF4A351B),
    peach = Color(0xFFF4D3A1),
    onPeach = Color(0xFF12100E),
    gold = Color(0xFFE5B869),
    onGold = Color(0xFF12100E),
    debit = Color(0xFFF87171),
    credit = Color(0xFF34D399),
    errorBg = Color(0xFF2D1617),
    errorBorder = Color(0xFF7F1D1D),
    errorText = Color(0xFFFCA5A5),
    successBg = Color(0xFF11261E),
    successBorder = Color(0xFF065F46),
    successText = Color(0xFF6EE7B7),
    warningText = Color(0xFFFBBF24),
    scrim = Color(0x99000000)
)

val LocalPennyColors = staticCompositionLocalOf { LightPennyColors }
