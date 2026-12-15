package umbrix.core.templates

import com.google.re2j.{Pattern, PatternSyntaxException}
import org.roaringbitmap.longlong.Roaring64NavigableMap
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import umbrix.core.model.QueryAst
import umbrix.core.search.SearchResult
import umbrix.core.session.LogSession
import umbrix.core.types.LineIndex

/**
 * Sample matching line captured for triage previews and MCP agent reports.
 */
final case class DiagnosticSampleHit(
  lineNumberOneBased: Long,
  lineText: String
)

/**
 * Result of evaluating a single [DiagnosticRule] against an active [LogSession].
 */
final case class DiagnosticRuleResult(
  rule: DiagnosticRule,
  matchCount: Long,
  isFlagged: Boolean,
  matchingLines: Roaring64NavigableMap,
  sampleHits: List[DiagnosticSampleHit],
  errorMessage: Option[String] = None
) {
  def sampleHitsJava: java.util.List[DiagnosticSampleHit] = sampleHits.asJava
}

/**
 * Aggregated triage report for a [DiagnosticTemplate] run against an active [LogSession].
 *
 * Preserves Umbrix's zero-heap invariant by representing all matched lines in compressed
 * 64-bit Roaring bitmaps and only materializing Strings for a bounded sample of preview lines.
 */
final case class DiagnosticTriageReport(
  template: DiagnosticTemplate,
  fileName: String,
  durationMs: Long,
  ruleResults: List[DiagnosticRuleResult],
  combinedFlaggedLines: Roaring64NavigableMap
) {
  def ruleResultsJava: java.util.List[DiagnosticRuleResult] = ruleResults.asJava
  def flaggedRuleCount: Int = ruleResults.count(_.isFlagged)
  def totalRuleCount: Int = ruleResults.size
  def totalFlaggedLines: Long = combinedFlaggedLines.getLongCardinality

  /** Formats a structured triage summary suitable for MCP AI agent investigations. */
  def formatForMcp(): String = {
    val sb = new StringBuilder(1024)
    sb.append(s"Diagnostic Triage Report: ${template.name} (${template.id})\n")
    sb.append(s"File: $fileName | Duration: ${durationMs}ms | Flagged Rules: $flaggedRuleCount/$totalRuleCount | Unique Flagged Lines: $totalFlaggedLines\n")
    if (template.description.nonEmpty) {
      sb.append(s"Description: ${template.description}\n")
    }
    sb.append("\n")

    ruleResults.foreach { result =>
      val statusTag = if (result.errorMessage.isDefined) {
        "ERROR"
      } else if (result.isFlagged) {
        s"FLAGGED [${result.rule.severity.displayLabel}]"
      } else {
        "CLEAR"
      }
      sb.append(s"- [$statusTag] ${result.rule.name} (${result.rule.id}): ${result.matchCount} match(es) (threshold >= ${result.rule.minMatchThreshold})\n")
      if (result.errorMessage.isDefined) {
        sb.append(s"  Error: ${result.errorMessage.get}\n")
      } else if (result.isFlagged) {
        if (result.rule.remediationHint.nonEmpty) {
          sb.append(s"  Remediation: ${result.rule.remediationHint}\n")
        }
        if (result.rule.runbookUrl.nonEmpty) {
          sb.append(s"  Runbook: ${result.rule.runbookUrl}\n")
        }
        if (result.sampleHits.nonEmpty) {
          sb.append("  Sample Hits:\n")
          result.sampleHits.foreach { hit =>
            sb.append(s"    L${hit.lineNumberOneBased}: ${hit.lineText}\n")
          }
        }
      }
    }
    sb.toString
  }
}

/**
 * Executes [DiagnosticTemplate] rules against an active [LogSession] using Umbrix's
 * off-heap SIMD & RE2J linear-time search engine.
 */
object DiagnosticTemplateEngine {

  def evaluate(
    session: LogSession,
    template: DiagnosticTemplate,
    maxSamplesPerRule: Int = 5
  ): DiagnosticTriageReport = {
    val startNanos = System.nanoTime()
    val combinedFlagged = new Roaring64NavigableMap()

    val ruleResults = template.rules.map { rule =>
      evaluateRule(session, rule, maxSamplesPerRule) match {
        case Right(result) =>
          if (result.isFlagged && !result.matchingLines.isEmpty) {
            combinedFlagged.or(result.matchingLines)
          }
          result
        case Left(errorMsg) =>
          DiagnosticRuleResult(
            rule = rule,
            matchCount = 0L,
            isFlagged = false,
            matchingLines = new Roaring64NavigableMap(),
            sampleHits = Nil,
            errorMessage = Some(errorMsg)
          )
      }
    }

    val durationMs = math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L)
    DiagnosticTriageReport(
      template = template,
      fileName = session.fileName,
      durationMs = durationMs,
      ruleResults = ruleResults,
      combinedFlaggedLines = combinedFlagged
    )
  }

  private def evaluateRule(
    session: LogSession,
    rule: DiagnosticRule,
    maxSamples: Int
  ): Either[String, DiagnosticRuleResult] = {
    val searchOutcome: Either[String, SearchResult] = if (rule.isQueryMode) {
      session.search(rule.query).left.map(_.message)
    } else if (rule.isRegex) {
      try {
        val flags = if (rule.matchCase) Pattern.MULTILINE else (Pattern.MULTILINE | Pattern.CASE_INSENSITIVE)
        val compiled = Pattern.compile(rule.query, flags)
        Right(session.searchEngine.execute(QueryAst.Regex(compiled)))
      } catch {
        case err: PatternSyntaxException =>
          Left(s"Invalid regex '${rule.query}': ${err.getMessage}")
      }
    } else {
      Right(session.searchEngine.execute(QueryAst.Literal(rule.query, rule.matchCase)))
    }

    searchOutcome.map { searchResult =>
      val matchCount = searchResult.totalMatches
      val isFlagged = matchCount >= rule.minMatchThreshold
      val samples = mutable.ListBuffer.empty[DiagnosticSampleHit]
      if (matchCount > 0L && maxSamples > 0) {
        val iterator = searchResult.matchingLines.getLongIterator
        var collected = 0
        while (iterator.hasNext && collected < maxSamples) {
          val lineIdx = iterator.next()
          val snippet = session.getLineText(LineIndex(lineIdx), 320)
          samples += DiagnosticSampleHit(lineIdx + 1L, snippet)
          collected += 1
        }
      }
      DiagnosticRuleResult(
        rule = rule,
        matchCount = matchCount,
        isFlagged = isFlagged,
        matchingLines = searchResult.matchingLines,
        sampleHits = samples.toList,
        errorMessage = None
      )
    }
  }
}
