# Umbrix Diagnostic Issue Template Authoring Skill (`SKILL.md`)

Use this guide as a copy-pasteable prompt/skill for **Antigravity**, **Claude Code**, **Cursor**, **ChatGPT**, or any MCP-connected AI assistant to author portable JSON triage templates for Umbrix.

> **Tip:** You can also open **Tools → Diagnostic Issue Templates → ✨ AI Skill Prompt** inside Umbrix to copy this exact prompt with one click, and click **Paste JSON** to import the AI's output immediately.

---

## Copy-Paste Skill Prompt

```markdown
# Umbrix Diagnostic Issue Template Authoring Skill (SKILL.md)

You are authoring a portable JSON Diagnostic Issue Template for **Umbrix** (a high-performance desktop log & forensic analyzer).

## Output Contract
- Return a **single valid JSON object** (or call Umbrix MCP tool `save_issue_template` directly if connected).
- **ReDoS-Safe Regex Only (RE2):** All regex fields (`query` when `isRegex: true`, `extractPattern`, `startPattern`, `endPattern`) MUST be valid Google RE2 regular expressions. Do NOT use lookahead `(?=...)`, lookbehind `(?<=...)`, or backreferences `\1`.
- Every template must have a unique kebab-case `id`, human-readable `name`, and at least one rule in `rules`.

## Supported Rule Types (`ruleType`)
1. **`"match"`** *(default)* — Fast literal, RE2 regex, or Umbrix QueryDSL (`isQueryMode: true`) search. Use `query: "*"` to match all lines. Flags when `matchCount >= minMatchThreshold`.
2. **`"process_filter"`** — Process-then-filter pipeline: narrows lines with `query` (or `"*"` for all lines), extracts a field with `extractPattern` (`valueGroup` capture index, 1-based), and filters lines matching `postFilterOp` (`>`, `>=`, `<`, `<=`, `==`, `!=`, `contains`) against `postFilterValue`.
3. **`"aggregate"`** — Numeric & timing aggregation: narrows lines with `query`, extracts a numeric value with `extractPattern` (`valueGroup`), optionally groups by another capture group (`groupByGroup`, `0` = global), computes `count`, `sum`, `avg`, `min`, `max`, `p50`, `p95`, `p99`, and optionally filters groups/lines via `postFilterMetric` (`value`, `count`, `sum`, `avg`, `min`, `max`, `p50`, `p95`, `p99`), `postFilterOp`, and `postFilterValue`.
4. **`"execution"`** — Execution & duration check: correlates `startPattern` and `endPattern` via `correlationGroup` (e.g. orderId, requestId, jobId, thread), measures elapsed wall-clock duration from line timestamps, and flags executions exceeding `maxDurationMs` or never completing (`flagIncomplete: true`).

## Optional Cross-Cutting Rule Fields
- `includeFullEvent: true` — Expands each matched line to its full multi-line timestamped log event when filtering in Umbrix.
- `severity`: `"critical"` | `"high"` | `"medium"` | `"low"` | `"info"`
- `minMatchThreshold`: integer >= 1 (default `1`)
- `remediationHint` & `runbookUrl`: actionable next steps shown in triage reports.
```

---

## MCP Server Tool Reference

When connected to Umbrix's embedded MCP server, agents can manage and execute templates directly:

| Tool | Works Without Open Log? | Description |
| :--- | :---: | :--- |
| `get_issue_template_schema` | Yes | Returns the canonical JSON schema, RE2 constraints, and worked examples. |
| `save_issue_template` | Yes | Validates JSON + RE2 safety and saves to `~/.umbrix/templates/<id>.json`. |
| `delete_issue_template` | Yes | Deletes a user-saved template by ID (built-ins are protected). |
| `list_issue_templates` | Yes | Lists all built-in, shared-team, and user templates (optional `tag` filter). |
| `get_issue_template` | Yes | Returns the full portable JSON definition of a template. |
| `run_issue_template` | No | Executes the template against the active `LogSession` and returns a DLP-sanitized report with metrics and sample hits. |
