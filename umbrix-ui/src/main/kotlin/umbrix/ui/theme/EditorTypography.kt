package umbrix.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import java.awt.GraphicsEnvironment
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves hardware-rendered monospace and UI typography across Windows, macOS, and Linux,
 * backed by bundled OFL TrueType fonts (JetBrains Mono & Inter) with deterministic system fallbacks.
 */
@OptIn(ExperimentalTextApi::class)
object EditorTypography {

    const val SYSTEM_DEFAULT_FONT: String = "System Default"

    private val FallbackEditorMonospaceFonts = listOf(
        "JetBrains Mono",
        "Cascadia Code",
        "Consolas",
        "SF Mono",
        "Menlo",
        "Monaco",
        "DejaVu Sans Mono"
    )

    private val CuratedProportionalUiFonts = listOf(
        "Segoe UI",
        "SF Pro Text",
        "Roboto",
        "Ubuntu",
        "Cantarell",
        "Noto Sans",
        "Helvetica Neue",
        "Arial",
        "Verdana",
        "Tahoma"
    )

    private val FallbackUiProportionalFonts = listOf(
        "Inter",
        "Segoe UI",
        "SF Pro Text",
        "Ubuntu",
        "Cantarell",
        "Helvetica Neue",
        "Arial"
    )

    private val editorFontCache = ConcurrentHashMap<String, FontFamily>()
    private val uiFontCache = ConcurrentHashMap<String, FontFamily>()

    private val bundledJetBrainsMonoFonts: List<Font> by lazy {
        loadBundledFontSet(
            familyFallbackName = "JetBrains Mono",
            specs = listOf(
                Triple("fonts/JetBrainsMono-Regular.ttf", FontWeight.Normal, FontStyle.Normal),
                Triple("fonts/JetBrainsMono-Medium.ttf", FontWeight.Medium, FontStyle.Normal),
                Triple("fonts/JetBrainsMono-SemiBold.ttf", FontWeight.SemiBold, FontStyle.Normal),
                Triple("fonts/JetBrainsMono-Bold.ttf", FontWeight.Bold, FontStyle.Normal),
                Triple("fonts/JetBrainsMono-Italic.ttf", FontWeight.Normal, FontStyle.Italic)
            )
        )
    }

    private val bundledInterFonts: List<Font> by lazy {
        loadBundledFontSet(
            familyFallbackName = "Inter",
            specs = listOf(
                Triple("fonts/Inter-Regular.ttf", FontWeight.Normal, FontStyle.Normal),
                Triple("fonts/Inter-Medium.ttf", FontWeight.Medium, FontStyle.Normal),
                Triple("fonts/Inter-SemiBold.ttf", FontWeight.SemiBold, FontStyle.Normal),
                Triple("fonts/Inter-Bold.ttf", FontWeight.Bold, FontStyle.Normal)
            )
        )
    }

    private fun loadBundledFontSet(
        familyFallbackName: String,
        specs: List<Triple<String, FontWeight, FontStyle>>
    ): List<Font> {
        val loaded = buildList {
            for ((resourcePath, weight, style) in specs) {
                val font = try {
                    if (resourceExists(resourcePath)) {
                        Font(resource = resourcePath, weight = weight, style = style)
                    } else {
                        null
                    }
                } catch (_: Throwable) {
                    null
                }
                if (font != null) {
                    add(font)
                }
            }
        }
        return if (loaded.isNotEmpty()) {
            loaded
        } else {
            listOf(
                SystemFont(familyFallbackName, FontWeight.Normal, FontStyle.Normal),
                SystemFont(familyFallbackName, FontWeight.Medium, FontStyle.Normal),
                SystemFont(familyFallbackName, FontWeight.SemiBold, FontStyle.Normal),
                SystemFont(familyFallbackName, FontWeight.Bold, FontStyle.Normal)
            )
        }
    }

    private fun resourceExists(resourcePath: String): Boolean {
        val contextLoader = Thread.currentThread().contextClassLoader
        val ownLoader = EditorTypography::class.java.classLoader
        return (contextLoader?.getResource(resourcePath) != null) ||
            (ownLoader?.getResource(resourcePath) != null)
    }

    private fun buildSystemFontFamilyEntries(familyName: String): List<Font> {
        return listOf(
            SystemFont(familyName, FontWeight.Normal, FontStyle.Normal),
            SystemFont(familyName, FontWeight.Medium, FontStyle.Normal),
            SystemFont(familyName, FontWeight.SemiBold, FontStyle.Normal),
            SystemFont(familyName, FontWeight.Bold, FontStyle.Normal)
        )
    }

    /**
     * Default monospace editor font family, backed by bundled JetBrains Mono and OS fallbacks.
     */
    val editorFontFamily: FontFamily
        get() = resolvedEditorFontFamily("JetBrains Mono")

    /**
     * Resolves the monospace editor font family, prepending [userChoice] (or bundled JetBrains Mono)
     * before the platform fallback chain. Results are cached by normalized family name.
     */
    fun resolvedEditorFontFamily(userChoice: String): FontFamily {
        val trimmed = userChoice.trim()
        val cacheKey = trimmed.lowercase()
        return editorFontCache.computeIfAbsent(cacheKey) {
            val fonts = buildList {
                if (trimmed.isNotBlank()) {
                    if (trimmed.equals("JetBrains Mono", ignoreCase = true)) {
                        addAll(bundledJetBrainsMonoFonts)
                    } else {
                        addAll(buildSystemFontFamilyEntries(trimmed))
                    }
                }
                FallbackEditorMonospaceFonts.forEach { fallbackName ->
                    if (!fallbackName.equals(trimmed, ignoreCase = true)) {
                        if (fallbackName.equals("JetBrains Mono", ignoreCase = true)) {
                            addAll(bundledJetBrainsMonoFonts)
                        } else {
                            add(SystemFont(fallbackName))
                        }
                    }
                }
            }
            FontFamily(fonts)
        }
    }

    /**
     * Resolves the proportional UI font family for chrome elements, supporting `"System Default"`,
     * bundled `"Inter"`, or any installed OS proportional font. Results are cached by normalized name.
     */
    fun resolvedUiFontFamily(userChoice: String): FontFamily {
        val trimmed = userChoice.trim()
        val cacheKey = if (trimmed.isBlank()) SYSTEM_DEFAULT_FONT.lowercase() else trimmed.lowercase()
        return uiFontCache.computeIfAbsent(cacheKey) {
            val fonts = buildList {
                if (trimmed.isBlank() || trimmed.equals(SYSTEM_DEFAULT_FONT, ignoreCase = true)) {
                    addPlatformDefaultUiFonts(this)
                } else if (trimmed.equals("Inter", ignoreCase = true)) {
                    addAll(bundledInterFonts)
                } else {
                    addAll(buildSystemFontFamilyEntries(trimmed))
                }

                FallbackUiProportionalFonts.forEach { fallbackName ->
                    if (!fallbackName.equals(trimmed, ignoreCase = true)) {
                        if (fallbackName.equals("Inter", ignoreCase = true)) {
                            addAll(bundledInterFonts)
                        } else {
                            add(SystemFont(fallbackName))
                        }
                    }
                }
            }
            FontFamily(fonts)
        }
    }

    private fun addPlatformDefaultUiFonts(target: MutableList<Font>) {
        val osName = System.getProperty("os.name", "").lowercase()
        when {
            osName.contains("win") -> {
                target.addAll(buildSystemFontFamilyEntries("Segoe UI"))
                target.addAll(bundledInterFonts)
            }
            osName.contains("mac") -> {
                target.addAll(buildSystemFontFamilyEntries("SF Pro Text"))
                target.addAll(bundledInterFonts)
            }
            else -> {
                target.addAll(bundledInterFonts)
                target.addAll(buildSystemFontFamilyEntries("Ubuntu"))
                target.addAll(buildSystemFontFamilyEntries("Cantarell"))
            }
        }
    }

    /**
     * Configures OpenType font feature settings based on ligature preference.
     * When disabled, explicitly turns off 'liga' and 'calt' to ensure operators
     * like '!=', '->', and '<=' render as individual distinct glyphs.
     */
    fun resolveFontFeatureSettings(enableLigatures: Boolean): String {
        return if (enableLigatures) {
            "\"liga\" 1, \"calt\" 1"
        } else {
            "\"liga\" 0, \"calt\" 0"
        }
    }

    private val installedFontFamilyNames: Set<String> by lazy {
        try {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    /**
     * Queries the local JVM graphics environment for all installed system monospace fonts,
     * always keeping bundled `"JetBrains Mono"` first.
     */
    val availableSystemMonospaceFonts: List<String> by lazy {
        queryMonospaceFontFamilies()
    }

    /**
     * Dynamically queries available clean sans-serif UI fonts from the host OS, always
     * prepending `"System Default"` and bundled `"Inter"`.
     */
    val availableSystemProportionalFonts: List<String> by lazy {
        queryProportionalUiFontFamilies()
    }

    private fun queryMonospaceFontFamilies(): List<String> {
        val allFonts = installedFontFamilyNames.toList()
        val knownMonoIdentifiers = setOf(
            "mono", "code", "console", "consolas", "typewriter", "fixed",
            "courier", "source code", "fira", "jetbrains", "cascadia", "hack",
            "inconsolata", "menlo", "monaco", "dejavu sans mono"
        )

        val detectedMono = allFonts.filter { fontName ->
            val lower = fontName.lowercase()
            knownMonoIdentifiers.any { identifier -> lower.contains(identifier) }
        }.sorted()

        return (listOf("JetBrains Mono", "Cascadia Code", "Consolas") + detectedMono).distinct()
    }

    private fun queryProportionalUiFontFamilies(): List<String> {
        val installedByLower = installedFontFamilyNames.associateBy { it.lowercase() }
        val installedCurated = CuratedProportionalUiFonts.mapNotNull { candidate ->
            installedByLower[candidate.lowercase()]
        }
        return (listOf(SYSTEM_DEFAULT_FONT, "Inter") + installedCurated).distinct()
    }
}
