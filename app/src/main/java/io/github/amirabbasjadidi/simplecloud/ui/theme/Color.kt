package io.github.amirabbasjadidi.simplecloud.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The website's colour tokens, 1:1 from the server repo's static/app.css (`:root` and
 * `[data-theme="dark"]`), same names in camelCase. Change them there first, then copy here.
 * Hover tokens are kept for parity although touch screens have no hover.
 */
@Immutable
data class SimpleCloudColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val surfaceHover: Color,
    val fg: Color,
    val fgMuted: Color,
    val border: Color,
    val borderStrong: Color,
    val primary: Color,
    val primaryHover: Color,
    val onPrimary: Color,
    val primarySoft: Color,
    val onPrimarySoft: Color,
    val accent: Color,
    val danger: Color,
    val dangerHover: Color,
    val onDanger: Color,
    val dangerSoft: Color,
    val onDangerSoft: Color,
    val success: Color,
    val onSuccess: Color,
    val successSoft: Color,
    val onSuccessSoft: Color,
    val warningSoft: Color,
    val onWarningSoft: Color,
    val ring: Color,
    val backdrop: Color,
)

val LightColors = SimpleCloudColors(
    bg = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF1F5F9),
    surfaceHover = Color(0xFFEEF2F7),
    fg = Color(0xFF0F172A),
    fgMuted = Color(0xFF475569),
    border = Color(0xFFE2E8F0),
    borderStrong = Color(0xFF64748B),
    primary = Color(0xFF2563EB),
    primaryHover = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primarySoft = Color(0xFFDBEAFE),
    onPrimarySoft = Color(0xFF1E40AF),
    accent = Color(0xFFB45309),
    danger = Color(0xFFDC2626),
    dangerHover = Color(0xFFB91C1C),
    onDanger = Color(0xFFFFFFFF),
    dangerSoft = Color(0xFFFEE2E2),
    onDangerSoft = Color(0xFF991B1B),
    success = Color(0xFF15803D),
    onSuccess = Color(0xFFFFFFFF),
    successSoft = Color(0xFFDCFCE7),
    onSuccessSoft = Color(0xFF166534),
    warningSoft = Color(0xFFFEF3C7),
    onWarningSoft = Color(0xFF92400E),
    ring = Color(0xFF2563EB),
    backdrop = Color(0x800F172A), // rgb(15 23 42 / .5)
)

val DarkColors = SimpleCloudColors(
    bg = Color(0xFF0B1220),
    surface = Color(0xFF111A2E),
    surface2 = Color(0xFF1A2540),
    surfaceHover = Color(0xFF1E2A47),
    fg = Color(0xFFE2E8F0),
    fgMuted = Color(0xFF94A3B8),
    border = Color(0xFF1F2A44),
    borderStrong = Color(0xFF64748B),
    primary = Color(0xFF60A5FA),
    primaryHover = Color(0xFF93C5FD),
    onPrimary = Color(0xFF0B1220),
    primarySoft = Color(0xFF1E3A5F),
    onPrimarySoft = Color(0xFFBFDBFE),
    accent = Color(0xFFF59E0B),
    danger = Color(0xFFF87171),
    dangerHover = Color(0xFFFCA5A5),
    onDanger = Color(0xFF0B1220),
    dangerSoft = Color(0xFF3B1219),
    onDangerSoft = Color(0xFFFECACA),
    success = Color(0xFF4ADE80),
    onSuccess = Color(0xFF0B1220),
    successSoft = Color(0xFF0F2E1C),
    onSuccessSoft = Color(0xFFBBF7D0),
    warningSoft = Color(0xFF3A2A0A),
    onWarningSoft = Color(0xFFFDE68A),
    ring = Color(0xFF93C5FD),
    backdrop = Color(0x99000000), // rgb(0 0 0 / .6)
)
