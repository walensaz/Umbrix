package umbrix.ui.dialog.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.jewel.ui.Orientation
import org.jetbrains.jewel.ui.component.Checkbox
import org.jetbrains.jewel.ui.component.Divider
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import umbrix.ui.theme.UmbrixTheme

/**
 * Settings tab: Diagnostics, forensic report generation, issue templates, and workstation logs access.
 */
@Composable
fun DiagnosticsSettingsTab(
    checkForUpdatesOnStartup: Boolean = true,
    onCheckForUpdatesOnStartupChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onOpenDiagnosticTemplates: () -> Unit,
    onGenerateDiagnosticReport: () -> Unit,
    onOpenLogsFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Diagnostics & Support",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = UmbrixTheme.colors.textPrimary
        )

        // 1. Release Updates
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Release Updates",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = UmbrixTheme.colors.textSecondary
            )
            Text(
                text = "Check GitHub Releases once per day on startup for newer Umbrix Workstation builds. Fails silently on offline or air-gapped machines.",
                fontSize = 12.sp,
                color = UmbrixTheme.colors.textMuted
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = checkForUpdatesOnStartup,
                    onCheckedChange = onCheckForUpdatesOnStartupChange
                )
                Text(
                    text = "Automatically check for updates on startup (once per day)",
                    fontSize = 12.sp,
                    color = UmbrixTheme.colors.textPrimary
                )
            }
            Row {
                OutlinedButton(onClick = onCheckForUpdatesNow) {
                    Text("Check for Updates Now")
                }
            }
        }

        Divider(Orientation.Horizontal)

        // 2. Diagnostic Issue Templates
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Diagnostic Issue Templates",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = UmbrixTheme.colors.textSecondary
            )
            Text(
                text = "Run, create, and share portable JSON triage checklists for repeatable log issues (~/.umbrix/templates/ with starter defaults and team-shared folders — also exposed to AI agents via MCP tools).",
                fontSize = 12.sp,
                color = UmbrixTheme.colors.textMuted
            )
            Row {
                OutlinedButton(onClick = onOpenDiagnosticTemplates) {
                    Text("Open Diagnostic Issue Templates...")
                }
            }
        }

        Divider(Orientation.Horizontal)

        // 2. Forensic Diagnostic Report
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Forensic Diagnostic Report",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = UmbrixTheme.colors.textSecondary
            )
            Text(
                text = "Capture a sanitized snapshot of JVM runtime flags, SIMD vector width, off-heap memory metrics, and active session telemetry for troubleshooting.",
                fontSize = 12.sp,
                color = UmbrixTheme.colors.textMuted
            )
            Row {
                OutlinedButton(onClick = onGenerateDiagnosticReport) {
                    Text("Generate Diagnostic Report")
                }
            }
        }

        Divider(Orientation.Horizontal)

        // 3. Workstation Logs Directory
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Workstation Logs Folder",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = UmbrixTheme.colors.textSecondary
            )
            Text(
                text = "Open the local directory (~/.umbrix/logs/) containing asynchronous SLF4J workstation logs and crash reports.",
                fontSize = 12.sp,
                color = UmbrixTheme.colors.textMuted
            )
            Row {
                OutlinedButton(onClick = onOpenLogsFolder) {
                    Text("Open Logs Folder")
                }
            }
        }
    }
}
