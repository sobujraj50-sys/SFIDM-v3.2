package com.sfidm.downloader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class AppTheme(
    val id: String,
    val labelEn: String,
    val labelBn: String,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color
) {
    MIDNIGHT_CYBER(
        id = "midnight_cyber",
        labelEn = "Midnight Cyber",
        labelBn = "মিডনাইট সায়ান",
        bg = Color(0xFF081122),
        surface = Color(0xFF121C30),
        surfaceElevated = Color(0xFF182640),
        border = Color(0xFF233556),
        accent = Color(0xFF00F5D4),
        accentSecondary = Color(0xFF00BBF9),
        onAccent = Color(0xFF04141C)
    ),
    OBSIDIAN_GOLD(
        id = "obsidian_gold",
        labelEn = "Obsidian Gold",
        labelBn = "অবসিডিয়ান গোল্ড",
        bg = Color(0xFF09090B),
        surface = Color(0xFF16161A),
        surfaceElevated = Color(0xFF1F1F24),
        border = Color(0xFF2E2E36),
        accent = Color(0xFFF5B041),
        accentSecondary = Color(0xFFFBBF24),
        onAccent = Color(0xFF1A1204)
    ),
    CRIMSON_STEALTH(
        id = "crimson_stealth",
        labelEn = "Crimson Stealth",
        labelBn = "ক্রিমসন রেড",
        bg = Color(0xFF0A0A0E),
        surface = Color(0xFF15151C),
        surfaceElevated = Color(0xFF1E1E28),
        border = Color(0xFF2D2D3B),
        accent = Color(0xFFFF2E51),
        accentSecondary = Color(0xFFFF6B81),
        onAccent = Color(0xFFFFFFFF)
    ),
    EMERALD_TERMINAL(
        id = "emerald_terminal",
        labelEn = "Emerald Terminal",
        labelBn = "এমেরাল্ড গ্রিন",
        bg = Color(0xFF060E0B),
        surface = Color(0xFF0F1F18),
        surfaceElevated = Color(0xFF162B22),
        border = Color(0xFF224234),
        accent = Color(0xFF00E676),
        accentSecondary = Color(0xFF34D399),
        onAccent = Color(0xFF041A0E)
    ),
    VAPOR_VIOLET(
        id = "vapor_violet",
        labelEn = "Vapor Violet",
        labelBn = "ভ্যাপর ভায়োলেট",
        bg = Color(0xFF0D0A1A),
        surface = Color(0xFF18132E),
        surfaceElevated = Color(0xFF221B40),
        border = Color(0xFF342A5E),
        accent = Color(0xFFA855F7),
        accentSecondary = Color(0xFFC084FC),
        onAccent = Color(0xFFFFFFFF)
    ),
    AMOLED_MONO(
        id = "amoled_mono",
        labelEn = "AMOLED Mono",
        labelBn = "অ্যামোলেড ব্ল্যাক",
        bg = Color(0xFF000000),
        surface = Color(0xFF121212),
        surfaceElevated = Color(0xFF1C1C1C),
        border = Color(0xFF2C2C2C),
        accent = Color(0xFFFFFFFF),
        accentSecondary = Color(0xFFD4D4D8),
        onAccent = Color(0xFF000000)
    );

    companion object {
        fun fromId(id: String?): AppTheme = entries.find { it.id == id } ?: MIDNIGHT_CYBER
    }
}

@Composable
fun SfidmTheme(
    appTheme: AppTheme,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = appTheme.accent,
        onPrimary = appTheme.onAccent,
        secondary = appTheme.accentSecondary,
        background = appTheme.bg,
        onBackground = Color(0xFFF8FAFC),
        surface = appTheme.surface,
        onSurface = Color(0xFFF8FAFC),
        surfaceVariant = appTheme.surfaceElevated,
        onSurfaceVariant = Color(0xFF94A3B8),
        outline = appTheme.border,
        error = Color(0xFFEF4444),
        onError = Color.White
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
