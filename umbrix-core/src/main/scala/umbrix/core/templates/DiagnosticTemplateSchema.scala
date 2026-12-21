package umbrix.core.templates

/**
 * Canonical AI Skill / Prompt and JSON Schema documentation for authoring Umbrix
 * [DiagnosticTemplate] definitions.
 *
 * Shared between the UI ("AI Skill Prompt" dialog/copy action) and the embedded MCP server
 * (`get_issue_template_schema`) so human copy-paste prompts and MCP agents stay 100% in sync.
 */
object DiagnosticTemplateSchema {

  val aiSkillPrompt: String =
    """# Umbrix Diagnostic Issue Template Authoring Skill (SKILL.md)
      |
      |You are authoring a portable JSON Diagnostic Issue Template for **Umbrix** (a high-performance desktop log & forensic analyzer).
      |
      |## Output Contract
      |- Return a **single valid JSON object** (or call Umbrix MCP tool `save_issue_template` directly if connected).
      |- **ReDoS-Safe Regex Only (RE2):** All regex fields (`query` when `isRegex: true`, `extractPattern`, `startPattern`, `endPattern`) MUST be valid Google RE2 regular expressions. Do NOT use lookahead `(?=...)`, lookbehind `(?<=...)`, or backreferences `\1`.
      |- Every template must have a unique kebab-case `id`, human-readable `name`, and at least one rule in `rules`.
      |
      |## Supported Rule Types (`ruleType`)
      |1. **`"match"`** *(default)* — Fast literal, RE2 regex, or Umbrix QueryDSL (`isQueryMode: true`) search. Use `query: "*"` to match all lines. Flags when `matchCount >= minMatchThreshold`.
      |2. **`"process_filter"`** — Process-then-filter pipeline: narrows lines with `query` (or `"*"` for all lines), extracts a field with `extractPattern` (`valueGroup` capture index, 1-based), and filters lines matching `postFilterOp` (`>`, `>=`, `<`, `<=`, `==`, `!=`, `contains`) against `postFilterValue`.
      |3. **`"aggregate"`** — Numeric & timing aggregation: narrows lines with `query`, extracts a numeric value with `extractPattern` (`valueGroup`), optionally groups by another capture group (`groupByGroup`, `0` = global), computes `count`, `sum`, `avg`, `min`, `max`, `p50`, `p95`, `p99`, and optionally filters groups/lines via `postFilterMetric` (`value`, `count`, `sum`, `avg`, `min`, `max`, `p50`, `p95`, `p99`), `postFilterOp`, and `postFilterValue`.
      |4. **`"execution"`** — Execution & duration check: correlates `startPattern` and `endPattern` via `correlationGroup` (e.g. orderId, requestId, jobId, thread), measures elapsed wall-clock duration from line timestamps, and flags executions exceeding `maxDurationMs` or never completing (`flagIncomplete: true`).
      |
      |## Optional Cross-Cutting Rule Fields
      |- `includeFullEvent: true` — Expands each matched line to its full multi-line timestamped log event when filtering in Umbrix.
      |- `severity`: `"critical"` | `"high"` | `"medium"` | `"low"` | `"info"`
      |- `minMatchThreshold`: integer >= 1 (default `1`)
      |- `remediationHint` & `runbookUrl`: actionable next steps shown in triage reports.
      |
      |## Complete Example Template JSON
      |```json
      |{
      |  "id": "order-processing-health",
      |  "name": "Order Processing Latency & Failures",
      |  "description": "Detects slow order executions, high p95 durations, stuck orders, and specific error criteria.",
      |  "version": "1.0",
      |  "author": "AI Assistant",
      |  "tags": ["orders", "latency", "execution"],
      |  "rules": [
      |    {
      |      "id": "slow-order-p95",
      |      "name": "High Order Processing Duration (p95 > 500ms)",
      |      "description": "Aggregates duration per order type and flags groups where p95 exceeds 500ms.",
      |      "ruleType": "aggregate",
      |      "query": "duration=",
      |      "extractPattern": "orderType=([A-Za-z0-9_-]+).*duration=(\\d+(?:\\.\\d+)?)ms",
      |      "valueGroup": 2,
      |      "groupByGroup": 1,
      |      "valueUnit": "ms",
      |      "postFilterMetric": "p95",
      |      "postFilterOp": ">",
      |      "postFilterValue": "500",
      |      "severity": "high",
      |      "remediationHint": "Check downstream payment/inventory latency for flagged order types."
      |    },
      |    {
      |      "id": "large-batch-filter",
      |      "name": "Batch Size > 1000",
      |      "description": "Extracts batchSize and filters only lines where batchSize > 1000.",
      |      "ruleType": "process_filter",
      |      "query": "batchSize=",
      |      "extractPattern": "batchSize=(\\d+)",
      |      "valueGroup": 1,
      |      "postFilterMetric": "value",
      |      "postFilterOp": ">",
      |      "postFilterValue": "1000",
      |      "severity": "medium",
      |      "includeFullEvent": true,
      |      "remediationHint": "Large batches can cause memory spikes or lock contention."
      |    },
      |    {
      |      "id": "hung-order-execution",
      |      "name": "Hung or Slow Order Execution (> 30s)",
      |      "description": "Correlates OrderStarted and OrderCompleted by orderId and flags incomplete or >30s runs.",
      |      "ruleType": "execution",
      |      "startPattern": "OrderStarted.*orderId=([A-Za-z0-9-]+)",
      |      "endPattern": "OrderCompleted.*orderId=([A-Za-z0-9-]+)",
      |      "correlationGroup": 1,
      |      "maxDurationMs": 30000,
      |      "flagIncomplete": true,
      |      "severity": "critical",
      |      "includeFullEvent": true,
      |      "remediationHint": "Inspect thread state and downstream timeouts for incomplete order IDs."
      |    }
      |  ]
      |}
      |```
      |
      |## How to Import into Umbrix
      |- **With Umbrix MCP Server:** Call `save_issue_template` with the generated JSON string, then optionally call `run_issue_template` to test it on the active log.
      |- **Without MCP (Copy & Paste):** Copy the JSON output, open **Tools → Diagnostic Issue Templates** in Umbrix, and click **Paste JSON** (or save as `<id>.json` and click **Import JSON**).
      |""".stripMargin
}
