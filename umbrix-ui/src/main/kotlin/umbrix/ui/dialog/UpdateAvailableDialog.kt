package umbrix.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import umbrix.core.version.UpdateReleaseInfo
import umbrix.ui.components.Badge
import umbrix.ui.components.UmbrixModalCard
import umbrix.ui.theme.UmbrixTheme
import umbrix.ui.toast.ToastManager
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI

/**
 * Compact modal notifying the user that a newer Umbrix Workstation release is available on GitHub.
 *
 * Displays the version transition, a compact scrollable changelog parsed from the GitHub Release
 * notes, a direct link to open the release page in the browser, and a "Do Not Show Again" action
 * that disables automatic startup update checks.
 */
@Composable
fun UpdateAvailableDialog(
    releaseInfo: UpdateReleaseInfo,
    onDisableAutoChecks: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = UmbrixTheme.colors
    val changelogLines = releaseInfo.changelogLinesJava()

    UmbrixModalCard(
        title = "Update Available",
        onDismiss = onDismiss,
        width = 520.dp,
        showCloseButton = true,
        isScrollable = false,
        actions = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = {
                    onDisableAutoChecks()
                    onDismiss()
                }) {
                    Text("Do Not Show Again", fontSize = 12.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Later", fontSize = 12.sp)
                    }
                    DefaultButton(onClick = {
                        openExternalReleaseUrl(releaseInfo.releaseUrl())
                        onDismiss()
                    }) {
                        Text("Open Release Page ↗", fontSize = 12.sp)
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Version Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "${releaseInfo.releaseName()} is available",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    val dateSuffix = if (releaseInfo.publishedDate().isNotBlank()) {
                        "  •  Released ${releaseInfo.publishedDate()}"
                    } else {
                        ""
                    }
                    Text(
                        text = "Installed: v${releaseInfo.currentVersion()}  →  Latest: v${releaseInfo.latestVersion()}$dateSuffix",
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.textSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Badge(
                    label = "NEW RELEASE",
                    textColor = colors.badgeSuccessText,
                    backgroundColor = colors.badgeSuccessBackground
                )
            }

            // Compact What's New Changelog Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfacePanel)
                    .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WHAT'S NEW",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    Text(
                        text = "GitHub Release Notes",
                        fontSize = 10.5.sp,
                        color = colors.textMuted
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (changelogLines.isEmpty()) {
                        Text(
                            text = "• View full release notes and installers on the GitHub Release page.",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        for (line in changelogLines) {
                            Text(
                                text = "• $line",
                                fontSize = 12.sp,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }

            Text(
                text = "Clicking \"Do Not Show Again\" disables automatic startup checks. You can always check manually under Help → Check for Updates.",
                fontSize = 10.5.sp,
                color = colors.textMuted
            )
        }
    }
}

internal fun openExternalReleaseUrl(url: String) {
    try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
            ToastManager.info("Opened release page in your browser.")
            return
        }
    } catch (_: Throwable) {
        // Fallback to copying the URL below
    }
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(url), null)
        ToastManager.info("Copied release URL to clipboard: $url")
    } catch (_: Throwable) {
        ToastManager.warn("Open release page manually: $url")
    }
}
