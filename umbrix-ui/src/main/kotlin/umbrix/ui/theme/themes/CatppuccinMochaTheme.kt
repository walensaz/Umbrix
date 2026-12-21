package umbrix.ui.theme.themes

import androidx.compose.ui.graphics.Color
import umbrix.ui.theme.UmbrixThemeSpec

/**
 * Catppuccin Mocha theme for Umbrix Workstation.
 * Modeled after the official Catppuccin Mocha pastel dark palette.
 */
object CatppuccinMochaTheme : UmbrixThemeSpec {

    // Identity
    override val name: String = "Catppuccin Mocha"
    override val displayName: String = "Catppuccin Mocha"
    override val isDark: Boolean = true

    // Surfaces
    override val surface: Color = Color(0xFF1E1E2E)
    override val surfacePanel: Color = Color(0xFF181825)
    override val surfaceElevated: Color = Color(0xFF313244)
    override val surfaceGutter: Color = Color(0xFF181825)
    override val surfaceScrollbarTrack: Color = Color(0xFF11111B)
    override val surfaceInput: Color = Color(0xFF181825)
    override val surfaceHover: Color = Color(0xFF313244)
    override val surfaceDropdown: Color = Color(0xFF181825)
    override val surfaceTooltip: Color = Color(0xFF11111B)

    // Text Hierarchy
    override val textPrimary: Color = Color(0xFFCDD6F4)
    override val textSecondary: Color = Color(0xFFBAC2DE)
    override val textMuted: Color = Color(0xFFA6ADC8)
    override val textSubtle: Color = Color(0xFF9399B2)
    override val textDimmed: Color = Color(0xFF7F849C)
    override val textFaint: Color = Color(0xFF6C7086)
    override val textEditor: Color = Color(0xFFCDD6F4)
    override val textLink: Color = Color(0xFF89B4FA)

    // Gutter Line Numbers
    override val gutterLineNormal: Color = Color(0xFF7F849C)
    override val gutterLineSelected: Color = Color(0xFFCBA6F7)
    override val gutterLineActiveMatch: Color = Color(0xFF89DCEB)
    override val gutterLineMatch: Color = Color(0xFF89B4FA)
    override val gutterLineFiltered: Color = Color(0xFFF9E2AF)
    override val gutterBorder: Color = Color(0xFF313244)

    // Row Selection & Search
    override val rowSelected: Color = Color(0x33CBA6F7)
    override val rowActiveMatch: Color = Color(0x5589DCEB)
    override val rowMatch: Color = Color(0x2289B4FA)
    override val rowFilteredMatch: Color = Color(0x0CCBA6F7)
    override val searchHighlightActive: Color = Color(0xFFFAB387)
    override val searchHighlightInactive: Color = Color(0x66F9E2AF)
    override val searchTextActive: Color = Color(0xFF1E1E2E)
    override val searchTextInactive: Color = Color(0xFFCDD6F4)
    override val selectionBackground: Color = Color(0xFF45475A)

    // Forensic Severity
    override val severityError: Color = Color(0xFFF38BA8)
    override val severityWarn: Color = Color(0xFFF9E2AF)
    override val severityInfo: Color = Color(0xFF89DCEB)
    override val severityDebug: Color = Color(0xFFA6E3A1)
    override val severityTrace: Color = Color(0xFFB4BEFE)

    // Progress & Badges
    override val progressGradientStart: Color = Color(0xFFCBA6F7)
    override val progressGradientEnd: Color = Color(0xFF89B4FA)
    override val badgeLinesBackground: Color = Color(0xFF25324E)
    override val badgeLinesText: Color = Color(0xFF89B4FA)
    override val badgeSizeBackground: Color = Color(0xFF243B2E)
    override val badgeSizeText: Color = Color(0xFFA6E3A1)
    override val badgeSimdBackground: Color = Color(0xFF36284A)
    override val badgeSimdText: Color = Color(0xFFCBA6F7)
    override val badgeDurationBackground: Color = Color(0xFF413928)
    override val badgeDurationText: Color = Color(0xFFF9E2AF)
    override val badgeErrorBackground: Color = Color(0xFF422330)
    override val badgeErrorText: Color = Color(0xFFF38BA8)

    // Temporal & Latency
    override val scrubberTrack: Color = Color(0xFF181825)
    override val scrubberFillStart: Color = Color(0xFFCBA6F7)
    override val scrubberFillEnd: Color = Color(0xFF89B4FA)
    override val scrubberHandle: Color = Color(0xFF89DCEB)
    override val scrubberHandleBorder: Color = Color(0xFFCBA6F7)
    override val latencyGapAmber: Color = Color(0xFFF9E2AF)
    override val latencyGapRed: Color = Color(0xFFF38BA8)
    override val temporalFocusBadgeBackground: Color = Color(0xFF36284A)
    override val temporalFocusBadgeText: Color = Color(0xFFCBA6F7)
    override val temporalFocusDimOverlay: Color = Color(0x9911111B)

    // GPU Seismograph Minimap
    override val minimapDensity: Color = Color(0x3389B4FA)
    override val minimapError: Color = Color(0xFFF38BA8)
    override val minimapWarn: Color = Color(0xFFF9E2AF)
    override val minimapMatch: Color = Color(0xFFFAB387)
    override val minimapViewportRect: Color = Color(0x22CDD6F4)

    // Window Chrome & Accents
    override val titleBarBackground: Color = Color(0xFF181825)
    override val titleBarText: Color = Color(0xFFCDD6F4)
    override val windowControlHoverClose: Color = Color(0xFFF38BA8)
    override val windowControlHover: Color = Color(0xFF313244)
    override val accentPrimary: Color = Color(0xFFCBA6F7)
    override val accentSecondary: Color = Color(0xFF89B4FA)
    override val border: Color = Color(0xFF313244)
    override val borderFocused: Color = Color(0xFFCBA6F7)

    // Menu System
    override val menuBackground: Color = Color(0xFF181825)
    override val menuBorder: Color = Color(0xFF313244)
    override val menuItemHover: Color = Color(0xFF313244)
    override val menuSeparator: Color = Color(0xFF313244)
    override val menuShortcutText: Color = Color(0xFFA6ADC8)
    override val menuIconTint: Color = Color(0xFFBAC2DE)
}
