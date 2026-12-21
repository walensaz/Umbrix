package umbrix.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeRegistryTest {

    @Test
    fun testAllThemesRegistered() {
        val themes = ThemeRegistry.allThemes()
        assertEquals(8, themes.size, "ThemeRegistry must contain exactly 8 curated built-in themes")
    }

    @Test
    fun testDarkAndLightCounts() {
        val dark = ThemeRegistry.darkThemes()
        val light = ThemeRegistry.lightThemes()
        assertEquals(6, dark.size, "Must have 6 dark theme presets (5 dark + High Contrast)")
        assertEquals(2, light.size, "Must have 2 light theme presets")
        assertEquals(8, dark.size + light.size)
        assertTrue(dark.all { it.isDark })
        assertTrue(light.all { !it.isDark })
    }

    @Test
    fun testFindByName() {
        assertNotNull(ThemeRegistry.findByName("Dark Carbon"))
        assertNotNull(ThemeRegistry.findByName("dark carbon"))
        assertNotNull(ThemeRegistry.findByName("Catppuccin Mocha"))
        assertNotNull(ThemeRegistry.findByName("Tokyo Night"))
        assertNotNull(ThemeRegistry.findByName("One Dark Pro"))
        assertNotNull(ThemeRegistry.findByName("Dracula"))
        assertNotNull(ThemeRegistry.findByName("GitHub Light"))
        assertNotNull(ThemeRegistry.findByName("Catppuccin Latte"))
        assertNotNull(ThemeRegistry.findByName("High Contrast"))
        assertNotNull(ThemeRegistry.findByName("High Contrast (AAA)"))
        // Legacy aliases still resolve cleanly for existing user settings
        assertEquals("Tokyo Night", ThemeRegistry.findByName("Midnight Blue")?.name)
        assertEquals("Tokyo Night", ThemeRegistry.findByName("Nord")?.name)
        assertEquals("Catppuccin Mocha", ThemeRegistry.findByName("Solarized Dark")?.name)
        assertEquals("One Dark Pro", ThemeRegistry.findByName("Sublime Monokai")?.name)
        assertEquals("GitHub Light", ThemeRegistry.findByName("Light Ivory")?.name)
        assertEquals("Catppuccin Latte", ThemeRegistry.findByName("Solarized Light")?.name)
        assertNull(ThemeRegistry.findByName("NonExistentTheme"))
    }

    @Test
    fun testDefaultTheme() {
        val defaultTheme = ThemeRegistry.defaultTheme()
        assertEquals("Dark Carbon", defaultTheme.name)
        assertTrue(defaultTheme.isDark)
    }

    @Test
    fun testThemeNamesAreUnique() {
        val names = ThemeRegistry.allThemes().map { it.name }
        assertEquals(names.distinct().size, names.size, "All theme names must be distinct")
        val displayNames = ThemeRegistry.allThemes().map { it.displayName }
        assertEquals(displayNames.distinct().size, displayNames.size, "All display names must be distinct")
    }

    @Test
    fun testThemesTokenCompleteness() {
        for (theme in ThemeRegistry.allThemes()) {
            assertNotNull(theme.name)
            assertNotNull(theme.displayName)
            assertNotNull(theme.surface)
            assertNotNull(theme.surfacePanel)
            assertNotNull(theme.surfaceElevated)
            assertNotNull(theme.surfaceGutter)
            assertNotNull(theme.surfaceScrollbarTrack)
            assertNotNull(theme.textPrimary)
            assertNotNull(theme.textEditor)
            assertNotNull(theme.textMuted)
            assertNotNull(theme.textDimmed)
            assertNotNull(theme.accentPrimary)
            assertNotNull(theme.accentSecondary)
            assertNotNull(theme.severityError)
            assertNotNull(theme.severityWarn)
            assertNotNull(theme.severityInfo)
            assertNotNull(theme.severityDebug)
            assertNotNull(theme.severityTrace)
            assertNotNull(theme.searchHighlightActive)
            assertNotNull(theme.searchHighlightInactive)
            assertNotNull(theme.searchTextActive)
            assertNotNull(theme.searchTextInactive)
            assertNotNull(theme.selectionBackground)
        }
    }
}
