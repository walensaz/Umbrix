package umbrix.ui.theme

import umbrix.ui.theme.themes.CatppuccinLatteTheme
import umbrix.ui.theme.themes.CatppuccinMochaTheme
import umbrix.ui.theme.themes.DarkCarbonTheme
import umbrix.ui.theme.themes.DraculaTheme
import umbrix.ui.theme.themes.GitHubLightTheme
import umbrix.ui.theme.themes.HighContrastTheme
import umbrix.ui.theme.themes.OneDarkProTheme
import umbrix.ui.theme.themes.TokyoNightTheme

/**
 * Registry of built-in UI color themes for Umbrix Workstation.
 * Provides lookup by name (including legacy theme migration aliases),
 * categorization into dark and light styles, and fallback defaults.
 */
object ThemeRegistry {

    private val builtInThemes: List<UmbrixThemeSpec> = listOf(
        DarkCarbonTheme,
        CatppuccinMochaTheme,
        TokyoNightTheme,
        OneDarkProTheme,
        DraculaTheme,
        GitHubLightTheme,
        CatppuccinLatteTheme,
        HighContrastTheme
    )

    private val legacyThemeAliases: Map<String, String> = mapOf(
        "midnight blue" to "Tokyo Night",
        "nord" to "Tokyo Night",
        "solarized dark" to "Catppuccin Mocha",
        "sublime monokai" to "One Dark Pro",
        "light ivory" to "GitHub Light",
        "solarized light" to "Catppuccin Latte"
    )

    /** Returns all available built-in themes in display order. */
    fun allThemes(): List<UmbrixThemeSpec> = builtInThemes

    /** Returns only themes where isDark is true. */
    fun darkThemes(): List<UmbrixThemeSpec> = builtInThemes.filter { it.isDark }

    /** Returns only themes where isDark is false. */
    fun lightThemes(): List<UmbrixThemeSpec> = builtInThemes.filter { !it.isDark }

    /**
     * Finds a theme by its unique name, display name, or retired legacy alias (case-insensitive),
     * or returns null if no matching theme or alias exists.
     */
    fun findByName(name: String): UmbrixThemeSpec? {
        val directMatch = builtInThemes.find {
            it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true)
        }
        if (directMatch != null) {
            return directMatch
        }
        val canonicalName = legacyThemeAliases[name.trim().lowercase()] ?: return null
        return builtInThemes.find { it.name == canonicalName }
    }

    /** Resolves a theme name (or legacy alias) to its canonical active theme name, falling back to default. */
    fun resolveCanonicalName(name: String): String = findByName(name)?.name ?: defaultTheme().name

    /** The canonical fallback theme when no preference is configured. */
    fun defaultTheme(): UmbrixThemeSpec = DarkCarbonTheme
}
