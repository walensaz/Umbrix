package umbrix.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import umbrix.ui.theme.themes.DarkCarbonTheme

/**
 * CompositionLocal key holding the active [UmbrixThemeSpec].
 * Defaults to [DarkCarbonTheme] if accessed outside an explicit provider.
 */
val LocalUmbrixTheme = staticCompositionLocalOf<UmbrixThemeSpec> {
    DarkCarbonTheme
}

/**
 * Ambient composition local holding active typography configuration.
 */
val LocalUmbrixFonts = staticCompositionLocalOf<FontSpec> {
    FontSpec()
}

/**
 * Tracks the UI font scale multiplier already applied by an enclosing [UmbrixThemedApplication]
 * so nested windows/dialogs do not compound-scale [androidx.compose.ui.platform.LocalDensity].
 */
internal val LocalUmbrixAppliedUiFontScale = staticCompositionLocalOf<Float> {
    1f
}

/**
 * Accessor object for querying current typography within composables.
 */
object UmbrixFonts {
    val current: FontSpec
        @Composable
        @ReadOnlyComposable
        get() = LocalUmbrixFonts.current
}

/**
 * Public accessor object providing idiomatic syntax for theme tokens in composable functions:
 * `UmbrixTheme.colors.surfacePanel`, `UmbrixTheme.fonts.editorFontSizePt`,
 * `UmbrixTheme.editorFontFamily`, `UmbrixTheme.uiFontFamily`.
 */
object UmbrixTheme {
    val colors: UmbrixThemeSpec
        @Composable
        @ReadOnlyComposable
        get() = LocalUmbrixTheme.current

    val fonts: FontSpec
        @Composable
        @ReadOnlyComposable
        get() = LocalUmbrixFonts.current

    val editorFontFamily: FontFamily
        @Composable
        get() {
            val familyName = fonts.editorFontFamily
            return remember(familyName) {
                EditorTypography.resolvedEditorFontFamily(familyName)
            }
        }

    val uiFontFamily: FontFamily
        @Composable
        get() {
            val familyName = fonts.uiFontFamily
            return remember(familyName) {
                EditorTypography.resolvedUiFontFamily(familyName)
            }
        }
}
