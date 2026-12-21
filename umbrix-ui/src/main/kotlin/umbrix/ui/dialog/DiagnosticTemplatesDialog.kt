package umbrix.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import org.jetbrains.jewel.ui.component.TextArea
import org.jetbrains.jewel.ui.component.TextField
import org.roaringbitmap.longlong.Roaring64NavigableMap
import umbrix.core.session.LogSession
import umbrix.core.templates.DiagnosticRule
import umbrix.core.templates.DiagnosticRuleType
import umbrix.core.templates.DiagnosticSeverity
import umbrix.core.templates.DiagnosticTemplate
import umbrix.core.templates.DiagnosticTemplateEngine
import umbrix.core.templates.DiagnosticTemplateJson
import umbrix.core.templates.DiagnosticTemplateRepository
import umbrix.core.templates.DiagnosticTemplateSchema
import umbrix.core.templates.DiagnosticTriageReport
import umbrix.ui.components.Badge
import umbrix.ui.settings.SettingsManager
import umbrix.ui.theme.UmbrixTheme
import umbrix.ui.toast.ToastManager
import umbrix.ui.util.showNativeOpenFileDialog
import umbrix.ui.util.showNativeSaveFileDialog
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.file.Paths
import scala.jdk.CollectionConverters

private enum class TemplateDialogViewMode {
    BROWSE,
    EDITOR,
    AI_SKILL_PROMPT,
    HOW_IT_WORKS
}

private data class EditableRuleDraft(
    val id: String = "rule-1",
    val name: String = "",
    val description: String = "",
    val ruleType: String = "match",
    val query: String = "",
    val isRegex: Boolean = false,
    val isQueryMode: Boolean = false,
    val matchCase: Boolean = false,
    val severity: String = "high",
    val minMatchThreshold: String = "1",
    val includeFullEvent: Boolean = false,
    val extractPattern: String = "",
    val valueGroup: String = "1",
    val groupByGroup: String = "0",
    val valueUnit: String = "",
    val postFilterMetric: String = "value",
    val postFilterOp: String = ">",
    val postFilterValue: String = "",
    val startPattern: String = "",
    val endPattern: String = "",
    val correlationGroup: String = "1",
    val maxDurationMs: String = "-1",
    val flagIncomplete: Boolean = false,
    val remediationHint: String = "",
    val runbookUrl: String = ""
) {
    fun toScalaRule(fallbackIndex: Int): DiagnosticRule {
        val cleanId = id.trim().ifEmpty { "rule-$fallbackIndex" }
        val cleanName = name.trim().ifEmpty { cleanId }
        val threshold = minMatchThreshold.trim().toLongOrNull()?.coerceAtLeast(1L) ?: 1L
        val valGrp = valueGroup.trim().toIntOrNull()?.coerceAtLeast(0) ?: 1
        val grpBy = groupByGroup.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
        val corrGrp = correlationGroup.trim().toIntOrNull()?.coerceAtLeast(0) ?: 1
        val maxDur = maxDurationMs.trim().toLongOrNull() ?: -1L
        return DiagnosticRule(
            cleanId,
            cleanName,
            description.trim(),
            query.trim(),
            isRegex,
            isQueryMode,
            matchCase,
            DiagnosticSeverity.fromId(severity),
            threshold,
            remediationHint.trim(),
            runbookUrl.trim(),
            DiagnosticRuleType.fromId(ruleType),
            includeFullEvent,
            extractPattern.trim(),
            valGrp,
            grpBy,
            valueUnit.trim(),
            postFilterMetric.trim().lowercase(),
            postFilterOp.trim().lowercase(),
            postFilterValue.trim(),
            startPattern.trim(),
            endPattern.trim(),
            corrGrp,
            maxDur,
            flagIncomplete
        )
    }

    companion object {
        fun fromScalaRule(rule: DiagnosticRule): EditableRuleDraft = EditableRuleDraft(
            id = rule.id(),
            name = rule.name(),
            description = rule.description(),
            ruleType = rule.ruleType().id(),
            query = rule.query(),
            isRegex = rule.isRegex(),
            isQueryMode = rule.isQueryMode(),
            matchCase = rule.matchCase(),
            severity = rule.severity().id(),
            minMatchThreshold = rule.minMatchThreshold().toString(),
            includeFullEvent = rule.includeFullEvent(),
            extractPattern = rule.extractPattern(),
            valueGroup = rule.valueGroup().toString(),
            groupByGroup = rule.groupByGroup().toString(),
            valueUnit = rule.valueUnit(),
            postFilterMetric = rule.postFilterMetric().ifBlank { "value" },
            postFilterOp = rule.postFilterOp().ifBlank { ">" },
            postFilterValue = rule.postFilterValue(),
            startPattern = rule.startPattern(),
            endPattern = rule.endPattern(),
            correlationGroup = rule.correlationGroup().toString(),
            maxDurationMs = rule.maxDurationMs().toString(),
            flagIncomplete = rule.flagIncomplete(),
            remediationHint = rule.remediationHint(),
            runbookUrl = rule.runbookUrl()
        )
    }
}

/**
 * Interactive Diagnostic Issue Templates & Triage dialog.
 *
 * Supports full template lifecycle management (create, view, edit, duplicate, copy JSON,
 * paste/import JSON, export, delete), v2 analytical rules (Match, Process->Filter, Aggregate/Timing,
 * Execution Check), 1-click AI Skill.md prompt copying, and MCP server parity.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticTemplatesDialog(
    activeSession: LogSession?,
    onApplyFilterBitmap: (label: String, matchingLines: Roaring64NavigableMap) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = UmbrixTheme.colors
    val activeFonts = UmbrixTheme.fonts
    val coroutineScope = rememberCoroutineScope()

    var templates by remember { mutableStateOf(DiagnosticTemplateRepository.listTemplatesJava().toList()) }
    var selectedTemplateId by remember { mutableStateOf(templates.firstOrNull()?.id() ?: "") }
    var triageReport by remember { mutableStateOf<DiagnosticTriageReport?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var sharedDirInput by remember { mutableStateOf(SettingsManager.currentSettings.sharedTemplatesDirectory) }
    var viewMode by remember { mutableStateOf(TemplateDialogViewMode.BROWSE) }
    var showRawJsonPreview by remember { mutableStateOf(false) }

    // Full Multi-Rule Editor state (supports both Create and Edit)
    var editorTitle by remember { mutableStateOf("Create Diagnostic Template") }
    var editorOriginalId by remember { mutableStateOf<String?>(null) }
    var editorRawJsonMode by remember { mutableStateOf(false) }
    var editorRawJsonText by remember { mutableStateOf("") }
    var editorId by remember { mutableStateOf("") }
    var editorName by remember { mutableStateOf("") }
    var editorDesc by remember { mutableStateOf("") }
    var editorVersion by remember { mutableStateOf("1.0") }
    var editorAuthor by remember { mutableStateOf(System.getProperty("user.name", "user")) }
    var editorTags by remember { mutableStateOf("") }
    var editorRules by remember { mutableStateOf(listOf(EditableRuleDraft())) }

    fun refreshTemplates(selectId: String? = null) {
        val refreshed = DiagnosticTemplateRepository.listTemplatesJava().toList()
        templates = refreshed
        if (selectId != null) {
            selectedTemplateId = selectId
        } else if (refreshed.none { it.id() == selectedTemplateId }) {
            selectedTemplateId = refreshed.firstOrNull()?.id() ?: ""
        }
    }

    fun copyToClipboard(text: String, successMsg: String) {
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            ToastManager.success(successMsg)
        } catch (_: Throwable) {
            ToastManager.error("Could not access system clipboard.")
        }
    }

    fun readClipboardText(): String? {
        return try {
            val cb = Toolkit.getDefaultToolkit().systemClipboard
            if (cb.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                cb.getData(DataFlavor.stringFlavor) as? String
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun openNewTemplateEditor() {
        editorTitle = "Create Shareable Diagnostic Template"
        editorOriginalId = null
        editorRawJsonMode = false
        editorId = ""
        editorName = ""
        editorDesc = ""
        editorVersion = "1.0"
        editorAuthor = System.getProperty("user.name", "user")
        editorTags = ""
        editorRules = listOf(EditableRuleDraft(id = "rule-1", name = "Primary Check"))
        editorRawJsonText = ""
        viewMode = TemplateDialogViewMode.EDITOR
    }

    fun openEditTemplateEditor(template: DiagnosticTemplate, duplicateAsNew: Boolean = false) {
        val isSharedOnly = template.isShared()
        val targetId = if (duplicateAsNew) "${template.id()}-copy" else template.id()
        val targetName = if (duplicateAsNew) "${template.name()} (Copy)" else template.name()
        editorTitle = when {
            duplicateAsNew -> "Duplicate Template"
            isSharedOnly -> "Edit Local Override: ${template.name()}"
            else -> "Edit Template: ${template.name()}"
        }
        editorOriginalId = if (duplicateAsNew || isSharedOnly) null else template.id()
        editorRawJsonMode = false
        editorId = targetId
        editorName = targetName
        editorDesc = template.description()
        editorVersion = template.version().ifBlank { "1.0" }
        editorAuthor = template.author().ifBlank { System.getProperty("user.name", "user") }
        editorTags = template.tagsJava().joinToString(", ")
        val mappedRules = template.rulesJava().map { EditableRuleDraft.fromScalaRule(it) }
        editorRules = mappedRules.ifEmpty { listOf(EditableRuleDraft(id = "rule-1", name = "Primary Check")) }
        editorRawJsonText = DiagnosticTemplateJson.toJson(template)
        viewMode = TemplateDialogViewMode.EDITOR
    }

    fun buildTemplateFromForm(): DiagnosticTemplate {
        val cleanId = editorId.trim().ifEmpty {
            editorName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        }
        val tagsScala = CollectionConverters.ListHasAsScala(
            editorTags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        ).asScala().toList()
        val rulesScala = CollectionConverters.ListHasAsScala(
            editorRules.mapIndexed { idx, draft -> draft.toScalaRule(idx + 1) }
        ).asScala().toList()
        return DiagnosticTemplate(
            cleanId,
            editorName.trim(),
            editorDesc.trim(),
            editorVersion.trim().ifEmpty { "1.0" },
            editorAuthor.trim(),
            tagsScala,
            rulesScala,
            "user"
        )
    }

    fun importFromClipboardJson() {
        val clip = readClipboardText()?.trim()
        if (clip.isNullOrBlank()) {
            ToastManager.warn("Clipboard is empty. Copy a template JSON first, or use the Raw JSON editor.")
            return
        }
        // Strip optional markdown code fences (```json ... ```) when pasted from AI chats
        val cleaned = clip
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val outcome = DiagnosticTemplateRepository.importTemplateFromJson(cleaned, true)
        if (outcome.isRight) {
            val saved = outcome.toOption().get()
            refreshTemplates(saved.id())
            viewMode = TemplateDialogViewMode.BROWSE
            ToastManager.success("Imported template '${saved.name()}' (${saved.rulesJava().size} checks)")
        } else {
            ToastManager.error(outcome.left().toOption().get())
        }
    }

    val selectedTemplate: DiagnosticTemplate? = templates.firstOrNull { it.id() == selectedTemplateId }

    DialogWindow(
        onCloseRequest = onDismiss,
        title = "Diagnostic Issue Templates & Triage",
        state = rememberDialogState(width = 1040.dp, height = 720.dp)
    ) {
        UmbrixTheme(theme = colors, fonts = activeFonts) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // --- Header & Top Actions ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Diagnostic Issue Templates",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Repeatable triage, timing aggregation, execution checks & process-then-filter rules (UI + MCP)",
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        viewMode = if (viewMode == TemplateDialogViewMode.AI_SKILL_PROMPT) {
                            TemplateDialogViewMode.BROWSE
                        } else {
                            TemplateDialogViewMode.AI_SKILL_PROMPT
                        }
                    }) {
                        Text(
                            if (viewMode == TemplateDialogViewMode.AI_SKILL_PROMPT) "← Back" else "✨ AI Skill Prompt",
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(onClick = {
                        viewMode = if (viewMode == TemplateDialogViewMode.HOW_IT_WORKS) {
                            TemplateDialogViewMode.BROWSE
                        } else {
                            TemplateDialogViewMode.HOW_IT_WORKS
                        }
                    }) {
                        Text(if (viewMode == TemplateDialogViewMode.HOW_IT_WORKS) "← Back" else "? Guide", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        if (viewMode == TemplateDialogViewMode.EDITOR) {
                            viewMode = TemplateDialogViewMode.BROWSE
                        } else {
                            openNewTemplateEditor()
                        }
                    }) {
                        Text(if (viewMode == TemplateDialogViewMode.EDITOR) "Cancel Edit" else "+ New", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { importFromClipboardJson() }) {
                        Text("Paste JSON", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        val filePath = showNativeOpenFileDialog()
                        if (filePath != null) {
                            val outcome = DiagnosticTemplateRepository.importTemplateFromFile(Paths.get(filePath))
                            if (outcome.isRight) {
                                val imported = outcome.toOption().get()
                                refreshTemplates(imported.id())
                                viewMode = TemplateDialogViewMode.BROWSE
                                ToastManager.success("Imported template '${imported.name()}'")
                            } else {
                                ToastManager.error(outcome.left().toOption().get())
                            }
                        }
                    }) {
                        Text("Import File", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        val restoredCount = DiagnosticTemplateRepository.restoreDefaultTemplatesJava()
                        triageReport = null
                        refreshTemplates()
                        viewMode = TemplateDialogViewMode.BROWSE
                        if (restoredCount > 0) {
                            ToastManager.success("Restored $restoredCount default template(s)")
                        } else {
                            ToastManager.info("All default templates are already present")
                        }
                    }) {
                        Text("Restore Defaults", fontSize = 12.sp)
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

            when (viewMode) {
                TemplateDialogViewMode.AI_SKILL_PROMPT -> {
                    AiSkillPromptPanel(
                        promptText = DiagnosticTemplateSchema.aiSkillPrompt(),
                        onCopyPrompt = {
                            copyToClipboard(
                                DiagnosticTemplateSchema.aiSkillPrompt(),
                                "Copied AI Skill.md prompt to clipboard — paste into Claude, Cursor, Antigravity, or ChatGPT!"
                            )
                        },
                        onPasteAndImport = { importFromClipboardJson() },
                        onClose = { viewMode = TemplateDialogViewMode.BROWSE },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                TemplateDialogViewMode.HOW_IT_WORKS -> {
                    DiagnosticTemplatesGuidePanel(
                        userTemplatesDir = DiagnosticTemplateRepository.userTemplatesDirectory().toString(),
                        sharedTeamDir = SettingsManager.currentSettings.sharedTemplatesDirectory,
                        onOpenAiSkill = { viewMode = TemplateDialogViewMode.AI_SKILL_PROMPT },
                        onCloseGuide = { viewMode = TemplateDialogViewMode.BROWSE },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                TemplateDialogViewMode.EDITOR -> {
                    TemplateEditorPanel(
                        title = editorTitle,
                        isRawJsonMode = editorRawJsonMode,
                        onToggleRawJsonMode = { wantRaw ->
                            if (wantRaw) {
                                editorRawJsonText = DiagnosticTemplateJson.toJson(buildTemplateFromForm())
                                editorRawJsonMode = true
                            } else {
                                val parsed = DiagnosticTemplateJson.fromJson(editorRawJsonText, "user")
                                if (parsed.isRight) {
                                    val tpl = parsed.toOption().get()
                                    editorId = tpl.id()
                                    editorName = tpl.name()
                                    editorDesc = tpl.description()
                                    editorVersion = tpl.version()
                                    editorAuthor = tpl.author()
                                    editorTags = tpl.tagsJava().joinToString(", ")
                                    editorRules = tpl.rulesJava().map { EditableRuleDraft.fromScalaRule(it) }
                                        .ifEmpty { listOf(EditableRuleDraft()) }
                                    editorRawJsonMode = false
                                } else {
                                    ToastManager.error(parsed.left().toOption().get())
                                }
                            }
                        },
                        rawJsonText = editorRawJsonText,
                        onRawJsonChange = { editorRawJsonText = it },
                        templateId = editorId,
                        onTemplateIdChange = { editorId = it },
                        templateName = editorName,
                        onTemplateNameChange = { editorName = it },
                        templateDesc = editorDesc,
                        onTemplateDescChange = { editorDesc = it },
                        templateVersion = editorVersion,
                        onTemplateVersionChange = { editorVersion = it },
                        templateAuthor = editorAuthor,
                        onTemplateAuthorChange = { editorAuthor = it },
                        templateTags = editorTags,
                        onTemplateTagsChange = { editorTags = it },
                        rules = editorRules,
                        onRulesChange = { editorRules = it },
                        onCancel = { viewMode = TemplateDialogViewMode.BROWSE },
                        onSave = {
                            if (editorRawJsonMode) {
                                val outcome = DiagnosticTemplateRepository.importTemplateFromJson(editorRawJsonText, true)
                                if (outcome.isRight) {
                                    val saved = outcome.toOption().get()
                                    if (editorOriginalId != null && editorOriginalId != saved.id()) {
                                        DiagnosticTemplateRepository.deleteUserTemplate(editorOriginalId!!)
                                    }
                                    triageReport = null
                                    refreshTemplates(saved.id())
                                    viewMode = TemplateDialogViewMode.BROWSE
                                    ToastManager.success("Saved template '${saved.name()}'")
                                } else {
                                    ToastManager.error(outcome.left().toOption().get())
                                }
                            } else {
                                val candidate = buildTemplateFromForm()
                                val validated = DiagnosticTemplateJson.validateTemplate(candidate)
                                if (validated.isRight) {
                                    val valid = validated.toOption().get()
                                    DiagnosticTemplateRepository.saveUserTemplate(valid)
                                    if (editorOriginalId != null && editorOriginalId != valid.id()) {
                                        DiagnosticTemplateRepository.deleteUserTemplate(editorOriginalId!!)
                                    }
                                    triageReport = null
                                    refreshTemplates(valid.id())
                                    viewMode = TemplateDialogViewMode.BROWSE
                                    ToastManager.success("Saved template '${valid.name()}' (${valid.rulesJava().size} checks)")
                                } else {
                                    ToastManager.error(validated.left().toOption().get())
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                TemplateDialogViewMode.BROWSE -> {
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
                                    val sourceLabel = if (tpl.isShared()) "shared" else tpl.source()
                                    Text(
                                        text = "${tpl.rulesJava().size} checks • $sourceLabel",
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
                                    Text("Select a diagnostic template to inspect, edit, or run triage.", color = colors.textMuted)
                                }
                            } else {
                                // Template Header + Action Buttons
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                                            Text(
                                                text = "ID: ${selectedTemplate.id()}  •  v${selectedTemplate.version()}  •  Source: ${selectedTemplate.source()}" +
                                                    (if (tags.isNotEmpty()) "  •  Tags: ${tags.joinToString(", ")}" else ""),
                                                fontSize = 10.sp,
                                                color = colors.textMuted
                                            )
                                        }

                                        DefaultButton(
                                            enabled = activeSession != null && !isRunning,
                                            onClick = {
                                                if (activeSession != null) {
                                                    isRunning = true
                                                    showRawJsonPreview = false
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
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedButton(onClick = {
                                            openEditTemplateEditor(selectedTemplate, duplicateAsNew = false)
                                        }) {
                                            Text(if (selectedTemplate.isShared()) "Edit Override" else "Edit", fontSize = 11.sp)
                                        }

                                        OutlinedButton(onClick = {
                                            openEditTemplateEditor(selectedTemplate, duplicateAsNew = true)
                                        }) {
                                            Text("Duplicate", fontSize = 11.sp)
                                        }

                                        OutlinedButton(onClick = {
                                            showRawJsonPreview = !showRawJsonPreview
                                        }) {
                                            Text(if (showRawJsonPreview) "View Rules" else "View JSON", fontSize = 11.sp)
                                        }

                                        OutlinedButton(onClick = {
                                            copyToClipboard(
                                                DiagnosticTemplateJson.toJson(selectedTemplate),
                                                "Copied template JSON to clipboard"
                                            )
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

                                        if (!selectedTemplate.isShared()) {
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

                                if (showRawJsonPreview) {
                                    val formattedJson = remember(selectedTemplate) {
                                        DiagnosticTemplateJson.toJson(selectedTemplate)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                                            .padding(10.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = formattedJson,
                                            fontSize = 11.sp,
                                            fontFamily = UmbrixTheme.editorFontFamily,
                                            color = colors.textPrimary
                                        )
                                    }
                                } else {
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
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Badge(
                                                                label = if (isFlagged) "FLAGGED • ${rule.severity().displayLabel()}" else "CLEAR",
                                                                textColor = if (isFlagged) colors.badgeErrorText else colors.badgeSuccessText,
                                                                backgroundColor = if (isFlagged) colors.badgeErrorBackground else colors.badgeSuccessBackground
                                                            )
                                                            Badge(
                                                                label = rule.ruleType().displayLabel(),
                                                                textColor = colors.textSecondary,
                                                                backgroundColor = colors.surfaceElevated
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
                                                    if (ruleResult.errorMessage().isDefined) {
                                                        Text(
                                                            text = "Error: ${ruleResult.errorMessage().get()}",
                                                            fontSize = 11.sp,
                                                            color = colors.severityError
                                                        )
                                                    }
                                                    for (metricLine in ruleResult.metricsSummaryJava()) {
                                                        Text(
                                                            text = metricLine,
                                                            fontSize = 10.5.sp,
                                                            fontFamily = UmbrixTheme.editorFontFamily,
                                                            color = colors.textEditor
                                                        )
                                                    }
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
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Badge(
                                                            label = rule.severity().displayLabel(),
                                                            textColor = colors.badgeWarningText,
                                                            backgroundColor = colors.badgeWarningBackground
                                                        )
                                                        Badge(
                                                            label = rule.ruleType().displayLabel(),
                                                            textColor = colors.textSecondary,
                                                            backgroundColor = colors.surfaceElevated
                                                        )
                                                        if (rule.includeFullEvent()) {
                                                            Badge(
                                                                label = "Full Event",
                                                                textColor = colors.accentPrimary,
                                                                backgroundColor = colors.surfaceElevated
                                                            )
                                                        }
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
                                                        text = describeRuleSummary(rule),
                                                        fontSize = 11.sp,
                                                        fontFamily = UmbrixTheme.editorFontFamily,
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
        }
    }
}

private fun describeRuleSummary(rule: DiagnosticRule): String {
    return when (rule.ruleType().id()) {
        "aggregate" -> buildString {
            append("Query: ${rule.query().ifBlank { "*" }}  |  Extract: /${rule.extractPattern()}/ (val=${rule.valueGroup()}${if (rule.groupByGroup() > 0) ", groupBy=${rule.groupByGroup()}" else ""})")
            if (rule.postFilterMetric().isNotEmpty() && rule.postFilterValue().isNotEmpty()) {
                append("  |  Filter: ${rule.postFilterMetric()} ${rule.postFilterOp()} ${rule.postFilterValue()}${rule.valueUnit()}")
            }
        }
        "process_filter" -> buildString {
            append("Query: ${rule.query().ifBlank { "*" }}  |  Extract: /${rule.extractPattern()}/ (group=${rule.valueGroup()})")
            if (rule.postFilterOp().isNotEmpty() && rule.postFilterValue().isNotEmpty()) {
                append("  |  Filter: value ${rule.postFilterOp()} ${rule.postFilterValue()}")
            }
        }
        "execution" -> buildString {
            append("Start: /${rule.startPattern()}/  →  End: /${rule.endPattern()}/ (corrGroup=${rule.correlationGroup()})")
            if (rule.maxDurationMs() >= 0L) append("  |  maxDuration=${rule.maxDurationMs()}ms")
            if (rule.flagIncomplete()) append("  |  flagIncomplete=true")
        }
        else -> {
            val mode = when {
                rule.isRegex() -> "regex"
                rule.isQueryMode() -> "query"
                else -> "literal"
            }
            "Query: ${rule.query()} [$mode] (threshold >= ${rule.minMatchThreshold()})"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateEditorPanel(
    title: String,
    isRawJsonMode: Boolean,
    onToggleRawJsonMode: (Boolean) -> Unit,
    rawJsonText: String,
    onRawJsonChange: (String) -> Unit,
    templateId: String,
    onTemplateIdChange: (String) -> Unit,
    templateName: String,
    onTemplateNameChange: (String) -> Unit,
    templateDesc: String,
    onTemplateDescChange: (String) -> Unit,
    templateVersion: String,
    onTemplateVersionChange: (String) -> Unit,
    templateAuthor: String,
    onTemplateAuthorChange: (String) -> Unit,
    templateTags: String,
    onTemplateTagsChange: (String) -> Unit,
    rules: List<EditableRuleDraft>,
    onRulesChange: (List<EditableRuleDraft>) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = UmbrixTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfacePanel)
            .border(1.dp, colors.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onToggleRawJsonMode(!isRawJsonMode) }) {
                    Text(if (isRawJsonMode) "Switch to Form Editor" else "Edit Raw JSON", fontSize = 11.sp)
                }
                OutlinedButton(onClick = onCancel) {
                    Text("Cancel", fontSize = 11.sp)
                }
                DefaultButton(onClick = onSave) {
                    Text("Save Template", fontSize = 12.sp)
                }
            }
        }

        Divider(Orientation.Horizontal)

        if (isRawJsonMode) {
            Text(
                text = "Paste or edit the full portable template JSON below. Schema & RE2 regexes are validated on save.",
                fontSize = 11.sp,
                color = colors.textSecondary
            )
            TextArea(
                value = rawJsonText,
                onValueChange = onRawJsonChange,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Template Metadata
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Template ID (kebab-case)", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateId, onValueChange = onTemplateIdChange, modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(1.5f)) {
                        Text("Display Name", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateName, onValueChange = onTemplateNameChange, modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(0.6f)) {
                        Text("Version", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateVersion, onValueChange = onTemplateVersionChange, modifier = Modifier.fillMaxWidth())
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(2f)) {
                        Text("Description", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateDesc, onValueChange = onTemplateDescChange, modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tags (comma-separated)", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateTags, onValueChange = onTemplateTagsChange, modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(0.8f)) {
                        Text("Author", fontSize = 11.sp, color = colors.textSecondary)
                        TextField(value = templateAuthor, onValueChange = onTemplateAuthorChange, modifier = Modifier.fillMaxWidth())
                    }
                }

                Divider(Orientation.Horizontal)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rules (${rules.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    OutlinedButton(onClick = {
                        val nextIdx = rules.size + 1
                        onRulesChange(rules + EditableRuleDraft(id = "rule-$nextIdx", name = "Check $nextIdx"))
                    }) {
                        Text("+ Add Rule", fontSize = 11.sp)
                    }
                }

                rules.forEachIndexed { index, rule ->
                    fun updateRule(updated: EditableRuleDraft) {
                        val mutable = rules.toMutableList()
                        mutable[index] = updated
                        onRulesChange(mutable)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Rule #${index + 1}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.accentPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (index > 0) {
                                    OutlinedButton(onClick = {
                                        val mutable = rules.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index - 1, item)
                                        onRulesChange(mutable)
                                    }) { Text("↑", fontSize = 10.sp) }
                                }
                                if (index < rules.lastIndex) {
                                    OutlinedButton(onClick = {
                                        val mutable = rules.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        onRulesChange(mutable)
                                    }) { Text("↓", fontSize = 10.sp) }
                                }
                                OutlinedButton(onClick = {
                                    val copy = rule.copy(id = "${rule.id}-copy", name = "${rule.name} (Copy)")
                                    val mutable = rules.toMutableList()
                                    mutable.add(index + 1, copy)
                                    onRulesChange(mutable)
                                }) { Text("Copy", fontSize = 10.sp) }
                                if (rules.size > 1) {
                                    OutlinedButton(onClick = {
                                        val mutable = rules.toMutableList()
                                        mutable.removeAt(index)
                                        onRulesChange(mutable)
                                    }) { Text("Remove", fontSize = 10.sp) }
                                }
                            }
                        }

                        // Rule Type & Severity Selectors
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Type:", fontSize = 11.sp, color = colors.textSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                            val typeOptions = listOf(
                                "match" to "Match",
                                "process_filter" to "Process → Filter",
                                "aggregate" to "Aggregate / Timing",
                                "execution" to "Execution Check"
                            )
                            for ((typeId, typeLabel) in typeOptions) {
                                val selected = rule.ruleType == typeId
                                OutlinedButton(onClick = { updateRule(rule.copy(ruleType = typeId)) }) {
                                    Text(
                                        text = if (selected) "● $typeLabel" else typeLabel,
                                        fontSize = 10.5.sp,
                                        color = if (selected) colors.accentPrimary else colors.textPrimary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Severity:", fontSize = 11.sp, color = colors.textSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                            for (sev in listOf("critical", "high", "medium", "low", "info")) {
                                val selected = rule.severity == sev
                                OutlinedButton(onClick = { updateRule(rule.copy(severity = sev)) }) {
                                    Text(
                                        text = if (selected) "● ${sev.uppercase()}" else sev.uppercase(),
                                        fontSize = 10.sp,
                                        color = if (selected) colors.accentPrimary else colors.textSecondary
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(0.8f)) {
                                Text("Rule ID", fontSize = 10.5.sp, color = colors.textSecondary)
                                TextField(value = rule.id, onValueChange = { updateRule(rule.copy(id = it)) }, modifier = Modifier.fillMaxWidth())
                            }
                            Column(modifier = Modifier.weight(1.5f)) {
                                Text("Rule Name", fontSize = 10.5.sp, color = colors.textSecondary)
                                TextField(value = rule.name, onValueChange = { updateRule(rule.copy(name = it)) }, modifier = Modifier.fillMaxWidth())
                            }
                            Column(modifier = Modifier.weight(0.5f)) {
                                Text("Min Hits", fontSize = 10.5.sp, color = colors.textSecondary)
                                TextField(value = rule.minMatchThreshold, onValueChange = { updateRule(rule.copy(minMatchThreshold = it)) }, modifier = Modifier.fillMaxWidth())
                            }
                        }

                        if (rule.ruleType != "execution") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                Column(modifier = Modifier.weight(2f)) {
                                    Text(
                                        text = if (rule.ruleType == "match") "Query / Pattern (* for all lines)" else "Pre-Filter Query (* for all lines)",
                                        fontSize = 10.5.sp,
                                        color = colors.textSecondary
                                    )
                                    TextField(value = rule.query, onValueChange = { updateRule(rule.copy(query = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.isRegex, onCheckedChange = { updateRule(rule.copy(isRegex = it, isQueryMode = if (it) false else rule.isQueryMode)) })
                                    Text("Regex", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.isQueryMode, onCheckedChange = { updateRule(rule.copy(isQueryMode = it, isRegex = if (it) false else rule.isRegex)) })
                                    Text("QueryDSL", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.matchCase, onCheckedChange = { updateRule(rule.copy(matchCase = it)) })
                                    Text("Case", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.includeFullEvent, onCheckedChange = { updateRule(rule.copy(includeFullEvent = it)) })
                                    Text("Full Event", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                            }
                        }

                        if (rule.ruleType == "process_filter" || rule.ruleType == "aggregate") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(2f)) {
                                    Text("Extract Pattern (RE2 with capture groups)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.extractPattern, onValueChange = { updateRule(rule.copy(extractPattern = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Column(modifier = Modifier.weight(0.5f)) {
                                    Text("Value Grp", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.valueGroup, onValueChange = { updateRule(rule.copy(valueGroup = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                if (rule.ruleType == "aggregate") {
                                    Column(modifier = Modifier.weight(0.5f)) {
                                        Text("GroupBy Grp", fontSize = 10.5.sp, color = colors.textSecondary)
                                        TextField(value = rule.groupByGroup, onValueChange = { updateRule(rule.copy(groupByGroup = it)) }, modifier = Modifier.fillMaxWidth())
                                    }
                                    Column(modifier = Modifier.weight(0.5f)) {
                                        Text("Unit (ms)", fontSize = 10.5.sp, color = colors.textSecondary)
                                        TextField(value = rule.valueUnit, onValueChange = { updateRule(rule.copy(valueUnit = it)) }, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Post-Filter Metric (value, avg, p95, max, sum, count)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.postFilterMetric, onValueChange = { updateRule(rule.copy(postFilterMetric = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Column(modifier = Modifier.weight(0.6f)) {
                                    Text("Op (>, >=, <, ==, !=, contains)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.postFilterOp, onValueChange = { updateRule(rule.copy(postFilterOp = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Target Value (e.g. 500 or ORD-123)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.postFilterValue, onValueChange = { updateRule(rule.copy(postFilterValue = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }

                        if (rule.ruleType == "execution") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Start Pattern (RE2)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.startPattern, onValueChange = { updateRule(rule.copy(startPattern = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("End Pattern (RE2)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.endPattern, onValueChange = { updateRule(rule.copy(endPattern = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                Column(modifier = Modifier.weight(0.6f)) {
                                    Text("Correlation Grp", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.correlationGroup, onValueChange = { updateRule(rule.copy(correlationGroup = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Column(modifier = Modifier.weight(0.8f)) {
                                    Text("Max Duration ms (-1=off)", fontSize = 10.5.sp, color = colors.textSecondary)
                                    TextField(value = rule.maxDurationMs, onValueChange = { updateRule(rule.copy(maxDurationMs = it)) }, modifier = Modifier.fillMaxWidth())
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.flagIncomplete, onCheckedChange = { updateRule(rule.copy(flagIncomplete = it)) })
                                    Text("Flag Incomplete", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Checkbox(checked = rule.includeFullEvent, onCheckedChange = { updateRule(rule.copy(includeFullEvent = it)) })
                                    Text("Full Event", fontSize = 10.5.sp, color = colors.textPrimary)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1.5f)) {
                                Text("Remediation Hint (optional)", fontSize = 10.5.sp, color = colors.textSecondary)
                                TextField(value = rule.remediationHint, onValueChange = { updateRule(rule.copy(remediationHint = it)) }, modifier = Modifier.fillMaxWidth())
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Runbook URL (optional)", fontSize = 10.5.sp, color = colors.textSecondary)
                                TextField(value = rule.runbookUrl, onValueChange = { updateRule(rule.copy(runbookUrl = it)) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiSkillPromptPanel(
    promptText: String,
    onCopyPrompt: () -> Unit,
    onPasteAndImport: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = UmbrixTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfacePanel)
            .border(1.dp, colors.accentPrimary.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "AI Skill.md Prompt for Authoring Umbrix Templates",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Copy & paste into Antigravity, Claude Code, Cursor, or ChatGPT — or let MCP agents call get_issue_template_schema + save_issue_template directly.",
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DefaultButton(onClick = onCopyPrompt) {
                    Text("📋 Copy Skill.md Prompt", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onPasteAndImport) {
                    Text("Paste AI JSON & Import", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onClose) {
                    Text("← Back", fontSize = 12.sp)
                }
            }
        }

        Divider(Orientation.Horizontal)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = promptText,
                fontSize = 11.sp,
                fontFamily = UmbrixTheme.editorFontFamily,
                color = colors.textPrimary
            )
        }
    }
}

@Composable
private fun DiagnosticTemplatesGuidePanel(
    userTemplatesDir: String,
    sharedTeamDir: String,
    onOpenAiSkill: () -> Unit,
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
                    text = "Repeatable off-heap log triage, aggregation, execution checks & AI-authored templates.",
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DefaultButton(onClick = onOpenAiSkill) {
                    Text("✨ Open AI Skill Prompt", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onCloseGuide) {
                    Text("← Back to Templates", fontSize = 12.sp)
                }
            }
        }

        Divider(Orientation.Horizontal)

        GuideSection(
            title = "1. Supported Rule Types",
            bullets = listOf(
                "Match: Fast off-heap literal, RE2 regex, Umbrix QueryDSL, or wildcard (*) matching.",
                "Process → Filter: Narrow candidate lines, extract a field via RE2 capture group, and filter by numeric (>, >=, <, ==, !=) or string (==, !=, contains) criteria.",
                "Aggregate / Timing: Extract numeric/duration values, optionally group by endpoint/order/thread, compute count/sum/avg/min/p50/p95/p99/max, and flag groups exceeding post-filter thresholds.",
                "Execution Check: Correlate Start & End patterns by ID, measure wall-clock duration from line timestamps, and flag slow (> maxDurationMs) or incomplete/hung executions."
            )
        )

        GuideSection(
            title = "2. Creating, Editing & Sharing Templates",
            bullets = listOf(
                "Edit / Duplicate / View JSON: Select any template to edit all rules, duplicate templates, preview raw JSON, copy JSON, export to file, delete templates, or restore starter defaults.",
                "Paste JSON: Copy a template JSON from chat, Slack, or an AI assistant and click 'Paste JSON' to validate and import in one click.",
                "Shared Team Folder: Point 'Shared Team Templates Folder' to a Git repo or shared drive so your whole team stays in sync.",
                "Storage precedence: Shared Team Folder → User Folder ($userTemplatesDir). Starter templates are seeded into your User Folder on first run and can be restored anytime with 'Restore Defaults'. Shared folder: ${sharedTeamDir.ifBlank { "(not configured)" }}"
            )
        )

        GuideSection(
            title = "3. AI Agent & MCP Server Exposure",
            bullets = listOf(
                "No MCP required: Click '✨ AI Skill Prompt' above to copy a universal SKILL.md prompt for Antigravity, Claude Code, Cursor, or ChatGPT, then click 'Paste JSON' to import the AI's output.",
                "With Umbrix MCP Server connected, AI agents can inspect, author, and run templates directly:",
                "• get_issue_template_schema() — Returns the canonical JSON schema, RE2 guidelines, and worked examples.",
                "• save_issue_template(template_json, overwrite?) — Validates RE2 safety and saves a new/updated template.",
                "• delete_issue_template(template_id) — Deletes a user-saved template.",
                "• list_issue_templates(tag?), get_issue_template(template_id), run_issue_template(template_id, max_samples?)"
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
