package umbrix.ui.theme.themes

import androidx.compose.ui.graphics.Color
import umbrix.ui.theme.UmbrixThemeSpec

/**
 * Catppuccin Latte theme for Umbrix Workstation.
 * Modeled after the official Catppuccin Latte light palette with WCAG-verified severity signals.
 */
object CatppuccinLatteTheme : UmbrixThemeSpec {

    // Identity
    override val name: String = "Catppuccin Latte"
    override val displayName: String = "Catppuccin Latte"
    override val isDark: Boolean = false

    // Surfaces
    override val surface: Color = Color(0xFFEFF1F5)
    override val surfacePanel: Color = Color(0xFFE6E9EF)
    override val surfaceElevated: Color = Color(0xFFFFFFFF)
    override val surfaceGutter: Color = Color(0xFFE6E9EF)
    override val surfaceScrollbarTrack: Color = Color(0xFFE6E9EF)
    override val surfaceInput: Color = Color(0xFFFFFFFF)
    override val surfaceHover: Color = Color(0xFFDCE0E8)
    override val surfaceDropdown: Color = Color(0xFFFFFFFF)
    override val surfaceTooltip: Color = Color(0xFF4C4F69)

    // Text Hierarchy
    override val textPrimary: Color = Color(0xFF4C4F69)
    override val textSecondary: Color = Color(0xFF5C5F77)
    override val textMuted: Color = Color(0xFF6C6F85)
    override val textSubtle: Color = Color(0xFF7C7F93)
    override val textDimmed: Color = Color(0xFF8C8FA1)
    override val textFaint: Color = Color(0xFF9CA0B0)
    override val textEditor: Color = Color(0xFF4C4F69)
    override val textLink: Color = Color(0xFF1E66F5)

    // Gutter Line Numbers
    override val gutterLineNormal: Color = Color(0xFF8C8FA1)
    override val gutterLineSelected: Color = Color(0xFF1E66F5)
    override val gutterLineActiveMatch: Color = Color(0xFF0285BA)
    override val gutterLineMatch: Color = Color(0xFF8839EF)
    override val gutterLineFiltered: Color = Color(0xFFB8710E)
    override val gutterBorder: Color = Color(0xFFCCD0DA)

    // Row Selection & Search
    override val rowSelected: Color = Color(0x221E66F5)
    override val rowActiveMatch: Color = Color(0x441E66F5)
    override val rowMatch: Color = Color(0x1F1E66F5)
    override val rowFilteredMatch: Color = Color(0x108839EF)
    override val searchHighlightActive: Color = Color(0xFFF9E2AF)
    override val searchHighlightInactive: Color = Color(0x88FCE9C3)
    override val searchTextActive: Color = Color(0xFF4C4F69)
    override val searchTextInactive: Color = Color(0xFF4C4F69)
    override val selectionBackground: Color = Color(0xFFC5D8FC)

    // Forensic Severity (amber and sky darkened slightly vs raw Latte for >=3.0:1 WCAG contrast on #EFF1F5)
    override val severityError: Color = Color(0xFFD20F39)
    override val severityWarn: Color = Color(0xFFB8710E)
    override val severityInfo: Color = Color(0xFF0285BA)
    override val severityDebug: Color = Color(0xFF40A02B)
    override val severityTrace: Color = Color(0xFF7287FD)

    // Progress & Badges
    override val progressGradientStart: Color = Color(0xFF1E66F5)
    override val progressGradientEnd: Color = Color(0xFF8839EF)
    override val badgeLinesBackground: Color = Color(0xFFDCE6FD)
    override val badgeLinesText: Color = Color(0xFF1E66F5)
    override val badgeSizeBackground: Color = Color(0xFFD9F0D4)
    override val badgeSizeText: Color = Color(0xFF40A02B)
    override val badgeSimdBackground: Color = Color(0xFFEBDDFD)
    override val badgeSimdText: Color = Color(0xFF8839EF)
    override val badgeDurationBackground: Color = Color(0xFFF6E8CE)
    override val badgeDurationText: Color = Color(0xFFB8710E)
    override val badgeErrorBackground: Color = Color(0xFFFAD7DE)
    override val badgeErrorText: Color = Color(0xFFD20F39)

    // Temporal & Latency
    override val scrubberTrack: Color = Color(0xFFCCD0DA)
    override val scrubberFillStart: Color = Color(0xFF1E66F5)
    override val scrubberFillEnd: Color = Color(0xFF8839EF)
    override val scrubberHandle: Color = Color(0xFF1E66F5)
    override val scrubberHandleBorder: Color = Color(0xFF8839EF)
    override val latencyGapAmber: Color = Color(0xFFB8710E)
    override val latencyGapRed: Color = Color(0xFFD20F39)
    override val temporalFocusBadgeBackground: Color = Color(0xFFDCE6FD)
    override val temporalFocusBadgeText: Color = Color(0xFF1E66F5)
    override val temporalFocusDimOverlay: Color = Color(0x404C4F69)

    // GPU Seismograph Minimap
    override val minimapDensity: Color = Color(0x331E66F5)
    override val minimapError: Color = Color(0xFFD20F39)
    override val minimapWarn: Color = Color(0xFFB8710E)
    override val minimapMatch: Color = Color(0xFFFE640B)
    override val minimapViewportRect: Color = Color(0x224C4F69)

    // Window Chrome & Accents
    override val titleBarBackground: Color = Color(0xFFE6E9EF)
    override val titleBarText: Color = Color(0xFF4C4F69)
    override val windowControlHoverClose: Color = Color(0xFFD20F39)
    override val windowControlHover: Color = Color(0xFFDCE0E8)
    override val accentPrimary: Color = Color(0xFF1E66F5)
    override val accentSecondary: Color = Color(0xFF8839EF)
    override val border: Color = Color(0xFFCCD0DA)
    override val borderFocused: Color = Color(0xFF1E66F5)

    // Menu System
    override val menuBackground: Color = Color(0xFFFFFFFF)
    override val menuBorder: Color = Color(0xFFCCD0DA)
    override val menuItemHover: Color = Color(0xFFEFF1F5)
    override val menuSeparator: Color = Color(0xFFCCD0DA)
    override val menuShortcutText: Color = Color(0xFF6C6F85)
    override val menuIconTint: Color = Color(0xFF5C5F77)
}
