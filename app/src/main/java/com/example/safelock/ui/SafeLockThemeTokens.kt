package com.example.safelock.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Deep Navy, Royal Purple, and Electric Blue aesthetic tokens for Safe Lock.
 */
object SafeLockTokens {
    val DeepNavy = Color(0xFF0A1026)
    val MidnightIndigo = Color(0xFF141838)
    val RoyalPurple = Color(0xFF5B21B6)
    val VibrantPurple = Color(0xFF7C3AED)
    val ElectricBlue = Color(0xFF2563EB)
    val CyanGlow = Color(0xFF38BDF8)
    val EmeraldShield = Color(0xFF10B981)
    val AmberWarn = Color(0xFFF59E0B)
    val RoseAlert = Color(0xFFF43F5E)

    val GlassDarkSurface = Color(0xFF151C3D).copy(alpha = 0.72f)
    val GlassDarkBorder = Color(0xFF60A5FA).copy(alpha = 0.28f)
    val GlassLightSurface = Color(0xFFFFFFFF).copy(alpha = 0.84f)
    val GlassLightBorder = Color(0xFF7C3AED).copy(alpha = 0.22f)

    fun heroGradient(): Brush = Brush.linearGradient(
        colors = listOf(DeepNavy, MidnightIndigo, RoyalPurple)
    )

    fun accentGradient(): Brush = Brush.linearGradient(
        colors = listOf(VibrantPurple, ElectricBlue, CyanGlow)
    )

    fun buttonGradient(): Brush = Brush.horizontalGradient(
        colors = listOf(RoyalPurple, ElectricBlue)
    )
}
