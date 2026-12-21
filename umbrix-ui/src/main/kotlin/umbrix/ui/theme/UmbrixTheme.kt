package umbrix.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.intui.standalone.theme.IntUiTheme
import org.jetbrains.jewel.intui.standalone.theme.createDefaultTextStyle
import org.jetbrains.jewel.intui.standalone.theme.createEditorTextStyle
import org.jetbrains.jewel.intui.standalone.theme.darkThemeDefinition
import org.jetbrains.jewel.intui.standalone.theme.default
import org.jetbrains.jewel.intui.standalone.theme.lightThemeDefinition
import org.jetbrains.jewel.ui.ComponentStyling
import umbrix.ui.theme.themes.DarkCarbonTheme

/**
 * Top-level application theme wrapper.
 *
 * Configures JetBrains Jewel's [IntUiTheme] based on [UmbrixThemeSpec.isDark] and [FontSpec]
 * (injecting custom UI/editor typography and UI font scale), and provides [UmbrixThemeSpec]
 * via [LocalUmbrixTheme] and [FontSpec] via [LocalUmbrixFonts].
 */
@Composable
fun UmbrixThemedApplication(
    theme: UmbrixThemeSpec = DarkCarbonTheme,
    fonts: FontSpec = FontSpec(),
    content: @Composable () -> Unit
) {
    val uiFontFamily = remember(fonts.uiFontFamily) {
        EditorTypography.resolvedUiFontFamily(fonts.uiFontFamily)
    }
    val editorFontFamily = remember(fonts.editorFontFamily) {
        EditorTypography.resolvedEditorFontFamily(fonts.editorFontFamily)
    }
    val uiFontScale = (fonts.uiFontSizePt / FontSpec.DEFAULT_UI_FONT_SIZE).coerceIn(0.75f, 1.6f)
    val currentDensity = LocalDensity.current
    val baseFontScale = currentDensity.fontScale / LocalUmbrixAppliedUiFontScale.current
    val scaledDensity = remember(currentDensity.density, baseFontScale, uiFontScale) {
        Density(density = currentDensity.density, fontScale = baseFontScale * uiFontScale)
    }

    val defaultTextStyle = remember(uiFontFamily) {
        JewelTheme.createDefaultTextStyle(fontFamily = uiFontFamily)
    }
    val editorTextStyle = remember(editorFontFamily, fonts.enableLigatures) {
        JewelTheme.createEditorTextStyle(
            fontFamily = editorFontFamily,
            fontFeatureSettings = EditorTypography.resolveFontFeatureSettings(fonts.enableLigatures)
        )
    }
    val themeDefinition = if (theme.isDark) {
        JewelTheme.darkThemeDefinition(
            defaultTextStyle = defaultTextStyle,
            editorTextStyle = editorTextStyle
        )
    } else {
        JewelTheme.lightThemeDefinition(
            defaultTextStyle = defaultTextStyle,
            editorTextStyle = editorTextStyle
        )
    }

    IntUiTheme(theme = themeDefinition, styling = ComponentStyling.default()) {
        CompositionLocalProvider(
            LocalDensity provides scaledDensity,
            LocalUmbrixAppliedUiFontScale provides uiFontScale,
            LocalUmbrixTheme provides theme,
            LocalUmbrixFonts provides fonts,
            androidx.compose.material.LocalTextStyle provides defaultTextStyle
        ) {
            content()
        }
    }
}

/**
 * Backward-compatible entrypoint matching earlier call sites.
 */
@Composable
fun UmbrixTheme(
    theme: UmbrixThemeSpec = DarkCarbonTheme,
    fonts: FontSpec = FontSpec(),
    content: @Composable () -> Unit
) {
    UmbrixThemedApplication(theme = theme, fonts = fonts, content = content)
}
