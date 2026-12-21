package umbrix.ui.theme.themes

import androidx.compose.ui.graphics.Color
import umbrix.ui.theme.UmbrixThemeSpec

/**
 * Tokyo Night theme for Umbrix Workstation.
 * Modeled after the Tokyo Night storm/night dark indigo palette.
 */
object TokyoNightTheme : UmbrixThemeSpec {

    // Identity
    override val name: String = "Tokyo Night"
    override val displayName: String = "Tokyo Night"
    override val isDark: Boolean = true

    // Surfaces
    override val surface: Color = Color(0xFF1A1B26)
    override val surfacePanel: Color = Color(0xFF16161E)
    override val surfaceElevated: Color = Color(0xFF24283B)
    override val surfaceGutter: Color = Color(0xFF16161E)
    override val surfaceScrollbarTrack: Color = Color(0xFF13131A)
    override val surfaceInput: Color = Color(0xFF16161E)
    override val surfaceHover: Color = Color(0xFF292E42)
    override val surfaceDropdown: Color = Color(0xFF16161E)
    override val surfaceTooltip: Color = Color(0xFF16161E)

    // Text Hierarchy
    override val textPrimary: Color = Color(0xFFC0CAF5)
    override val textSecondary: Color = Color(0xFFA9B1D6)
    override val textMuted: Color = Color(0xFF787C99)
    override val textSubtle: Color = Color(0xFF636A8D)
    override val textDimmed: Color = Color(0xFF565F89)
    override val textFaint: Color = Color(0xFF484F70)
    override val textEditor: Color = Color(0xFFC0CAF5)
    override val textLink: Color = Color(0xFF7DCFFF)

    // Gutter Line Numbers
    override val gutterLineNormal: Color = Color(0xFF565F89)
    override val gutterLineSelected: Color = Color(0xFF7AA2F7)
    override val gutterLineActiveMatch: Color = Color(0xFF7DCFFF)
    override val gutterLineMatch: Color = Color(0xFFBB9AF7)
    override val gutterLineFiltered: Color = Color(0xFFE0AF68)
    override val gutterBorder: Color = Color(0xFF24283B)

    // Row Selection & Search
    override val rowSelected: Color = Color(0x337AA2F7)
    override val rowActiveMatch: Color = Color(0x557DCFFF)
    override val rowMatch: Color = Color(0x227AA2F7)
    override val rowFilteredMatch: Color = Color(0x0CBB9AF7)
    override val searchHighlightActive: Color = Color(0xFFFF9E64)
    override val searchHighlightInactive: Color = Color(0x66E0AF68)
    override val searchTextActive: Color = Color(0xFF1A1B26)
    override val searchTextInactive: Color = Color(0xFFC0CAF5)
    override val selectionBackground: Color = Color(0xFF283457)

    // Forensic Severity
    override val severityError: Color = Color(0xFFF7768E)
    override val severityWarn: Color = Color(0xFFE0AF68)
    override val severityInfo: Color = Color(0xFF7DCFFF)
    override val severityDebug: Color = Color(0xFF9ECE6A)
    override val severityTrace: Color = Color(0xFFBB9AF7)

    // Progress & Badges
    override val progressGradientStart: Color = Color(0xFF7AA2F7)
    override val progressGradientEnd: Color = Color(0xFFBB9AF7)
    override val badgeLinesBackground: Color = Color(0xFF1F2B47)
    override val badgeLinesText: Color = Color(0xFF7AA2F7)
    override val badgeSizeBackground: Color = Color(0xFF1F3626)
    override val badgeSizeText: Color = Color(0xFF9ECE6A)
    override val badgeSimdBackground: Color = Color(0xFF302447)
    override val badgeSimdText: Color = Color(0xFFBB9AF7)
    override val badgeDurationBackground: Color = Color(0xFF3B2E1E)
    override val badgeDurationText: Color = Color(0xFFE0AF68)
    override val badgeErrorBackground: Color = Color(0xFF3F202A)
    override val badgeErrorText: Color = Color(0xFFF7768E)

    // Temporal & Latency
    override val scrubberTrack: Color = Color(0xFF16161E)
    override val scrubberFillStart: Color = Color(0xFF7AA2F7)
    override val scrubberFillEnd: Color = Color(0xFFBB9AF7)
    override val scrubberHandle: Color = Color(0xFF7DCFFF)
    override val scrubberHandleBorder: Color = Color(0xFF7AA2F7)
    override val latencyGapAmber: Color = Color(0xFFE0AF68)
    override val latencyGapRed: Color = Color(0xFFF7768E)
    override val temporalFocusBadgeBackground: Color = Color(0xFF1F2B47)
    override val temporalFocusBadgeText: Color = Color(0xFF7AA2F7)
    override val temporalFocusDimOverlay: Color = Color(0x99000000)

    // GPU Seismograph Minimap
    override val minimapDensity: Color = Color(0x337AA2F7)
    override val minimapError: Color = Color(0xFFF7768E)
    override val minimapWarn: Color = Color(0xFFE0AF68)
    override val minimapMatch: Color = Color(0xFFFF9E64)
    override val minimapViewportRect: Color = Color(0x22C0CAF5)

    // Window Chrome & Accents
    override val titleBarBackground: Color = Color(0xFF16161E)
    override val titleBarText: Color = Color(0xFFC0CAF5)
    override val windowControlHoverClose: Color = Color(0xFFF7768E)
    override val windowControlHover: Color = Color(0xFF24283B)
    override val accentPrimary: Color = Color(0xFF7AA2F7)
    override val accentSecondary: Color = Color(0xFFBB9AF7)
    override val border: Color = Color(0xFF24283B)
    override val borderFocused: Color = Color(0xFF7AA2F7)

    // Menu System
    override val menuBackground: Color = Color(0xFF16161E)
    override val menuBorder: Color = Color(0xFF292E42)
    override val menuItemHover: Color = Color(0xFF24283B)
    override val menuSeparator: Color = Color(0xFF292E42)
    override val menuShortcutText: Color = Color(0xFF787C99)
    override val menuIconTint: Color = Color(0xFFA9B1D6)
}
