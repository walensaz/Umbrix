package umbrix.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.jewel.ui.Orientation
import org.jetbrains.jewel.ui.component.Checkbox
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Divider
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.TextField
import org.roaringbitmap.longlong.Roaring64NavigableMap
import umbrix.core.session.LogSession
import umbrix.core.templates.DiagnosticRule
import umbrix.core.templates.DiagnosticSeverity
import umbrix.core.templates.DiagnosticTemplate
import umbrix.core.templates.DiagnosticTemplateEngine
import umbrix.core.templates.DiagnosticTemplateJson
import umbrix.core.templates.DiagnosticTemplateRepository
import umbrix.core.templates.DiagnosticTriageReport
import umbrix.ui.components.Badge
import umbrix.ui.settings.SettingsManager
import umbrix.ui.theme.UmbrixTheme
import umbrix.ui.toast.ToastManager
import umbrix.ui.util.showNativeOpenFileDialog
import umbrix.ui.util.showNativeSaveFileDialog
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.file.Paths
import scala.jdk.CollectionConverters

/**
 * Interactive Diagnostic Issue Templates & Triage dialog.
 *
 * Allows teams to manage shareable JSON triage templates (built-in, user `~/.umbrix/templates/`,
 * and shared team directories), run repeatable checks against the active log session, and filter
 * the viewport to flagged lines in one click.
 */
@Composable
fun DiagnosticTemplatesDialog(
    activeSession: LogSession?,
    onApplyFilterBitmap: (label: String, matchingLines: Roaring64NavigableMap) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = UmbrixTheme.colors
    val coroutineScope = rememberCoroutineScope()

    var templates by remember { mutableStateOf(DiagnosticTemplateRepository.listTemplatesJava().toList()) }
    var selectedTemplateId by remember { mutableStateOf(templates.firstOrNull()?.id() ?: "") }
    var triageReport by remember { mutableStateOf<DiagnosticTriageReport?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var sharedDirInput by remember { mutableStateOf(SettingsManager.currentSettings.sharedTemplatesDirectory) }

    // Inline editor state for creating a new custom template
    var isCreatingTemplate by remember { mutableStateOf(false) }
    var showHowItWorksGuide by remember { mutableStateOf(false) }
    var newTemplateId by remember { mutableStateOf("") }
    var newTemplateName by remember { mutableStateOf("") }
    var newTemplateDesc by remember { mutableStateOf("") }
    var newTemplateTags by remember { mutableStateOf("") }
    var newRuleName by remember { mutableStateOf("") }
    var newRuleQuery by remember { mutableStateOf("") }
    var newRuleIsRegex by remember { mutableStateOf(false) }
    var newRuleHint by remember { mutableStateOf("") }

    fun refreshTemplates(selectId: String? = null) {
        val refreshed = DiagnosticTemplateRepository.listTemplatesJava().toList()
        templates = refreshed
        if (selectId != null) {
            selectedTemplateId = selectId
        } else if (refreshed.none { it.id() == selectedTemplateId }) {
            selectedTemplateId = refreshed.firstOrNull()?.id() ?: ""
        }
    }

    val selectedTemplate: DiagnosticTemplate? = templates.firstOrNull { it.id() == selectedTemplateId }

    DialogWindow(
        onCloseRequest = onDismiss,
        title = "Diagnostic Issue Templates & Triage",
        state = rememberDialogState(width = 960.dp, height = 660.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // --- Header & Shared Directory Bar ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Diagnostic Issue Templates",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Shareable triage checklists for repeatable issues (also exposed via MCP tools for AI agents)",
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        showHowItWorksGuide = !showHowItWorksGuide
                        if (showHowItWorksGuide) {
                            isCreatingTemplate = false
                        }
                    }) {
                        Text(if (showHowItWorksGuide) "Hide Guide" else "? How It Works", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        isCreatingTemplate = !isCreatingTemplate
                        if (isCreatingTemplate) {
                            showHowItWorksGuide = false
                        }
                    }) {
                        Text(if (isCreatingTemplate) "Cancel New" else "+ New Template", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        val filePath = showNativeOpenFileDialog()
                        if (filePath != null) {
                            val outcome = DiagnosticTemplateRepository.importTemplateFromFile(Paths.get(filePath))
                            if (outcome.isRight) {
                                val imported = outcome.toOption().get()
                                refreshTemplates(imported.id())
                                ToastManager.success("Imported template '${imported.name()}'")
                            } else {
                                ToastManager.error(outcome.left().toOption().get())
                            }
                        }
                    }) {
                        Text("Import JSON", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onDismiss) {
                        Text("Close", fontSize = 12.sp)
                    }
                }
            }

            // Optional Team Shared Directory
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfacePanel)
                    .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Shared Team Templates Folder:", fontSize = 11.sp, color = colors.textSecondary)
                TextField(
                    value = sharedDirInput,
                    onValueChange = { sharedDirInput = it },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = {
                    val updated = SettingsManager.currentSettings.copy(sharedTemplatesDirectory = sharedDirInput.trim())
                    SettingsManager.updateSettings(updated)
                    refreshTemplates()
                    ToastManager.info("Updated shared templates folder")
                }) {
                    Text("Apply & Reload", fontSize = 11.sp)
                }
            }

            if (showHowItWorksGuide) {
                DiagnosticTemplatesGuidePanel(
                    userTemplatesDir = DiagnosticTemplateRepository.userTemplatesDirectory().toString(),
                    sharedTeamDir = SettingsManager.currentSettings.sharedTemplatesDirectory,
                    onCloseGuide = { showHowItWorksGuide = false },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
            if (isCreatingTemplate) {
                // --- New Template Form ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Create Shareable Diagnostic Template", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Template ID (e.g. kafka-lag-triage)", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newTemplateId, onValueChange = { newTemplateId = it }, modifier = Modifier.fillMaxWidth())
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Display Name", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newTemplateName, onValueChange = { newTemplateName = it }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(2f)) {
                            Text("Description", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newTemplateDesc, onValueChange = { newTemplateDesc = it }, modifier = Modifier.fillMaxWidth())
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tags (comma-separated)", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newTemplateTags, onValueChange = { newTemplateTags = it }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Check Name", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newRuleName, onValueChange = { newRuleName = it }, modifier = Modifier.fillMaxWidth())
                        }
                        Column(modifier = Modifier.weight(2f)) {
                            Text("Query / Pattern (ReDoS-safe RE2 or literal)", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newRuleQuery, onValueChange = { newRuleQuery = it }, modifier = Modifier.fillMaxWidth())
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Checkbox(checked = newRuleIsRegex, onCheckedChange = { newRuleIsRegex = it })
                            Text("Regex", fontSize = 11.sp, color = colors.textPrimary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remediation Hint (optional)", fontSize = 11.sp, color = colors.textSecondary)
                            TextField(value = newRuleHint, onValueChange = { newRuleHint = it }, modifier = Modifier.fillMaxWidth())
                        }
                        DefaultButton(onClick = {
                            val cleanId = newTemplateId.trim().ifEmpty { newTemplateName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-") }
                            val cleanName = newTemplateName.trim()
                            val cleanQuery = newRuleQuery.trim()
                            if (cleanId.isEmpty() || cleanName.isEmpty() || cleanQuery.isEmpty()) {
                                ToastManager.warn("Provide a Template Name and at least one Check Query.")
                            } else {
                                val tagsScala = CollectionConverters.ListHasAsScala(
                                    newTemplateTags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                ).asScala().toList()
                                val rule = DiagnosticRule(
                                    "rule-1",
                                    newRuleName.trim().ifEmpty { "Primary Check" },
                                    "",
                                    cleanQuery,
                                    newRuleIsRegex,
                                    false,
                                    false,
                                    DiagnosticSeverity.fromId("high"),
                                    1L,
                                    newRuleHint.trim(),
                                    ""
                                )
                                val rulesScala = CollectionConverters.ListHasAsScala(listOf(rule)).asScala().toList()
                                val created = DiagnosticTemplate(
                                    cleanId,
                                    cleanName,
                                    newTemplateDesc.trim(),
                                    "1.0",
                                    System.getProperty("user.name", "user"),
                                    tagsScala,
                                    rulesScala,
                                    "user"
                                )
                                DiagnosticTemplateRepository.saveUserTemplate(created)
                                isCreatingTemplate = false
                                newTemplateId = ""
                                newTemplateName = ""
                                newTemplateDesc = ""
                                newTemplateTags = ""
                                newRuleName = ""
                                newRuleQuery = ""
                                newRuleHint = ""
                                refreshTemplates(created.id())
                                ToastManager.success("Saved template '${created.name()}' to ~/.umbrix/templates/")
                            }
                        }) {
                            Text("Save Template", fontSize = 12.sp)
                        }
                    }
                }
            }

            Divider(Orientation.Horizontal)

            // --- Main Split: Template List (Left) + Details & Triage Results (Right) ---
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left Sidebar: Templates List
                Column(
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfacePanel)
                        .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Templates (${templates.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    for (tpl in templates) {
                        val isSelected = tpl.id() == selectedTemplateId
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSelected) colors.rowSelected else colors.surface)
                                .border(1.dp, if (isSelected) colors.accentPrimary else colors.border, RoundedCornerShape(4.dp))
                                .clickable {
                                    selectedTemplateId = tpl.id()
                                    if (triageReport?.template()?.id() != tpl.id()) {
                                        triageReport = null
                                    }
                                }
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = tpl.name(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${tpl.rulesJava().size} checks • ${tpl.source()}",
                                fontSize = 10.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                // Right Panel: Selected Template Details + Triage Runner
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfacePanel)
                        .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedTemplate == null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Select a diagnostic template to inspect or run triage.", color = colors.textMuted)
                        }
                    } else {
                        // Template Header + Action Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = selectedTemplate.name(),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                                if (selectedTemplate.description().isNotEmpty()) {
                                    Text(
                                        text = selectedTemplate.description(),
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                val tags = selectedTemplate.tagsJava()
                                if (tags.isNotEmpty()) {
                                    Text(
                                        text = "ID: ${selectedTemplate.id()}  •  Tags: ${tags.joinToString(", ")}",
                                        fontSize = 10.sp,
                                        color = colors.textMuted
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DefaultButton(
                                    enabled = activeSession != null && !isRunning,
                                    onClick = {
                                        if (activeSession != null) {
                                            isRunning = true
                                            coroutineScope.launch {
                                                val result = withContext(Dispatchers.Default) {
                                                    DiagnosticTemplateEngine.evaluate(activeSession, selectedTemplate, 5)
                                                }
                                                triageReport = result
                                                isRunning = false
                                            }
                                        }
                                    }
                                ) {
                                    Text(if (isRunning) "Running..." else "▶ Run Triage", fontSize = 12.sp)
                                }

                                OutlinedButton(onClick = {
                                    val json = DiagnosticTemplateJson.toJson(selectedTemplate)
                                    try {
                                        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(json), null)
                                        ToastManager.success("Copied template JSON to clipboard")
                                    } catch (_: Throwable) {}
                                }) {
                                    Text("Copy JSON", fontSize = 11.sp)
                                }

                                OutlinedButton(onClick = {
                                    val savePath = showNativeSaveFileDialog("${selectedTemplate.id()}.json")
                                    if (savePath != null) {
                                        val res = DiagnosticTemplateRepository.exportTemplateToFile(selectedTemplate, File(savePath).toPath())
                                        if (res.isRight) {
                                            ToastManager.success("Exported template to $savePath")
                                        } else {
                                            ToastManager.error(res.left().toOption().get())
                                        }
                                    }
                                }) {
                                    Text("Export", fontSize = 11.sp)
                                }

                                if (!selectedTemplate.isBuiltIn()) {
                                    OutlinedButton(onClick = {
                                        if (DiagnosticTemplateRepository.deleteUserTemplate(selectedTemplate.id())) {
                                            triageReport = null
                                            refreshTemplates()
                                            ToastManager.info("Deleted template '${selectedTemplate.name()}'")
                                        }
                                    }) {
                                        Text("Delete", fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        if (activeSession == null) {
                            Text(
                                text = "Open a log file to run this diagnostic template.",
                                fontSize = 11.sp,
                                color = colors.severityWarn
                            )
                        }

                        Divider(Orientation.Horizontal)

                        // Triage Report Summary Banner (if run)
                        val activeReport = triageReport?.takeIf { it.template().id() == selectedTemplate.id() }
                        if (activeReport != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Triage completed in ${activeReport.durationMs()}ms — ${activeReport.flaggedRuleCount()}/${activeReport.totalRuleCount()} rules flagged (${activeReport.totalFlaggedLines()} unique lines)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.textPrimary
                                )
                                if (activeReport.totalFlaggedLines() > 0L) {
                                    DefaultButton(onClick = {
                                        onApplyFilterBitmap(
                                            "Template: ${selectedTemplate.name()}",
                                            activeReport.combinedFlaggedLines()
                                        )
                                        onDismiss()
                                    }) {
                                        Text("⬡ Filter All Flagged (${activeReport.totalFlaggedLines()})", fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        // Rules / Results Scrollable List
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeReport != null) {
                                for (ruleResult in activeReport.ruleResultsJava()) {
                                    val rule = ruleResult.rule()
                                    val isFlagged = ruleResult.isFlagged()
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.surface)
                                            .border(
                                                1.dp,
                                                if (isFlagged) colors.severityError.copy(alpha = 0.6f) else colors.border,
                                                RoundedCornerShape(4.dp)
                                            )
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Badge(
                                                    label = if (isFlagged) "FLAGGED • ${rule.severity().displayLabel()}" else "CLEAR",
                                                    textColor = if (isFlagged) colors.badgeErrorText else colors.badgeSuccessText,
                                                    backgroundColor = if (isFlagged) colors.badgeErrorBackground else colors.badgeSuccessBackground
                                                )
                                                Text(
                                                    text = "${rule.name()} (${ruleResult.matchCount()} hits)",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary
                                                )
                                            }
                                            if (ruleResult.matchCount() > 0L) {
                                                OutlinedButton(onClick = {
                                                    onApplyFilterBitmap(
                                                        "Rule: ${rule.name()}",
                                                        ruleResult.matchingLines()
                                                    )
                                                    onDismiss()
                                                }) {
                                                    Text("⬡ Filter Log", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Query: ${rule.query()}" + (if (rule.isRegex()) " [regex]" else if (rule.isQueryMode()) " [query]" else " [literal]"),
                                            fontSize = 11.sp,
                                            color = colors.textMuted
                                        )
                                        if (isFlagged && rule.remediationHint().isNotEmpty()) {
                                            Text(
                                                text = "Hint: ${rule.remediationHint()}",
                                                fontSize = 11.sp,
                                                color = colors.accentPrimary
                                            )
                                        }
                                        if (isFlagged && ruleResult.sampleHitsJava().isNotEmpty()) {
                                            for (sample in ruleResult.sampleHitsJava().take(3)) {
                                                Text(
                                                    text = "L${sample.lineNumberOneBased()}: ${sample.lineText()}",
                                                    fontSize = 10.sp,
                                                    color = colors.textSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                for (rule in selectedTemplate.rulesJava()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Badge(
                                                label = rule.severity().displayLabel(),
                                                textColor = colors.badgeWarningText,
                                                backgroundColor = colors.badgeWarningBackground
                                            )
                                            Text(
                                                text = rule.name(),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary
                                            )
                                        }
                                        if (rule.description().isNotEmpty()) {
                                            Text(text = rule.description(), fontSize = 11.sp, color = colors.textSecondary)
                                        }
                                        Text(
                                            text = "Query: ${rule.query()}" + (if (rule.isRegex()) " [regex]" else if (rule.isQueryMode()) " [query]" else " [literal]"),
                                            fontSize = 11.sp,
                                            color = colors.textMuted
                                        )
                                        if (rule.remediationHint().isNotEmpty()) {
                                            Text(text = "Hint: ${rule.remediationHint()}", fontSize = 11.sp, color = colors.textSubtle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun DiagnosticTemplatesGuidePanel(
    userTemplatesDir: String,
    sharedTeamDir: String,
    onCloseGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = UmbrixTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfacePanel)
            .border(1.dp, colors.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "How Diagnostic Issue Templates Work",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Repeatable off-heap log triage checklists for your team and MCP-connected AI agents.",
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
            }
            OutlinedButton(onClick = onCloseGuide) {
                Text("← Back to Templates", fontSize = 12.sp)
            }
        }

        Divider(Orientation.Horizontal)

        GuideSection(
            title = "1. Running Triage on an Open Log",
            bullets = listOf(
                "Open any log file in Umbrix, pick a template from the left sidebar, and click '▶ Run Triage'.",
                "Each rule scans the log off-heap using literal, ReDoS-safe RE2 regex, or Umbrix query expressions.",
                "Rules exceeding their hit threshold are marked FLAGGED with match counts, sample lines, and remediation hints.",
                "Click '⬡ Filter All Flagged' (or '⬡ Filter Log' on a single rule) to filter the main viewport directly to those lines."
            )
        )

        GuideSection(
            title = "2. Three Ways to Share Templates With Your Team",
            bullets = listOf(
                "Shared Team Folder (Best for teams): Set 'Shared Team Templates Folder' above to a Git-tracked repo folder, shared drive, or synced cloud folder containing .json templates, then click 'Apply & Reload'. Everyone pointing at that folder gets updates automatically.",
                "Export / Import .json File: Select any template and click 'Export' to save <template-id>.json. Send it in Slack, Jira, PRs, or runbooks. Teammates click 'Import JSON' to save it locally.",
                "Copy JSON to Clipboard: Click 'Copy JSON' to copy the portable JSON definition for quick pasting into tickets, chat, or AI prompts."
            )
        )

        GuideSection(
            title = "3. Storage Locations & Override Precedence",
            bullets = listOf(
                "Templates load in precedence order: Built-In Presets → Shared Team Folder → User Folder (highest priority).",
                "User templates folder: $userTemplatesDir",
                "Configured shared team folder: ${sharedTeamDir.ifBlank { "(not configured — set above to enable)" }}",
                "Saving or importing a template with the same ID as a built-in or shared template overrides it locally without modifying the shared copy."
            )
        )

        GuideSection(
            title = "4. AI Agent & MCP Server Exposure",
            bullets = listOf(
                "Umbrix's embedded MCP server automatically exposes all built-in, user, and team-shared templates to connected AI agents (Claude, Cursor, Antigravity, etc.):",
                "• list_issue_templates(tag?) — Lists available templates and tags (works even before opening a log).",
                "• get_issue_template(template_id) — Returns the full portable JSON definition, queries, and remediation hints.",
                "• run_issue_template(template_id, max_samples?) — Evaluates a template against the currently open log session and returns a DLP-sanitized triage report."
            )
        )
    }
}

@Composable
private fun GuideSection(
    title: String,
    bullets: List<String>
) {
    val colors = UmbrixTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(4.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.accentPrimary
        )
        for (bullet in bullets) {
            Text(
                text = if (bullet.startsWith("•")) bullet else "• $bullet",
                fontSize = 11.sp,
                color = colors.textPrimary
            )
        }
    }
}
