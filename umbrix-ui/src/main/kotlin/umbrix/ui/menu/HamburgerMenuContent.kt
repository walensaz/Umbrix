package umbrix.ui.menu

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import umbrix.ui.dialog.SettingsCategory
import umbrix.ui.settings.ViewportLayoutMode
import umbrix.ui.settings.WorkstationSettings
import umbrix.ui.theme.ThemeRegistry
import umbrix.ui.theme.UmbrixTheme
import java.io.File

/**
 * Declarative content tree of the workstation hamburger menu.
 *
 * Keeps high-frequency daily actions at root level (~10 rows) and groups secondary operations
 * into cascading category submenus (`Workspace`, `Plugins`, `Navigate & Investigate`, `View`, `Help`)
 * so the root menu stays compact even at minimum window height. Low-frequency diagnostic and
 * granular view controls live in [umbrix.ui.dialog.SettingsDialog], reachable via deep-link rows.
 *
 * All checkmark/radio state is derived from the [settings] snapshot, so the menu always reflects
 * persisted preferences. Theme entries are generated from [ThemeRegistry] (Dark → Light → High Contrast)
 * so newly registered presets appear without touching this file.
 *
 * @param settings Current workstation settings (theme, viewport mode, view toggles, recent files).
 * @param activeDocumentTitle Active document title for contextual labels (export, go-to).
 * @param isBookmarkFilterActive Whether the active tab is currently filtered to bookmarked lines.
 * @param onDismissMenu Invoked when a non-[MenuAction] entry (such as a plugin action) should close the menu.
 * @param onAction Invoked for every terminal (leaf) core menu row.
 */
@Composable
fun ColumnScope.HamburgerMenuContent(
    settings: WorkstationSettings,
    activeDocumentTitle: String? = null,
    isBookmarkFilterActive: Boolean = false,
    onDismissMenu: () -> Unit = {},
    onAction: (MenuAction) -> Unit
) {
    // --- Section 1: File & Workspace ---
    UmbrixMenuItem(
        text = "Open File...",
        shortcut = "Ctrl+O",
        icon = { UmbrixMenuGlyph("📂") },
        onClick = { onAction(MenuAction.OpenFile) }
    )

    UmbrixSubMenu(
        text = "Open Recent",
        icon = { UmbrixMenuGlyph("🕘") }
    ) {
        if (settings.recentFiles.isEmpty()) {
            UmbrixMenuItem(
                text = "(No Recent Files)",
                enabled = false,
                onClick = {}
            )
        } else {
            settings.recentFiles.take(WorkstationSettings.MAX_RECENT_FILES).forEach { recentFilePath ->
                UmbrixMenuItem(
                    text = recentFileLabel(recentFilePath),
                    hoverKey = recentFilePath,
                    onClick = { onAction(MenuAction.OpenRecentFile(recentFilePath)) }
                )
            }
            UmbrixMenuSeparator()
            UmbrixMenuItem(
                text = "Clear Recent Files",
                onClick = { onAction(MenuAction.ClearRecentFiles) }
            )
        }
    }

    UmbrixSubMenu(
        text = "Workspace",
        icon = { UmbrixMenuGlyph("🗂") }
    ) {
        UmbrixMenuItem(
            text = "New Scratchpad Buffer",
            shortcut = "Ctrl+N",
            icon = { UmbrixMenuGlyph("📝") },
            onClick = { onAction(MenuAction.NewScratchpad) }
        )

        UmbrixMenuItem(
            text = "Manage Scratchpads...",
            shortcut = "Ctrl+Alt+S",
            icon = { UmbrixMenuGlyph("📋") },
            onClick = { onAction(MenuAction.OpenScratchpadManager) }
        )

        UmbrixMenuSeparator()

        val exportLabel = if (!activeDocumentTitle.isNullOrBlank()) {
            "Export Sub-File ($activeDocumentTitle)..."
        } else {
            "Export Sub-File..."
        }
        UmbrixMenuItem(
            text = exportLabel,
            shortcut = "Ctrl+Shift+S",
            icon = { UmbrixMenuGlyph("⤓") },
            onClick = { onAction(MenuAction.ExportSubFile) }
        )
    }

    val pluginActions = remember {
        try {
            umbrix.core.plugin.PluginManager.instance().hamburgerMenuActions()
        } catch (_: Throwable) {
            emptyList<umbrix.plugin.api.action.PluginAction>()
        }
    }
    if (pluginActions.isNotEmpty()) {
        val groupedPluginActions = remember(pluginActions) {
            pluginActions.groupBy { it.category().ifBlank { "General" } }.values.toList()
        }
        UmbrixSubMenu(
            text = "Plugins",
            icon = { UmbrixMenuGlyph("🧩") }
        ) {
            groupedPluginActions.forEachIndexed { groupIndex, actionsInGroup ->
                if (groupIndex > 0) {
                    UmbrixMenuSeparator()
                }
                for (pluginAction in actionsInGroup) {
                    UmbrixMenuItem(
                        text = pluginAction.label(),
                        hoverKey = pluginAction.actionId(),
                        shortcut = pluginAction.shortcutHint().ifEmpty { null },
                        icon = { UmbrixMenuGlyph(pluginAction.iconGlyph()) },
                        onClick = {
                            onDismissMenu()
                            val controller = umbrix.core.plugin.PluginManager.instance().getWorkspaceController()
                            val invocation = umbrix.plugin.api.action.PluginActionInvocation(
                                controller.activeSession(),
                                controller,
                                0L,
                                java.lang.foreign.MemorySegment.NULL,
                                "",
                                ""
                            )
                            try {
                                pluginAction.invoke(invocation)
                            } catch (_: Throwable) {}
                        }
                    )
                }
            }
        }
    }

    UmbrixMenuSeparator()

    // --- Section 2: Search & Investigation ---
    UmbrixMenuItem(
        text = "Command Palette...",
        shortcut = "Ctrl+Shift+P",
        icon = { UmbrixMenuGlyph("⌘") },
        onClick = { onAction(MenuAction.CommandPalette) }
    )

    UmbrixMenuItem(
        text = "Find...",
        shortcut = "Ctrl+F",
        icon = { UmbrixMenuGlyph("🔍") },
        onClick = { onAction(MenuAction.Find) }
    )

    UmbrixMenuItem(
        text = "Diagnostic Templates...",
        icon = { UmbrixMenuGlyph("🩺") },
        onClick = { onAction(MenuAction.OpenDiagnosticTemplates) }
    )

    UmbrixSubMenu(
        text = "Navigate & Investigate",
        icon = { UmbrixMenuGlyph("🧭") }
    ) {
        val goToLabel = if (!activeDocumentTitle.isNullOrBlank()) {
            "Go To Line / Timestamp ($activeDocumentTitle)..."
        } else {
            "Go To Line / Timestamp..."
        }
        UmbrixMenuItem(
            text = goToLabel,
            shortcut = "Ctrl+G",
            icon = { UmbrixMenuGlyph("⏩") },
            onClick = { onAction(MenuAction.GoToLineTimestamp) }
        )

        UmbrixMenuItem(
            text = "Temporal Range...",
            shortcut = "Ctrl+T",
            icon = { UmbrixMenuGlyph("🕐") },
            onClick = { onAction(MenuAction.TemporalRange) }
        )

        UmbrixMenuItem(
            text = "Incident Timeline Drawer",
            shortcut = "Ctrl+Shift+T",
            icon = { UmbrixMenuGlyph("⏱") },
            onClick = { onAction(MenuAction.ToggleTimelineDrawer) }
        )

        UmbrixMenuSeparator()

        UmbrixMenuItem(
            text = "Manage Bookmarks...",
            shortcut = "F2",
            icon = { UmbrixMenuGlyph("📌") },
            onClick = { onAction(MenuAction.ManageBookmarks) }
        )

        UmbrixMenuItem(
            text = if (isBookmarkFilterActive) "Show All Lines (Exit Bookmark Filter)" else "Filter View to Bookmarks",
            shortcut = "Ctrl+Alt+B",
            icon = { UmbrixMenuGlyph("🏷") },
            onClick = { onAction(MenuAction.ToggleBookmarkFilter) }
        )
    }

    UmbrixMenuSeparator()

    // --- Section 3: View, Settings & Help ---
    UmbrixSubMenu(
        text = "View",
        icon = { UmbrixMenuGlyph("👁") }
    ) {
        ViewportLayoutMode.entries.forEach { layoutMode ->
            UmbrixMenuItem(
                text = layoutMode.displayLabel,
                selected = settings.viewportMode == layoutMode,
                onClick = { onAction(MenuAction.SetViewportMode(layoutMode)) }
            )
        }

        UmbrixMenuSeparator()

        ViewToggle.entries
            .filter { it.showInQuickMenu }
            .forEach { viewToggle ->
                UmbrixMenuItem(
                    text = viewToggle.displayLabel,
                    checked = MenuSettingsReducer.isToggleEnabled(viewToggle, settings),
                    onClick = { onAction(MenuAction.ToggleView(viewToggle)) }
                )
            }

        UmbrixMenuSeparator()

        UmbrixSubMenu(
            text = "Theme",
            icon = { UmbrixMenuGlyph("🎨") }
        ) {
            val activeThemeName = (ThemeRegistry.findByName(settings.themeName) ?: ThemeRegistry.defaultTheme()).name
            val themeGroups = remember {
                val highContrastThemes = ThemeRegistry.allThemes().filter { it.name.contains("High Contrast", ignoreCase = true) }
                listOf(
                    ThemeRegistry.darkThemes() - highContrastThemes.toSet(),
                    ThemeRegistry.lightThemes() - highContrastThemes.toSet(),
                    highContrastThemes
                ).filter { it.isNotEmpty() }
            }

            themeGroups.forEachIndexed { groupIndex, themesInGroup ->
                if (groupIndex > 0) {
                    UmbrixMenuSeparator()
                }
                themesInGroup.forEach { theme ->
                    UmbrixMenuItem(
                        text = theme.displayName,
                        hoverKey = theme.name,
                        selected = theme.name == activeThemeName,
                        onClick = { onAction(MenuAction.SetTheme(theme.name)) }
                    )
                }
            }
        }

        UmbrixMenuSeparator()

        UmbrixMenuItem(
            text = "More View Settings...",
            icon = { UmbrixMenuGlyph("⚙") },
            onClick = { onAction(MenuAction.OpenSettings(SettingsCategory.VIEW)) }
        )
    }

    UmbrixMenuItem(
        text = "Settings...",
        shortcut = "Ctrl+,",
        icon = { UmbrixMenuGlyph("⚙") },
        onClick = { onAction(MenuAction.OpenSettings()) }
    )

    UmbrixSubMenu(
        text = "Help",
        icon = { UmbrixMenuGlyph("❓") }
    ) {
        UmbrixMenuItem(
            text = "Keyboard Shortcuts",
            shortcut = "F1",
            icon = { UmbrixMenuGlyph("⌨") },
            onClick = { onAction(MenuAction.KeyboardShortcuts) }
        )

        UmbrixMenuItem(
            text = "Diagnostics & Support...",
            icon = { UmbrixMenuGlyph("🩺") },
            onClick = { onAction(MenuAction.OpenSettings(SettingsCategory.DIAGNOSTICS)) }
        )

        UmbrixMenuSeparator()

        UmbrixMenuItem(
            text = "Check for Updates...",
            icon = { UmbrixMenuGlyph("🔄") },
            onClick = { onAction(MenuAction.CheckForUpdates) }
        )

        UmbrixMenuItem(
            text = "About Umbrix",
            icon = { UmbrixMenuGlyph("ℹ") },
            onClick = { onAction(MenuAction.About) }
        )
    }

    UmbrixMenuSeparator()

    // --- Section 4: Exit ---
    UmbrixMenuItem(
        text = "Exit",
        shortcut = "Alt+F4",
        icon = { UmbrixMenuGlyph("✕", tint = UmbrixTheme.colors.severityError) },
        onClick = { onAction(MenuAction.Exit) }
    )
}

/** "file.log — C:\parent\dir": file name first so ellipsis truncation hides the least useful part. */
internal fun recentFileLabel(filePath: String): String {
    val recentFile = File(filePath)
    val parentDirectory = recentFile.parent
    return if (parentDirectory.isNullOrEmpty()) recentFile.name else "${recentFile.name}  —  $parentDirectory"
}
