package umbrix.core.templates

import scala.collection.mutable

/**
 * Zero-dependency, reflection-free JSON serializer and parser for [DiagnosticTemplate].
 *
 * Produces clean, human-editable, Git-friendly JSON files suitable for team sharing.
 */
object DiagnosticTemplateJson {

  def toJson(template: DiagnosticTemplate): String = {
    val sb = new StringBuilder(1024)
    sb.append("{\n")
    appendStringField(sb, "  ", "id", template.id, trailingComma = true)
    appendStringField(sb, "  ", "name", template.name, trailingComma = true)
    appendStringField(sb, "  ", "description", template.description, trailingComma = true)
    appendStringField(sb, "  ", "version", template.version, trailingComma = true)
    appendStringField(sb, "  ", "author", template.author, trailingComma = true)
    sb.append("  \"tags\": [")
    template.tags.zipWithIndex.foreach { case (tag, idx) =>
      if (idx > 0) {
        sb.append(", ")
      }
      sb.append('"').append(escapeJson(tag)).append('"')
    }
    sb.append("],\n")
    sb.append("  \"rules\": [\n")
    template.rules.zipWithIndex.foreach { case (rule, idx) =>
      sb.append("    {\n")
      appendStringField(sb, "      ", "id", rule.id, trailingComma = true)
      appendStringField(sb, "      ", "name", rule.name, trailingComma = true)
      appendStringField(sb, "      ", "description", rule.description, trailingComma = true)
      appendStringField(sb, "      ", "query", rule.query, trailingComma = true)
      appendBooleanField(sb, "      ", "isRegex", rule.isRegex, trailingComma = true)
      appendBooleanField(sb, "      ", "isQueryMode", rule.isQueryMode, trailingComma = true)
      appendBooleanField(sb, "      ", "matchCase", rule.matchCase, trailingComma = true)
      appendStringField(sb, "      ", "severity", rule.severity.id, trailingComma = true)
      appendLongField(sb, "      ", "minMatchThreshold", rule.minMatchThreshold, trailingComma = true)
      if (rule.ruleType != DiagnosticRuleType.Match) {
        appendStringField(sb, "      ", "ruleType", rule.ruleType.id, trailingComma = true)
      }
      if (rule.includeFullEvent) {
        appendBooleanField(sb, "      ", "includeFullEvent", rule.includeFullEvent, trailingComma = true)
      }
      if (rule.extractPattern.nonEmpty) {
        appendStringField(sb, "      ", "extractPattern", rule.extractPattern, trailingComma = true)
        appendLongField(sb, "      ", "valueGroup", rule.valueGroup.toLong, trailingComma = true)
        if (rule.groupByGroup > 0) {
          appendLongField(sb, "      ", "groupByGroup", rule.groupByGroup.toLong, trailingComma = true)
        }
        if (rule.valueUnit.nonEmpty) {
          appendStringField(sb, "      ", "valueUnit", rule.valueUnit, trailingComma = true)
        }
      }
      if (rule.postFilterMetric.nonEmpty || rule.postFilterOp.nonEmpty || rule.postFilterValue.nonEmpty) {
        appendStringField(sb, "      ", "postFilterMetric", rule.postFilterMetric, trailingComma = true)
        appendStringField(sb, "      ", "postFilterOp", rule.postFilterOp, trailingComma = true)
        appendStringField(sb, "      ", "postFilterValue", rule.postFilterValue, trailingComma = true)
      }
      if (rule.startPattern.nonEmpty) {
        appendStringField(sb, "      ", "startPattern", rule.startPattern, trailingComma = true)
      }
      if (rule.endPattern.nonEmpty) {
        appendStringField(sb, "      ", "endPattern", rule.endPattern, trailingComma = true)
      }
      if (rule.ruleType == DiagnosticRuleType.Execution) {
        appendLongField(sb, "      ", "correlationGroup", rule.correlationGroup.toLong, trailingComma = true)
        if (rule.maxDurationMs >= 0L) {
          appendLongField(sb, "      ", "maxDurationMs", rule.maxDurationMs, trailingComma = true)
        }
        if (rule.flagIncomplete) {
          appendBooleanField(sb, "      ", "flagIncomplete", rule.flagIncomplete, trailingComma = true)
        }
      }
      appendStringField(sb, "      ", "remediationHint", rule.remediationHint, trailingComma = true)
      appendStringField(sb, "      ", "runbookUrl", rule.runbookUrl, trailingComma = false)
      sb.append("    }")
      if (idx + 1 < template.rules.size) {
        sb.append(",")
      }
      sb.append("\n")
    }
    sb.append("  ]\n")
    sb.append("}\n")
    sb.toString
  }

  def fromJson(rawJson: String, source: String = "user"): Either[String, DiagnosticTemplate] = {
    if (rawJson == null || rawJson.trim.isEmpty) {
      Left("Template JSON is empty.")
    } else {
      try {
        val parser = new SimpleJsonParser(rawJson)
        val parsed = parser.parseValue()
        parsed match {
          case obj: Map[?, ?] =>
            val rootMap = obj.asInstanceOf[Map[String, Any]]
            val id = stringField(rootMap, "id").trim
            val name = stringField(rootMap, "name").trim
            if (id.isEmpty || name.isEmpty) {
              Left("Template JSON must contain non-empty 'id' and 'name' fields.")
            } else {
              val description = stringField(rootMap, "description")
              val version = nonEmptyOrDefault(stringField(rootMap, "version"), "1.0")
              val author = stringField(rootMap, "author")
              val tags = rootMap.get("tags") match {
                case Some(list: List[?]) => list.collect { case s: String if s.trim.nonEmpty => s.trim }
                case _ => Nil
              }
              val rules = rootMap.get("rules") match {
                case Some(list: List[?]) =>
                  list.zipWithIndex.flatMap { case (elem, idx) =>
                    elem match {
                      case ruleObj: Map[?, ?] =>
                        val rMap = ruleObj.asInstanceOf[Map[String, Any]]
                        val rType = DiagnosticRuleType.fromId(stringField(rMap, "ruleType"))
                        val rQuery = stringField(rMap, "query").trim
                        val rExtract = stringField(rMap, "extractPattern").trim
                        val rStart = stringField(rMap, "startPattern").trim
                        val rEnd = stringField(rMap, "endPattern").trim
                        val hasValidTarget = rType match {
                          case DiagnosticRuleType.Match => rQuery.nonEmpty
                          case DiagnosticRuleType.Aggregate => rExtract.nonEmpty || rQuery.nonEmpty
                          case DiagnosticRuleType.ProcessFilter => rExtract.nonEmpty || rQuery.nonEmpty
                          case DiagnosticRuleType.Execution => rStart.nonEmpty
                        }
                        if (!hasValidTarget) {
                          None
                        } else {
                          val rId = nonEmptyOrDefault(stringField(rMap, "id"), s"rule-${idx + 1}")
                          val rName = nonEmptyOrDefault(stringField(rMap, "name"), rId)
                          Some(
                            DiagnosticRule(
                              id = rId,
                              name = rName,
                              description = stringField(rMap, "description"),
                              query = rQuery,
                              isRegex = boolField(rMap, "isRegex", default = false),
                              isQueryMode = boolField(rMap, "isQueryMode", default = false),
                              matchCase = boolField(rMap, "matchCase", default = false),
                              severity = DiagnosticSeverity.fromId(stringField(rMap, "severity")),
                              minMatchThreshold = math.max(1L, longField(rMap, "minMatchThreshold", default = 1L)),
                              remediationHint = stringField(rMap, "remediationHint"),
                              runbookUrl = stringField(rMap, "runbookUrl"),
                              ruleType = rType,
                              includeFullEvent = boolField(rMap, "includeFullEvent", default = false),
                              extractPattern = rExtract,
                              valueGroup = math.max(0, longField(rMap, "valueGroup", default = 1L).toInt),
                              groupByGroup = math.max(0, longField(rMap, "groupByGroup", default = 0L).toInt),
                              valueUnit = stringField(rMap, "valueUnit").trim,
                              postFilterMetric = stringField(rMap, "postFilterMetric").trim.toLowerCase,
                              postFilterOp = stringField(rMap, "postFilterOp").trim.toLowerCase,
                              postFilterValue = stringField(rMap, "postFilterValue").trim,
                              startPattern = rStart,
                              endPattern = rEnd,
                              correlationGroup = math.max(0, longField(rMap, "correlationGroup", default = 1L).toInt),
                              maxDurationMs = longField(rMap, "maxDurationMs", default = -1L),
                              flagIncomplete = boolField(rMap, "flagIncomplete", default = false)
                            )
                          )
                        }
                      case _ => None
                    }
                  }
                case _ => Nil
              }
              Right(
                DiagnosticTemplate(
                  id = id,
                  name = name,
                  description = description,
                  version = version,
                  author = author,
                  tags = tags,
                  rules = rules,
                  source = source
                )
              )
            }
          case _ =>
            Left("Template JSON root must be a JSON object.")
        }
      } catch {
        case err: Throwable =>
          Left(s"Invalid template JSON: ${err.getMessage}")
      }
    }
  }

  /**
   * Validates a parsed [DiagnosticTemplate] for required fields and RE2J regex safety
   * before persisting via UI or MCP tools.
   */
  def validateTemplate(template: DiagnosticTemplate): Either[String, DiagnosticTemplate] = {
    if (template.id == null || template.id.trim.isEmpty) {
      Left("Template 'id' must be non-empty.")
    } else if (template.name == null || template.name.trim.isEmpty) {
      Left("Template 'name' must be non-empty.")
    } else if (template.rules.isEmpty) {
      Left("Template must contain at least one valid rule.")
    } else {
      val errors = mutable.ListBuffer.empty[String]
      template.rules.foreach { rule =>
        if (rule.isRegex && rule.query.nonEmpty && rule.query != "*") {
          validateRe2(rule.id, "query", rule.query).foreach(errors += _)
        }
        if (rule.extractPattern.nonEmpty) {
          validateRe2(rule.id, "extractPattern", rule.extractPattern).foreach(errors += _)
        }
        if (rule.startPattern.nonEmpty) {
          validateRe2(rule.id, "startPattern", rule.startPattern).foreach(errors += _)
        }
        if (rule.endPattern.nonEmpty) {
          validateRe2(rule.id, "endPattern", rule.endPattern).foreach(errors += _)
        }
      }
      if (errors.nonEmpty) {
        Left(errors.mkString("\n"))
      } else {
        Right(template)
      }
    }
  }

  private def validateRe2(ruleId: String, fieldName: String, patternText: String): Option[String] = {
    try {
      com.google.re2j.Pattern.compile(patternText)
      None
    } catch {
      case err: com.google.re2j.PatternSyntaxException =>
        Some(s"Rule '$ruleId' has invalid RE2 regex in '$fieldName': ${err.getMessage}")
    }
  }

  private def appendStringField(sb: StringBuilder, indent: String, key: String, value: String, trailingComma: Boolean): Unit = {
    sb.append(indent).append('"').append(key).append("\": \"").append(escapeJson(if (value == null) "" else value)).append('"')
    if (trailingComma) {
      sb.append(',')
    }
    sb.append('\n')
  }

  private def appendBooleanField(sb: StringBuilder, indent: String, key: String, value: Boolean, trailingComma: Boolean): Unit = {
    sb.append(indent).append('"').append(key).append("\": ").append(value)
    if (trailingComma) {
      sb.append(',')
    }
    sb.append('\n')
  }

  private def appendLongField(sb: StringBuilder, indent: String, key: String, value: Long, trailingComma: Boolean): Unit = {
    sb.append(indent).append('"').append(key).append("\": ").append(value)
    if (trailingComma) {
      sb.append(',')
    }
    sb.append('\n')
  }

  private def escapeJson(raw: String): String = {
    val sb = new StringBuilder(raw.length + 8)
    var index = 0
    while (index < raw.length) {
      raw.charAt(index) match {
        case '"' => sb.append("\\\"")
        case '\\' => sb.append("\\\\")
        case '\n' => sb.append("\\n")
        case '\r' => sb.append("\\r")
        case '\t' => sb.append("\\t")
        case ch if ch < 0x20 => sb.append(f"\\u${ch.toInt}%04x")
        case ch => sb.append(ch)
      }
      index += 1
    }
    sb.toString
  }

  private def stringField(map: Map[String, Any], key: String): String = {
    map.get(key) match {
      case Some(s: String) => s
      case _ => ""
    }
  }

  private def boolField(map: Map[String, Any], key: String, default: Boolean): Boolean = {
    map.get(key) match {
      case Some(b: Boolean) => b
      case _ => default
    }
  }

  private def longField(map: Map[String, Any], key: String, default: Long): Long = {
    map.get(key) match {
      case Some(n: Number) => n.longValue()
      case _ => default
    }
  }

  private def nonEmptyOrDefault(value: String, default: String): String = {
    val trimmed = value.trim
    if (trimmed.isEmpty) default else trimmed
  }

  private final class SimpleJsonParser(input: String) {
    private var pos: Int = 0
    private val len: Int = input.length

    def parseValue(): Any = {
      skipWhitespace()
      if (pos >= len) {
        throw new IllegalArgumentException("Unexpected end of JSON input")
      }
      input.charAt(pos) match {
        case '{' => parseObject()
        case '[' => parseArray()
        case '"' => parseString()
        case 't' => expectLiteral("true"); true
        case 'f' => expectLiteral("false"); false
        case 'n' => expectLiteral("null"); null
        case ch if ch == '-' || (ch >= '0' && ch <= '9') => parseNumber()
        case ch => throw new IllegalArgumentException(s"Unexpected character '$ch' at position $pos")
      }
    }

    private def parseObject(): Map[String, Any] = {
      pos += 1 // consume '{'
      val result = mutable.LinkedHashMap.empty[String, Any]
      skipWhitespace()
      if (pos < len && input.charAt(pos) == '}') {
        pos += 1
        result.toMap
      } else {
        var continue = true
        while (continue) {
          skipWhitespace()
          if (pos >= len || input.charAt(pos) != '"') {
            throw new IllegalArgumentException(s"Expected string key at position $pos")
          }
          val key = parseString()
          skipWhitespace()
          if (pos >= len || input.charAt(pos) != ':') {
            throw new IllegalArgumentException(s"Expected ':' after key '$key' at position $pos")
          }
          pos += 1
          val value = parseValue()
          result.put(key, value)
          skipWhitespace()
          if (pos < len && input.charAt(pos) == ',') {
            pos += 1
          } else if (pos < len && input.charAt(pos) == '}') {
            pos += 1
            continue = false
          } else {
            throw new IllegalArgumentException(s"Expected ',' or '}' at position $pos")
          }
        }
        result.toMap
      }
    }

    private def parseArray(): List[Any] = {
      pos += 1 // consume '['
      val items = mutable.ListBuffer.empty[Any]
      skipWhitespace()
      if (pos < len && input.charAt(pos) == ']') {
        pos += 1
        items.toList
      } else {
        var continue = true
        while (continue) {
          items += parseValue()
          skipWhitespace()
          if (pos < len && input.charAt(pos) == ',') {
            pos += 1
          } else if (pos < len && input.charAt(pos) == ']') {
            pos += 1
            continue = false
          } else {
            throw new IllegalArgumentException(s"Expected ',' or ']' at position $pos")
          }
        }
        items.toList
      }
    }

    private def parseString(): String = {
      pos += 1 // consume opening '"'
      val sb = new StringBuilder(32)
      var closed = false
      while (pos < len && !closed) {
        val ch = input.charAt(pos)
        pos += 1
        if (ch == '"') {
          closed = true
        } else if (ch == '\\') {
          if (pos >= len) {
            throw new IllegalArgumentException("Unterminated escape sequence")
          }
          val escaped = input.charAt(pos)
          pos += 1
          escaped match {
            case '"' => sb.append('"')
            case '\\' => sb.append('\\')
            case '/' => sb.append('/')
            case 'n' => sb.append('\n')
            case 'r' => sb.append('\r')
            case 't' => sb.append('\t')
            case 'b' => sb.append('\b')
            case 'f' => sb.append('\f')
            case 'u' =>
              if (pos + 4 > len) {
                throw new IllegalArgumentException("Incomplete unicode escape")
              }
              val hex = input.substring(pos, pos + 4)
              sb.append(Integer.parseInt(hex, 16).toChar)
              pos += 4
            case other => sb.append(other)
          }
        } else {
          sb.append(ch)
        }
      }
      if (!closed) {
        throw new IllegalArgumentException("Unterminated JSON string")
      }
      sb.toString
    }

    private def parseNumber(): Number = {
      val start = pos
      if (pos < len && input.charAt(pos) == '-') {
        pos += 1
      }
      while (pos < len && input.charAt(pos) >= '0' && input.charAt(pos) <= '9') {
        pos += 1
      }
      var isFloat = false
      if (pos < len && input.charAt(pos) == '.') {
        isFloat = true
        pos += 1
        while (pos < len && input.charAt(pos) >= '0' && input.charAt(pos) <= '9') {
          pos += 1
        }
      }
      if (pos < len && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
        isFloat = true
        pos += 1
        if (pos < len && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
          pos += 1
        }
        while (pos < len && input.charAt(pos) >= '0' && input.charAt(pos) <= '9') {
          pos += 1
        }
      }
      val token = input.substring(start, pos)
      if (isFloat) java.lang.Double.valueOf(token) else java.lang.Long.valueOf(token)
    }

    private def expectLiteral(literal: String): Unit = {
      if (!input.startsWith(literal, pos)) {
        throw new IllegalArgumentException(s"Expected '$literal' at position $pos")
      }
      pos += literal.length
    }

    private def skipWhitespace(): Unit = {
      while (pos < len && Character.isWhitespace(input.charAt(pos))) {
        pos += 1
      }
    }
  }
}
