package umbrix.core.templates

import com.google.re2j.{Matcher, Pattern, PatternSyntaxException}
import it.unimi.dsi.fastutil.doubles.DoubleArrayList
import it.unimi.dsi.fastutil.longs.LongArrayList
import org.roaringbitmap.longlong.Roaring64NavigableMap
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import umbrix.core.model.QueryAst
import umbrix.core.search.SearchResult
import umbrix.core.session.LogSession
import umbrix.core.types.LineIndex
import umbrix.index.TemporalCheckpointBuilder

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
  errorMessage: Option[String] = None,
  metricsSummary: List[String] = Nil
) {
  def sampleHitsJava: java.util.List[DiagnosticSampleHit] = sampleHits.asJava
  def metricsSummaryJava: java.util.List[String] = metricsSummary.asJava
}

/**
 * Aggregated triage report for a [DiagnosticTemplate] run against an active [LogSession].
 *
 * Preserves Umbrix's zero-heap invariant by representing all matched lines in compressed
 * 64-bit Roaring bitmaps and only materializing Strings for a bounded sample of preview lines
 * or bounded candidate slices during extraction/aggregation.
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
      sb.append(s"- [$statusTag] ${result.rule.name} (${result.rule.id}) [${result.rule.ruleType.id}]: ${result.matchCount} match(es) (threshold >= ${result.rule.minMatchThreshold})\n")
      if (result.errorMessage.isDefined) {
        sb.append(s"  Error: ${result.errorMessage.get}\n")
      } else {
        if (result.metricsSummary.nonEmpty) {
          sb.append("  Metrics:\n")
          result.metricsSummary.foreach { line =>
            sb.append(s"    $line\n")
          }
        }
        if (result.isFlagged) {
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
    }
    sb.toString
  }
}

/**
 * Executes [DiagnosticTemplate] rules against an active [LogSession] using Umbrix's
 * off-heap SIMD & RE2J linear-time search engine.
 *
 * Supports:
 * - `Match`: Literal, RE2 regex, QueryDSL, or wildcard (`*`) matching
 * - `ProcessFilter`: Extract fields via RE2 and filter by numeric/string criteria
 * - `Aggregate`: Extract numeric/timing values, group & compute count/sum/avg/min/max/p50/p95/p99, and post-filter
 * - `Execution`: Correlate start/end patterns by ID, measure durations, and flag slow or incomplete executions
 */
object DiagnosticTemplateEngine {

  private final val MaxCandidateScanLineChars: Int = 2048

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
            errorMessage = Some(errorMsg),
            metricsSummary = Nil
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
    rule.ruleType match {
      case DiagnosticRuleType.Match =>
        evaluateMatchRule(session, rule, maxSamples)
      case DiagnosticRuleType.ProcessFilter =>
        evaluateProcessFilterRule(session, rule, maxSamples)
      case DiagnosticRuleType.Aggregate =>
        evaluateAggregateRule(session, rule, maxSamples)
      case DiagnosticRuleType.Execution =>
        evaluateExecutionRule(session, rule, maxSamples)
    }
  }

  private def resolveCandidateBitmap(session: LogSession, rule: DiagnosticRule): Either[String, Roaring64NavigableMap] = {
    val trimmedQuery = if (rule.query == null) "" else rule.query.trim
    if (trimmedQuery.isEmpty || trimmedQuery == "*") {
      val allLines = new Roaring64NavigableMap()
      val total = session.totalLines.value
      if (total > 0L) {
        allLines.addRange(0L, total)
      }
      Right(allLines)
    } else if (rule.isQueryMode) {
      session.search(trimmedQuery).left.map(_.message).map(_.matchingLines)
    } else if (rule.isRegex) {
      compileRe2(trimmedQuery, rule.matchCase).map { compiled =>
        session.searchEngine.execute(QueryAst.Regex(compiled)).matchingLines
      }
    } else {
      Right(session.searchEngine.execute(QueryAst.Literal(trimmedQuery, rule.matchCase)).matchingLines)
    }
  }

  private def compileRe2(patternText: String, matchCase: Boolean): Either[String, Pattern] = {
    try {
      val flags = if (matchCase) Pattern.MULTILINE else (Pattern.MULTILINE | Pattern.CASE_INSENSITIVE)
      Right(Pattern.compile(patternText, flags))
    } catch {
      case err: PatternSyntaxException =>
        Left(s"Invalid RE2 regex '$patternText': ${err.getMessage}")
    }
  }

  private def evaluateMatchRule(
    session: LogSession,
    rule: DiagnosticRule,
    maxSamples: Int
  ): Either[String, DiagnosticRuleResult] = {
    resolveCandidateBitmap(session, rule).map { rawMatches =>
      val finalLines = maybeExpandFullEvents(session, rule, rawMatches)
      val matchCount = rawMatches.getLongCardinality
      val isFlagged = matchCount >= rule.minMatchThreshold
      val samples = collectSamples(session, rawMatches, maxSamples)
      DiagnosticRuleResult(
        rule = rule,
        matchCount = matchCount,
        isFlagged = isFlagged,
        matchingLines = finalLines,
        sampleHits = samples,
        errorMessage = None,
        metricsSummary = Nil
      )
    }
  }

  private def evaluateProcessFilterRule(
    session: LogSession,
    rule: DiagnosticRule,
    maxSamples: Int
  ): Either[String, DiagnosticRuleResult] = {
    val extractPatStr = rule.extractPattern.trim
    if (extractPatStr.isEmpty) {
      evaluateMatchRule(session, rule, maxSamples)
    } else {
      for {
        candidates <- resolveCandidateBitmap(session, rule)
        compiledExtract <- compileRe2(extractPatStr, rule.matchCase)
      } yield {
        val filtered = new Roaring64NavigableMap()
        val targetOp = rule.postFilterOp.trim.toLowerCase
        val targetValStr = rule.postFilterValue.trim
        val targetValNumOpt = targetValStr.toDoubleOption
        val valueGroup = math.max(0, rule.valueGroup)

        var extractedCount: Long = 0L
        val iter = candidates.getLongIterator
        while (iter.hasNext) {
          val lineIdx = iter.next()
          val lineText = session.getLineText(LineIndex(lineIdx), MaxCandidateScanLineChars)
          val matcher = compiledExtract.matcher(lineText)
          if (matcher.find()) {
            val extracted = extractGroupSafe(matcher, valueGroup)
            if (extracted != null) {
              extractedCount += 1L
              val passes = if (targetOp.isEmpty || targetValStr.isEmpty) {
                true
              } else {
                evaluateFilterPredicate(extracted, targetOp, targetValStr, targetValNumOpt)
              }
              if (passes) {
                filtered.addLong(lineIdx)
              }
            }
          }
        }

        val finalLines = maybeExpandFullEvents(session, rule, filtered)
        val matchCount = filtered.getLongCardinality
        val isFlagged = matchCount >= rule.minMatchThreshold
        val filterDesc = if (targetOp.nonEmpty && targetValStr.nonEmpty) {
          s"filter: value $targetOp $targetValStr"
        } else {
          "filter: extracted present"
        }
        val summary = List(
          s"Scanned ${candidates.getLongCardinality} candidates -> extracted $extractedCount -> matched $matchCount ($filterDesc)"
        )
        DiagnosticRuleResult(
          rule = rule,
          matchCount = matchCount,
          isFlagged = isFlagged,
          matchingLines = finalLines,
          sampleHits = collectSamples(session, filtered, maxSamples),
          errorMessage = None,
          metricsSummary = summary
        )
      }
    }
  }

  private final class GroupAccumulator {
    val values: DoubleArrayList = new DoubleArrayList(64)
    val lines: LongArrayList = new LongArrayList(64)
    var sum: Double = 0.0
    var minVal: Double = Double.PositiveInfinity
    var maxVal: Double = Double.NegativeInfinity

    def add(value: Double, lineIdx: Long): Unit = {
      values.add(value)
      lines.add(lineIdx)
      sum += value
      if (value < minVal) minVal = value
      if (value > maxVal) maxVal = value
    }

    def count: Int = values.size()
    def avg: Double = if (count == 0) 0.0 else sum / count.toDouble
  }

  private def evaluateAggregateRule(
    session: LogSession,
    rule: DiagnosticRule,
    maxSamples: Int
  ): Either[String, DiagnosticRuleResult] = {
    val extractPatStr = rule.extractPattern.trim
    if (extractPatStr.isEmpty) {
      Left(s"Aggregate rule '${rule.id}' requires a non-empty 'extractPattern' with a numeric capture group.")
    } else {
      for {
        candidates <- resolveCandidateBitmap(session, rule)
        compiledExtract <- compileRe2(extractPatStr, rule.matchCase)
      } yield {
        val valueGroup = math.max(0, rule.valueGroup)
        val groupByGroup = math.max(0, rule.groupByGroup)
        val unitSuffix = if (rule.valueUnit.nonEmpty) rule.valueUnit else ""
        val metricName = rule.postFilterMetric.trim.toLowerCase
        val filterOp = rule.postFilterOp.trim.toLowerCase
        val filterValStr = rule.postFilterValue.trim
        val filterValNumOpt = filterValStr.toDoubleOption
        val isPerLineValueFilter = metricName == "value" && filterOp.nonEmpty && filterValNumOpt.isDefined

        val groups = mutable.LinkedHashMap.empty[String, GroupAccumulator]
        val iter = candidates.getLongIterator
        while (iter.hasNext) {
          val lineIdx = iter.next()
          val lineText = session.getLineText(LineIndex(lineIdx), MaxCandidateScanLineChars)
          val matcher = compiledExtract.matcher(lineText)
          if (matcher.find()) {
            val rawVal = extractGroupSafe(matcher, valueGroup)
            val parsedOpt = if (rawVal != null) rawVal.trim.toDoubleOption else None
            parsedOpt.foreach { numericVal =>
              val includeLine = !isPerLineValueFilter || compareNumeric(numericVal, filterOp, filterValNumOpt.get)
              if (includeLine) {
                val groupKey = if (groupByGroup > 0) {
                  val extractedGroup = extractGroupSafe(matcher, groupByGroup)
                  if (extractedGroup != null && extractedGroup.nonEmpty) extractedGroup else "(ungrouped)"
                } else {
                  "ALL"
                }
                val acc = groups.getOrElseUpdate(groupKey, new GroupAccumulator())
                acc.add(numericVal, lineIdx)
              }
            }
          }
        }

        val offendingLines = new Roaring64NavigableMap()
        val summaryLines = mutable.ListBuffer.empty[String]
        var flaggedGroupCount: Long = 0L

        groups.foreach { case (groupKey, acc) =>
          val sorted = acc.values.toDoubleArray
          java.util.Arrays.sort(sorted)
          val p50 = percentile(sorted, 0.50)
          val p95 = percentile(sorted, 0.95)
          val p99 = percentile(sorted, 0.99)
          val count = acc.count
          val avg = acc.avg
          val sum = acc.sum
          val minV = if (count > 0) acc.minVal else 0.0
          val maxV = if (count > 0) acc.maxVal else 0.0

          val metricTargetVal: Option[Double] = metricName match {
            case "count" => Some(count.toDouble)
            case "sum" => Some(sum)
            case "avg" | "mean" => Some(avg)
            case "min" => Some(minV)
            case "max" => Some(maxV)
            case "p50" | "median" => Some(p50)
            case "p95" => Some(p95)
            case "p99" => Some(p99)
            case _ => None
          }

          val groupFlagged: Boolean = if (isPerLineValueFilter) {
            count > 0
          } else if (metricTargetVal.isDefined && filterOp.nonEmpty && filterValNumOpt.isDefined) {
            compareNumeric(metricTargetVal.get, filterOp, filterValNumOpt.get)
          } else {
            count >= rule.minMatchThreshold
          }

          val prefix = if (groupFlagged) "[FLAGGED] " else ""
          summaryLines += f"$prefix$groupKey: n=$count, sum=$sum%.1f$unitSuffix, avg=$avg%.1f$unitSuffix, min=$minV%.1f$unitSuffix, p50=$p50%.1f$unitSuffix, p95=$p95%.1f$unitSuffix, p99=$p99%.1f$unitSuffix, max=$maxV%.1f$unitSuffix"

          if (groupFlagged) {
            flaggedGroupCount += 1L
            var idx = 0
            while (idx < acc.lines.size()) {
              offendingLines.addLong(acc.lines.getLong(idx))
              idx += 1
            }
          }
        }

        val finalLines = maybeExpandFullEvents(session, rule, offendingLines)
        val matchCount = offendingLines.getLongCardinality
        val isFlagged = if (metricName.nonEmpty && filterOp.nonEmpty && filterValNumOpt.isDefined && !isPerLineValueFilter) {
          flaggedGroupCount >= 1L
        } else {
          matchCount >= rule.minMatchThreshold
        }

        DiagnosticRuleResult(
          rule = rule,
          matchCount = matchCount,
          isFlagged = isFlagged,
          matchingLines = finalLines,
          sampleHits = collectSamples(session, offendingLines, maxSamples),
          errorMessage = None,
          metricsSummary = summaryLines.take(20).toList
        )
      }
    }
  }

  private final case class ExecutionStart(lineIndex: Long, timestampMicros: Option[Long])

  private def evaluateExecutionRule(
    session: LogSession,
    rule: DiagnosticRule,
    maxSamples: Int
  ): Either[String, DiagnosticRuleResult] = {
    val startPatStr = rule.startPattern.trim
    val endPatStr = rule.endPattern.trim
    if (startPatStr.isEmpty) {
      Left(s"Execution rule '${rule.id}' requires a non-empty 'startPattern'.")
    } else {
      for {
        compiledStart <- compileRe2(startPatStr, rule.matchCase)
        compiledEndOpt <- if (endPatStr.nonEmpty) compileRe2(endPatStr, rule.matchCase).map(Some(_)) else Right(None)
      } yield {
        val startBitmap = session.searchEngine.execute(QueryAst.Regex(compiledStart)).matchingLines
        val endBitmap = compiledEndOpt match {
          case Some(endPat) => session.searchEngine.execute(QueryAst.Regex(endPat)).matchingLines
          case None => new Roaring64NavigableMap()
        }

        // Merge start and end candidate lines in chronological file order
        val combined = new Roaring64NavigableMap()
        combined.or(startBitmap)
        combined.or(endBitmap)

        val corrGroup = math.max(0, rule.correlationGroup)
        val detectedFmt = session.temporalIndex.detectedFormat
        val openStarts = mutable.LinkedHashMap.empty[String, ExecutionStart]
        val durationsMs = new DoubleArrayList(64)
        val offendingLines = new Roaring64NavigableMap()

        var totalStarts: Long = 0L
        var completedCount: Long = 0L
        var slowCount: Long = 0L

        val iter = combined.getLongIterator
        while (iter.hasNext) {
          val lineIdx = iter.next()
          val isStart = startBitmap.contains(lineIdx)
          val isEnd = endBitmap.contains(lineIdx)
          val lineText = session.getLineText(LineIndex(lineIdx), MaxCandidateScanLineChars)
          val tsMicros = parseLineTimestampMicros(session, lineIdx, detectedFmt)

          if (isStart) {
            val m = compiledStart.matcher(lineText)
            if (m.find()) {
              totalStarts += 1L
              val key = if (corrGroup > 0) {
                val g = extractGroupSafe(m, corrGroup)
                if (g != null && g.nonEmpty) g else s"__seq_$totalStarts"
              } else {
                "__default__"
              }
              openStarts.put(key, ExecutionStart(lineIdx, tsMicros))
            }
          }

          if (isEnd && compiledEndOpt.isDefined) {
            val m = compiledEndOpt.get.matcher(lineText)
            if (m.find()) {
              val key = if (corrGroup > 0) {
                val g = extractGroupSafe(m, corrGroup)
                if (g != null && g.nonEmpty) g else "__default__"
              } else {
                "__default__"
              }
              openStarts.remove(key).foreach { started =>
                completedCount += 1L
                val durMsOpt = for {
                  sTs <- started.timestampMicros
                  eTs <- tsMicros
                } yield math.max(0.0, (eTs - sTs).toDouble / 1000.0)

                durMsOpt.foreach { dMs =>
                  durationsMs.add(dMs)
                  if (rule.maxDurationMs >= 0L && dMs > rule.maxDurationMs.toDouble) {
                    slowCount += 1L
                    offendingLines.addLong(started.lineIndex)
                    offendingLines.addLong(lineIdx)
                  }
                }
              }
            }
          }
        }

        val incompleteCount = openStarts.size.toLong
        if (rule.flagIncomplete) {
          openStarts.values.foreach { started =>
            offendingLines.addLong(started.lineIndex)
          }
        }
        if (rule.maxDurationMs < 0L && !rule.flagIncomplete) {
          // Pure execution inventory mode: include all matched start/end lines
          offendingLines.or(combined)
        }

        val summaryLines = mutable.ListBuffer.empty[String]
        summaryLines += s"Executions: started=$totalStarts, completed=$completedCount, incomplete=$incompleteCount, slow(> ${rule.maxDurationMs}ms)=$slowCount"
        if (!durationsMs.isEmpty) {
          val sorted = durationsMs.toDoubleArray
          java.util.Arrays.sort(sorted)
          var sum = 0.0
          var idx = 0
          while (idx < sorted.length) {
            sum += sorted(idx)
            idx += 1
          }
          val avg = sum / sorted.length.toDouble
          val p50 = percentile(sorted, 0.50)
          val p95 = percentile(sorted, 0.95)
          val maxV = sorted(sorted.length - 1)
          summaryLines += f"Duration (ms): avg=$avg%.1f, p50=$p50%.1f, p95=$p95%.1f, max=$maxV%.1f"
        }
        if (rule.flagIncomplete && incompleteCount > 0L) {
          val sampleIncompleteIds = openStarts.keys.take(5).mkString(", ")
          summaryLines += s"Incomplete execution IDs (sample): $sampleIncompleteIds"
        }

        val finalLines = maybeExpandFullEvents(session, rule, offendingLines)
        val matchCount = offendingLines.getLongCardinality
        val isFlagged = if (rule.flagIncomplete || rule.maxDurationMs >= 0L) {
          (slowCount + (if (rule.flagIncomplete) incompleteCount else 0L)) >= rule.minMatchThreshold
        } else {
          totalStarts >= rule.minMatchThreshold
        }

        DiagnosticRuleResult(
          rule = rule,
          matchCount = matchCount,
          isFlagged = isFlagged,
          matchingLines = finalLines,
          sampleHits = collectSamples(session, offendingLines, maxSamples),
          errorMessage = None,
          metricsSummary = summaryLines.toList
        )
      }
    }
  }

  private def parseLineTimestampMicros(session: LogSession, lineIdx: Long, detectedFormat: Int): Option[Long] = {
    val offset = session.indexer.byteOffsetForLine(LineIndex(lineIdx)).value
    val remaining = session.fileSizeBytes - offset
    if (remaining <= 0L) {
      None
    } else {
      val slice = session.storageReader.readSlice(offset, math.min(remaining, 128L))
      TemporalCheckpointBuilder.tryParseTimestamp(slice, detectedFormat)
    }
  }

  private def maybeExpandFullEvents(
    session: LogSession,
    rule: DiagnosticRule,
    lines: Roaring64NavigableMap
  ): Roaring64NavigableMap = {
    if (rule.includeFullEvent && !lines.isEmpty) {
      session.eventClassifier.expandMatchesToFullEvents(lines)
    } else {
      lines
    }
  }

  private def collectSamples(
    session: LogSession,
    lines: Roaring64NavigableMap,
    maxSamples: Int
  ): List[DiagnosticSampleHit] = {
    val samples = mutable.ListBuffer.empty[DiagnosticSampleHit]
    if (!lines.isEmpty && maxSamples > 0) {
      val iterator = lines.getLongIterator
      var collected = 0
      while (iterator.hasNext && collected < maxSamples) {
        val lineIdx = iterator.next()
        val snippet = session.getLineText(LineIndex(lineIdx), 320)
        samples += DiagnosticSampleHit(lineIdx + 1L, snippet)
        collected += 1
      }
    }
    samples.toList
  }

  private def extractGroupSafe(matcher: Matcher, groupIndex: Int): String = {
    if (groupIndex <= matcher.groupCount()) {
      matcher.group(groupIndex)
    } else {
      null
    }
  }

  private def evaluateFilterPredicate(
    extracted: String,
    op: String,
    targetStr: String,
    targetNumOpt: Option[Double]
  ): Boolean = {
    val extractedNumOpt = extracted.trim.toDoubleOption
    (extractedNumOpt, targetNumOpt) match {
      case (Some(lhs), Some(rhs)) =>
        compareNumeric(lhs, op, rhs)
      case _ =>
        op match {
          case "==" | "=" | "eq" => extracted.equalsIgnoreCase(targetStr)
          case "!=" | "ne" => !extracted.equalsIgnoreCase(targetStr)
          case "contains" => extracted.toLowerCase.contains(targetStr.toLowerCase)
          case "!contains" => !extracted.toLowerCase.contains(targetStr.toLowerCase)
          case _ => false
        }
    }
  }

  private def compareNumeric(lhs: Double, op: String, rhs: Double): Boolean = {
    op match {
      case ">" | "gt" => lhs > rhs
      case ">=" | "gte" => lhs >= rhs
      case "<" | "lt" => lhs < rhs
      case "<=" | "lte" => lhs <= rhs
      case "==" | "=" | "eq" => math.abs(lhs - rhs) < 1e-9
      case "!=" | "ne" => math.abs(lhs - rhs) >= 1e-9
      case _ => false
    }
  }

  private def percentile(sorted: Array[Double], quantile: Double): Double = {
    if (sorted.isEmpty) {
      0.0
    } else {
      val idx = math.min(sorted.length - 1, math.max(0, math.ceil(quantile * sorted.length).toInt - 1))
      sorted(idx)
    }
  }
}
