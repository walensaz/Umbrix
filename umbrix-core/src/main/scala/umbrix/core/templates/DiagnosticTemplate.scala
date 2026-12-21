package umbrix.core.templates

import scala.jdk.CollectionConverters.*

/**
 * Severity classification for diagnostic triage rules.
 */
enum DiagnosticSeverity(val id: String, val displayLabel: String) {
  case Critical extends DiagnosticSeverity("critical", "CRITICAL")
  case High extends DiagnosticSeverity("high", "HIGH")
  case Medium extends DiagnosticSeverity("medium", "MEDIUM")
  case Low extends DiagnosticSeverity("low", "LOW")
  case Info extends DiagnosticSeverity("info", "INFO")
}

object DiagnosticSeverity {
  def fromId(rawId: String): DiagnosticSeverity = {
    if (rawId == null) {
      DiagnosticSeverity.Medium
    } else {
      rawId.trim.toLowerCase match {
        case "critical" => DiagnosticSeverity.Critical
        case "high" => DiagnosticSeverity.High
        case "medium" => DiagnosticSeverity.Medium
        case "low" => DiagnosticSeverity.Low
        case "info" => DiagnosticSeverity.Info
        case _ => DiagnosticSeverity.Medium
      }
    }
  }
}

/**
 * Evaluation mode for a [DiagnosticRule].
 */
enum DiagnosticRuleType(val id: String, val displayLabel: String) {
  case Match extends DiagnosticRuleType("match", "Match")
  case Aggregate extends DiagnosticRuleType("aggregate", "Aggregate / Timing")
  case Execution extends DiagnosticRuleType("execution", "Execution Check")
  case ProcessFilter extends DiagnosticRuleType("process_filter", "Process → Filter")
}

object DiagnosticRuleType {
  def fromId(rawId: String): DiagnosticRuleType = {
    if (rawId == null) {
      DiagnosticRuleType.Match
    } else {
      rawId.trim.toLowerCase match {
        case "aggregate" | "timing" | "metric" => DiagnosticRuleType.Aggregate
        case "execution" | "sequence" | "pair" => DiagnosticRuleType.Execution
        case "process_filter" | "pipeline" | "filter" => DiagnosticRuleType.ProcessFilter
        case _ => DiagnosticRuleType.Match
      }
    }
  }
}

/**
 * Single check/rule inside a shareable diagnostic issue template.
 *
 * Uses Umbrix's ReDoS-immune query engine (`QueryAst` / RE2J / SIMD literal search)
 * and supports literal/regex/query matching, numeric/timing aggregation, start/end execution
 * checks, and process-then-filter pipelines.
 */
final case class DiagnosticRule(
  id: String,
  name: String,
  description: String = "",
  query: String = "",
  isRegex: Boolean = false,
  isQueryMode: Boolean = false,
  matchCase: Boolean = false,
  severity: DiagnosticSeverity = DiagnosticSeverity.High,
  minMatchThreshold: Long = 1L,
  remediationHint: String = "",
  runbookUrl: String = "",
  ruleType: DiagnosticRuleType = DiagnosticRuleType.Match,
  includeFullEvent: Boolean = false,
  extractPattern: String = "",
  valueGroup: Int = 1,
  groupByGroup: Int = 0,
  valueUnit: String = "",
  postFilterMetric: String = "",
  postFilterOp: String = "",
  postFilterValue: String = "",
  startPattern: String = "",
  endPattern: String = "",
  correlationGroup: Int = 1,
  maxDurationMs: Long = -1L,
  flagIncomplete: Boolean = false
)

/**
 * Shareable diagnostic triage template grouping related log checks for repeatable incident investigation.
 *
 * Serialized as portable JSON files under `~/.umbrix/templates/` (or team-shared repository directories)
 * and exposed to AI agents via the embedded MCP server.
 */
final case class DiagnosticTemplate(
  id: String,
  name: String,
  description: String = "",
  version: String = "1.0",
  author: String = "",
  tags: List[String] = Nil,
  rules: List[DiagnosticRule] = Nil,
  source: String = "user"
) {
  def tagsJava: java.util.List[String] = tags.asJava
  def rulesJava: java.util.List[DiagnosticRule] = rules.asJava
  def isBuiltIn: Boolean = source == "built-in"
  def isShared: Boolean = source.startsWith("shared:")
}
