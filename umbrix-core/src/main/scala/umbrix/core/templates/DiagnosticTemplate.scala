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
 * Single check/rule inside a shareable diagnostic issue template.
 *
 * Uses Umbrix's ReDoS-immune query engine (`QueryAst` / RE2J / SIMD literal search).
 */
final case class DiagnosticRule(
  id: String,
  name: String,
  description: String = "",
  query: String,
  isRegex: Boolean = false,
  isQueryMode: Boolean = false,
  matchCase: Boolean = false,
  severity: DiagnosticSeverity = DiagnosticSeverity.High,
  minMatchThreshold: Long = 1L,
  remediationHint: String = "",
  runbookUrl: String = ""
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
}
