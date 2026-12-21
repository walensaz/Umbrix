package umbrix.ui.theme.themes

import androidx.compose.ui.graphics.Color
import umbrix.ui.theme.UmbrixThemeSpec

/**
 * One Dark Pro theme for Umbrix Workstation.
 * Modeled after Atom / VS Code One Dark Pro with balanced slate surfaces and crisp syntax hues.
 */
object OneDarkProTheme : UmbrixThemeSpec {

    // Identity
    override val name: String = "One Dark Pro"
    override val displayName: String = "One Dark Pro"
    override val isDark: Boolean = true

    // Surfaces
    override val surface: Color = Color(0xFF282C34)
    override val surfacePanel: Color = Color(0xFF21252B)
    override val surfaceElevated: Color = Color(0xFF2C313A)
    override val surfaceGutter: Color = Color(0xFF21252B)
    override val surfaceScrollbarTrack: Color = Color(0xFF1B1F23)
    override val surfaceInput: Color = Color(0xFF1D2025)
    override val surfaceHover: Color = Color(0xFF323842)
    override val surfaceDropdown: Color = Color(0xFF21252B)
    override val surfaceTooltip: Color = Color(0xFF21252B)

    // Text Hierarchy
    override val textPrimary: Color = Color(0xFFD7DAE0)
    override val textSecondary: Color = Color(0xFFABB2BF)
    override val textMuted: Color = Color(0xFF8B92A0)
    override val textSubtle: Color = Color(0xFF707786)
    override val textDimmed: Color = Color(0xFF5C6370)
    override val textFaint: Color = Color(0xFF4B5263)
    override val textEditor: Color = Color(0xFFABB2BF)
    override val textLink: Color = Color(0xFF61AFEF)

    // Gutter Line Numbers
    override val gutterLineNormal: Color = Color(0xFF5C6370)
    override val gutterLineSelected: Color = Color(0xFF61AFEF)
    override val gutterLineActiveMatch: Color = Color(0xFF56B6C2)
    override val gutterLineMatch: Color = Color(0xFFC678DD)
    override val gutterLineFiltered: Color = Color(0xFFE5C07B)
    override val gutterBorder: Color = Color(0xFF2C313A)

    // Row Selection & Search
    override val rowSelected: Color = Color(0x3361AFEF)
    override val rowActiveMatch: Color = Color(0x5556B6C2)
    override val rowMatch: Color = Color(0x2261AFEF)
    override val rowFilteredMatch: Color = Color(0x0CC678DD)
    override val searchHighlightActive: Color = Color(0xFFD19A66)
    override val searchHighlightInactive: Color = Color(0x66E5C07B)
    override val searchTextActive: Color = Color(0xFF21252B)
    override val searchTextInactive: Color = Color(0xFFD7DAE0)
    override val selectionBackground: Color = Color(0xFF3E4451)

    // Forensic Severity
    override val severityError: Color = Color(0xFFE06C75)
    override val severityWarn: Color = Color(0xFFE5C07B)
    override val severityInfo: Color = Color(0xFF56B6C2)
    override val severityDebug: Color = Color(0xFF98C379)
    override val severityTrace: Color = Color(0xFFC678DD)

    // Progress & Badges
    override val progressGradientStart: Color = Color(0xFF61AFEF)
    override val progressGradientEnd: Color = Color(0xFFC678DD)
    override val badgeLinesBackground: Color = Color(0xFF1F3447)
    override val badgeLinesText: Color = Color(0xFF61AFEF)
    override val badgeSizeBackground: Color = Color(0xFF233827)
    override val badgeSizeText: Color = Color(0xFF98C379)
    override val badgeSimdBackground: Color = Color(0xFF36243F)
    override val badgeSimdText: Color = Color(0xFFC678DD)
    override val badgeDurationBackground: Color = Color(0xFF3E3422)
    override val badgeDurationText: Color = Color(0xFFE5C07B)
    override val badgeErrorBackground: Color = Color(0xFF422227)
    override val badgeErrorText: Color = Color(0xFFE06C75)

    // Temporal & Latency
    override val scrubberTrack: Color = Color(0xFF21252B)
    override val scrubberFillStart: Color = Color(0xFF61AFEF)
    override val scrubberFillEnd: Color = Color(0xFFC678DD)
    override val scrubberHandle: Color = Color(0xFF56B6C2)
    override val scrubberHandleBorder: Color = Color(0xFF61AFEF)
    override val latencyGapAmber: Color = Color(0xFFE5C07B)
    override val latencyGapRed: Color = Color(0xFFE06C75)
    override val temporalFocusBadgeBackground: Color = Color(0xFF1F3447)
    override val temporalFocusBadgeText: Color = Color(0xFF61AFEF)
    override val temporalFocusDimOverlay: Color = Color(0x99000000)

    // GPU Seismograph Minimap
    override val minimapDensity: Color = Color(0x3361AFEF)
    override val minimapError: Color = Color(0xFFE06C75)
    override val minimapWarn: Color = Color(0xFFE5C07B)
    override val minimapMatch: Color = Color(0xFFD19A66)
    override val minimapViewportRect: Color = Color(0x22D7DAE0)

    // Window Chrome & Accents
    override val titleBarBackground: Color = Color(0xFF21252B)
    override val titleBarText: Color = Color(0xFFD7DAE0)
    override val windowControlHoverClose: Color = Color(0xFFE06C75)
    override val windowControlHover: Color = Color(0xFF2C313A)
    override val accentPrimary: Color = Color(0xFF61AFEF)
    override val accentSecondary: Color = Color(0xFFC678DD)
    override val border: Color = Color(0xFF323842)
    override val borderFocused: Color = Color(0xFF61AFEF)

    // Menu System
    override val menuBackground: Color = Color(0xFF21252B)
    override val menuBorder: Color = Color(0xFF323842)
    override val menuItemHover: Color = Color(0xFF2C313A)
    override val menuSeparator: Color = Color(0xFF323842)
    override val menuShortcutText: Color = Color(0xFF8B92A0)
    override val menuIconTint: Color = Color(0xFFABB2BF)
}
