package umbrix.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Automated WCAG 2.1 contrast ratio, token sanity, and legacy theme migration checks
 * across all 8 curated themes in [ThemeRegistry].
 */
class ThemeContrastSpec {

    private fun linearizeChannel(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) {
            value / 12.92
        } else {
            ((value + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun relativeLuminance(color: Color): Double {
        val red = linearizeChannel(color.red)
        val green = linearizeChannel(color.green)
        val blue = linearizeChannel(color.blue)
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val lum1 = relativeLuminance(foreground)
        val lum2 = relativeLuminance(background)
        val lighter = max(lum1, lum2)
        val darker = min(lum1, lum2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun testCuratedRosterHasEightUniqueThemes() {
        val themes = ThemeRegistry.allThemes()
        assertEquals(8, themes.size, "Curated roster must contain exactly 8 themes")
        assertEquals(6, ThemeRegistry.darkThemes().size, "Must have 6 dark themes (5 dark + 1 high contrast)")
        assertEquals(2, ThemeRegistry.lightThemes().size, "Must have 2 light themes")

        val names = themes.map { it.name }
        assertEquals(names.distinct().size, names.size, "Theme names must be unique")

        val displayNames = themes.map { it.displayName }
        assertEquals(displayNames.distinct().size, displayNames.size, "Theme display names must be unique")
    }

    @Test
    fun testWcagContrastAndTextHierarchyAcrossAllThemes() {
        for (theme in ThemeRegistry.allThemes()) {
            val primaryRatio = contrastRatio(theme.textPrimary, theme.surface)
            val editorRatio = contrastRatio(theme.textEditor, theme.surface)
            val minPrimaryRatio = if (theme.name == "High Contrast") 12.0 else 4.5
            assertTrue(
                primaryRatio >= minPrimaryRatio,
                "${theme.name}: textPrimary vs surface ratio $primaryRatio < $minPrimaryRatio"
            )
            assertTrue(
                editorRatio >= minPrimaryRatio,
                "${theme.name}: textEditor vs surface ratio $editorRatio < $minPrimaryRatio"
            )

            val secondarySurfaceRatio = contrastRatio(theme.textSecondary, theme.surface)
            val secondaryPanelRatio = contrastRatio(theme.textSecondary, theme.surfacePanel)
            assertTrue(
                secondarySurfaceRatio >= 4.0,
                "${theme.name}: textSecondary vs surface ratio $secondarySurfaceRatio < 4.0"
            )
            assertTrue(
                secondaryPanelRatio >= 4.0,
                "${theme.name}: textSecondary vs surfacePanel ratio $secondaryPanelRatio < 4.0"
            )

            val mutedRatio = contrastRatio(theme.textMuted, theme.surface)
            assertTrue(
                mutedRatio >= 2.8,
                "${theme.name}: textMuted vs surface ratio $mutedRatio < 2.8"
            )

            val tooltipRatio = contrastRatio(theme.textTooltip, theme.surfaceTooltip)
            assertTrue(
                tooltipRatio >= 4.5,
                "${theme.name}: textTooltip vs surfaceTooltip ratio $tooltipRatio < 4.5"
            )

            val errorRatio = contrastRatio(theme.severityError, theme.surface)
            val warnRatio = contrastRatio(theme.severityWarn, theme.surface)
            val infoRatio = contrastRatio(theme.severityInfo, theme.surface)
            assertTrue(errorRatio >= 3.0, "${theme.name}: severityError vs surface ratio $errorRatio < 3.0")
            assertTrue(warnRatio >= 3.0, "${theme.name}: severityWarn vs surface ratio $warnRatio < 3.0")
            assertTrue(infoRatio >= 3.0, "${theme.name}: severityInfo vs surface ratio $infoRatio < 3.0")

            val textTokens = listOf(
                "textPrimary" to theme.textPrimary,
                "textSecondary" to theme.textSecondary,
                "textMuted" to theme.textMuted,
                "textSubtle" to theme.textSubtle,
                "textDimmed" to theme.textDimmed,
                "textFaint" to theme.textFaint
            )
            val surfaceTokens = listOf(
                "surface" to theme.surface,
                "surfacePanel" to theme.surfacePanel,
                "surfaceElevated" to theme.surfaceElevated,
                "surfaceGutter" to theme.surfaceGutter
            )
            for ((textName, textColor) in textTokens) {
                for ((surfaceName, surfaceColor) in surfaceTokens) {
                    assertNotEquals(
                        surfaceColor,
                        textColor,
                        "${theme.name}: $textName must not be identical to $surfaceName"
                    )
                }
            }

            val faintRatio = contrastRatio(theme.textFaint, theme.surface)
            assertTrue(
                primaryRatio > mutedRatio,
                "${theme.name}: textPrimary ($primaryRatio) must have higher contrast than textMuted ($mutedRatio)"
            )
            assertTrue(
                primaryRatio > faintRatio,
                "${theme.name}: textPrimary ($primaryRatio) must have higher contrast than textFaint ($faintRatio)"
            )
        }
    }

    @Test
    fun testLegacyThemeAliasesResolveToCuratedReplacements() {
        val expectedMigrations = mapOf(
            "Midnight Blue" to "Tokyo Night",
            "midnight blue" to "Tokyo Night",
            "Nord" to "Tokyo Night",
            "NORD" to "Tokyo Night",
            "Solarized Dark" to "Catppuccin Mocha",
            "solarized dark" to "Catppuccin Mocha",
            "Sublime Monokai" to "One Dark Pro",
            "sublime monokai" to "One Dark Pro",
            "Light Ivory" to "GitHub Light",
            "light ivory" to "GitHub Light",
            "Solarized Light" to "Catppuccin Latte",
            "solarized light" to "Catppuccin Latte"
        )

        for ((legacyName, expectedCanonical) in expectedMigrations) {
            val resolved = ThemeRegistry.findByName(legacyName)
            assertNotNull(resolved, "Legacy theme '$legacyName' must resolve via ThemeRegistry.findByName")
            assertEquals(expectedCanonical, resolved.name, "Legacy theme '$legacyName' should migrate to '$expectedCanonical'")
            assertEquals(
                expectedCanonical,
                ThemeRegistry.resolveCanonicalName(legacyName),
                "resolveCanonicalName('$legacyName') must return '$expectedCanonical'"
            )
        }

        assertEquals("Dark Carbon", ThemeRegistry.resolveCanonicalName("NonExistentTheme"))
    }
}
