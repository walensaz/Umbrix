package umbrix.core.templates

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardOpenOption}
import org.slf4j.LoggerFactory
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/**
 * Manages shareable [DiagnosticTemplate] definitions across starter defaults seeded into
 * user storage (`~/.umbrix/templates/`) and an optional team-shared directory.
 */
object DiagnosticTemplateRepository {

  private val logger = LoggerFactory.getLogger(getClass)
  private val DefaultsSeededMarkerFile = ".defaults-seeded"

  @volatile private var customUserDirectoryOverride: Option[Path] = None
  @volatile private var sharedTeamDirectoryPath: Option[Path] = None

  /** Starter diagnostic templates seeded into user storage on first run. */
  val defaultTemplates: List[DiagnosticTemplate] = List(
    DiagnosticTemplate(
      id = "jvm-oom-gc-triage",
      name = "JVM OOM & GC Pressure Triage",
      description = "Detects OutOfMemoryError variants, GC allocation failures, Metaspace exhaustion, and thread starvation.",
      version = "1.0",
      author = "Umbrix",
      tags = List("jvm", "memory", "oom", "gc"),
      source = "user",
      rules = List(
        DiagnosticRule(
          id = "oom-error",
          name = "OutOfMemoryError",
          description = "Java heap, Metaspace, Direct buffer, or GC overhead OOM errors.",
          query = "OutOfMemoryError",
          severity = DiagnosticSeverity.Critical,
          remediationHint = "Capture an HPROF heap dump and open it in Umbrix JVM Plugin to inspect dominator tree and leak suspects."
        ),
        DiagnosticRule(
          id = "gc-overhead",
          name = "GC Pause / Allocation Stall",
          description = "Long GC pauses, Full GC storms, or allocation failures.",
          query = "(Full GC|Allocation Failure|GC overhead limit exceeded|Evacuation Failure)",
          isRegex = true,
          severity = DiagnosticSeverity.High,
          remediationHint = "Review heap sizing (-Xmx), allocation rate, and recent deployments introducing large object retention."
        ),
        DiagnosticRule(
          id = "deadlock-or-starvation",
          name = "Thread Deadlock / StackOverflow",
          description = "StackOverflowError or detected JVM thread deadlocks.",
          query = "(StackOverflowError|Found one Java-level deadlock|unable to create native thread)",
          isRegex = true,
          severity = DiagnosticSeverity.Critical,
          remediationHint = "Inspect thread dumps around this timestamp for lock cycles or unbounded recursion."
        )
      )
    ),
    DiagnosticTemplate(
      id = "network-timeout-pool-triage",
      name = "Network Timeouts & Connection Pool Triage",
      description = "Flags socket timeouts, connection refusals, DNS failures, and DB/HTTP connection pool exhaustion.",
      version = "1.0",
      author = "Umbrix",
      tags = List("network", "timeout", "database", "pool"),
      source = "user",
      rules = List(
        DiagnosticRule(
          id = "socket-timeout",
          name = "Socket / Read Timeout",
          description = "Downstream RPC, HTTP, or database read/connect timeouts.",
          query = "(SocketTimeoutException|Read timed out|ConnectTimeoutException|Connection timed out)",
          isRegex = true,
          severity = DiagnosticSeverity.High,
          remediationHint = "Correlate with downstream latency spikes and check timeout budgets / retry amplification."
        ),
        DiagnosticRule(
          id = "conn-refused-reset",
          name = "Connection Refused / Reset",
          description = "Broken pipes, connection resets, or refused downstream sockets.",
          query = "(Connection refused|Connection reset|Broken pipe|NoRouteToHostException)",
          isRegex = true,
          severity = DiagnosticSeverity.High,
          remediationHint = "Verify target service health, load balancer health checks, and firewall/TLS handshake status."
        ),
        DiagnosticRule(
          id = "pool-exhausted",
          name = "Connection Pool Exhaustion",
          description = "HikariCP, Apache DBCP, or HTTP pool saturation.",
          query = "(Connection is not available|pool exhausted|Timeout waiting for connection|HikariPool)",
          isRegex = true,
          severity = DiagnosticSeverity.Critical,
          remediationHint = "Check for slow queries, unclosed connections/transactions, or undersized pool limits."
        )
      )
    ),
    DiagnosticTemplate(
      id = "http-5xx-auth-triage",
      name = "HTTP 5xx, Rate Limiting & Auth Triage",
      description = "Identifies server-side 5xx responses, 429 throttling, and authentication/authorization failures.",
      version = "1.0",
      author = "Umbrix",
      tags = List("http", "api", "5xx", "auth"),
      source = "user",
      rules = List(
        DiagnosticRule(
          id = "http-5xx",
          name = "HTTP 5xx Server Errors",
          description = "500, 502, 503, or 504 server error responses.",
          query = "\\b(500|502|503|504)\\b.*(Internal Server Error|Bad Gateway|Service Unavailable|Gateway Timeout|HTTP|status)",
          isRegex = true,
          severity = DiagnosticSeverity.High,
          remediationHint = "Inspect upstream gateway timeouts and backend exception stack traces near these timestamps."
        ),
        DiagnosticRule(
          id = "http-429",
          name = "Rate Limiting (429)",
          description = "Too Many Requests / throttling responses.",
          query = "(429|Too Many Requests|RateLimitExceeded|throttl)",
          isRegex = true,
          severity = DiagnosticSeverity.Medium,
          remediationHint = "Check client retry backoff behavior and quota/rate-limit configurations."
        ),
        DiagnosticRule(
          id = "auth-failures",
          name = "Auth / Token Failures (401/403)",
          description = "Expired tokens, invalid credentials, or permission denials.",
          query = "(Unauthorized|AccessDeniedException|InvalidToken|ExpiredJwtException|401|403 Forbidden)",
          isRegex = true,
          severity = DiagnosticSeverity.Medium,
          remediationHint = "Verify identity provider health, signing key rotation, and service account permissions."
        )
      )
    )
  )

  /** Compatibility alias for [defaultTemplates]. */
  val builtInTemplates: List[DiagnosticTemplate] = defaultTemplates

  def userTemplatesDirectory: Path = {
    customUserDirectoryOverride.getOrElse {
      val userHome = System.getProperty("user.home", ".")
      Paths.get(userHome, ".umbrix", "templates")
    }
  }

  /** Test hook to isolate user template storage in temporary directories. */
  def setUserTemplatesDirectoryForTest(directory: Option[Path]): Unit = {
    customUserDirectoryOverride = directory
  }

  def sharedTeamDirectory: Option[Path] = sharedTeamDirectoryPath

  def setSharedTeamDirectory(rawPath: String): Unit = {
    if (rawPath == null || rawPath.trim.isEmpty) {
      sharedTeamDirectoryPath = None
    } else {
      sharedTeamDirectoryPath = Some(Paths.get(rawPath.trim))
    }
  }

  /**
   * Ensures starter diagnostic templates are seeded once into [userTemplatesDirectory]
   * when the `.defaults-seeded` marker file does not exist.
   *
   * Preserves any existing `<id>.json` files already created by the user.
   */
  def ensureDefaultsSeeded(): Unit = {
    this.synchronized {
      val dir = userTemplatesDirectory
      val markerPath = dir.resolve(DefaultsSeededMarkerFile)
      if (!Files.exists(markerPath)) {
        try {
          if (!Files.exists(dir)) {
            Files.createDirectories(dir)
          }
          defaultTemplates.foreach { template =>
            val targetPath = resolveUserTemplatePath(dir, template.id)
            if (!Files.exists(targetPath)) {
              writeTemplateFile(targetPath, template.copy(source = "user"))
            }
          }
          writeMarkerFile(markerPath)
        } catch {
          case err: Throwable =>
            logger.warn("Failed to seed default diagnostic templates into {}: {}", dir, err.getMessage)
        }
      }
    }
  }

  /**
   * Restores starter diagnostic templates into [userTemplatesDirectory] and updates the marker file.
   * By default, preserves existing customized files (`overwriteExisting = false`) and returns the
   * count of templates written.
   */
  def restoreDefaultTemplates(overwriteExisting: Boolean = false): Int = {
    this.synchronized {
      val dir = userTemplatesDirectory
      try {
        if (!Files.exists(dir)) {
          Files.createDirectories(dir)
        }
        val restoredCount = defaultTemplates.foldLeft(0) { (count, template) =>
          val targetPath = resolveUserTemplatePath(dir, template.id)
          if (overwriteExisting || !Files.exists(targetPath)) {
            writeTemplateFile(targetPath, template.copy(source = "user"))
            count + 1
          } else {
            count
          }
        }
        writeMarkerFile(dir.resolve(DefaultsSeededMarkerFile))
        restoredCount
      } catch {
        case err: Throwable =>
          logger.warn("Failed to restore default diagnostic templates into {}: {}", dir, err.getMessage)
          0
      }
    }
  }

  /** Java/Kotlin-friendly overload that restores missing starter templates without overwriting existing ones. */
  def restoreDefaultTemplatesJava(): Int = {
    restoreDefaultTemplates(overwriteExisting = false)
  }

  /**
   * Lists all available templates in precedence order:
   * shared team directory -> user directory (highest priority by ID).
   */
  def listTemplates(): List[DiagnosticTemplate] = {
    ensureDefaultsSeeded()
    val byId = mutable.LinkedHashMap.empty[String, DiagnosticTemplate]
    sharedTeamDirectoryPath.foreach { dir =>
      loadTemplatesFromDirectory(dir, sourceLabel = s"shared:${dir.toString}").foreach(t => byId.put(t.id, t))
    }
    loadTemplatesFromDirectory(userTemplatesDirectory, sourceLabel = "user").foreach(t => byId.put(t.id, t))
    byId.values.toList
  }

  def listTemplatesJava(): java.util.List[DiagnosticTemplate] = {
    listTemplates().asJava
  }

  def findTemplateById(id: String): Option[DiagnosticTemplate] = {
    if (id == null || id.trim.isEmpty) {
      None
    } else {
      val target = id.trim
      listTemplates().find(t => t.id.equalsIgnoreCase(target) || t.name.equalsIgnoreCase(target))
    }
  }

  /**
   * Persists a template as a portable `.json` file inside the user templates directory.
   */
  def saveUserTemplate(template: DiagnosticTemplate): Path = {
    val dir = userTemplatesDirectory
    if (!Files.exists(dir)) {
      Files.createDirectories(dir)
    }
    val targetPath = resolveUserTemplatePath(dir, template.id)
    writeTemplateFile(targetPath, template.copy(source = "user"))
    targetPath
  }

  /** Deletes a user template by ID from the user templates directory. */
  def deleteUserTemplate(id: String): Boolean = {
    if (id == null || id.trim.isEmpty) {
      false
    } else {
      ensureDefaultsSeeded()
      val targetPath = resolveUserTemplatePath(userTemplatesDirectory, id)
      if (Files.exists(targetPath) && Files.isRegularFile(targetPath)) {
        Files.deleteIfExists(targetPath)
      } else {
        false
      }
    }
  }

  /** Imports a template from an external JSON file and saves it to the user templates directory. */
  def importTemplateFromFile(sourceFile: Path): Either[String, DiagnosticTemplate] = {
    try {
      val rawJson = Files.readString(sourceFile, StandardCharsets.UTF_8)
      importTemplateFromJson(rawJson, overwrite = true)
    } catch {
      case err: Throwable =>
        Left(s"Failed to import template from ${sourceFile.toString}: ${err.getMessage}")
    }
  }

  /**
   * Parses, validates (including RE2 regex safety), and persists a template from raw JSON text
   * into the user templates directory. Shared by UI Paste-JSON and MCP `save_issue_template`.
   */
  def importTemplateFromJson(rawJson: String, overwrite: Boolean = true): Either[String, DiagnosticTemplate] = {
    for {
      parsed <- DiagnosticTemplateJson.fromJson(rawJson, source = "user")
      validated <- DiagnosticTemplateJson.validateTemplate(parsed)
      saved <- {
        if (!overwrite) {
          ensureDefaultsSeeded()
        }
        val targetPath = resolveUserTemplatePath(userTemplatesDirectory, validated.id)
        if (!overwrite && Files.exists(targetPath)) {
          Left(s"Template '${validated.id}' already exists in user templates. Pass overwrite=true to replace it.")
        } else {
          saveUserTemplate(validated)
          Right(validated)
        }
      }
    } yield saved
  }

  /** Exports a template to a standalone JSON file for team sharing. */
  def exportTemplateToFile(template: DiagnosticTemplate, destinationFile: Path): Either[String, Path] = {
    try {
      val parent = destinationFile.getParent
      if (parent != null && !Files.exists(parent)) {
        Files.createDirectories(parent)
      }
      Files.writeString(
        destinationFile,
        DiagnosticTemplateJson.toJson(template),
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING
      )
      Right(destinationFile)
    } catch {
      case err: Throwable =>
        Left(s"Failed to export template to ${destinationFile.toString}: ${err.getMessage}")
    }
  }

  private def loadTemplatesFromDirectory(dir: Path, sourceLabel: String): List[DiagnosticTemplate] = {
    if (!Files.exists(dir) || !Files.isDirectory(dir)) {
      Nil
    } else {
      val stream = Files.list(dir)
      try {
        val jsonFiles = stream.iterator().asScala
          .filter(p => Files.isRegularFile(p) && p.getFileName.toString.toLowerCase.endsWith(".json"))
          .toList
          .sortBy(_.getFileName.toString.toLowerCase)

        jsonFiles.flatMap { path =>
          try {
            val content = Files.readString(path, StandardCharsets.UTF_8)
            DiagnosticTemplateJson.fromJson(content, source = sourceLabel) match {
              case Right(template) => Some(template)
              case Left(errorMsg) =>
                logger.warn("Skipping invalid diagnostic template {}: {}", path, errorMsg)
                None
            }
          } catch {
            case err: Throwable =>
              logger.warn("Failed reading diagnostic template {}: {}", path, err.getMessage)
              None
          }
        }
      } finally {
        stream.close()
      }
    }
  }

  private def resolveUserTemplatePath(dir: Path, templateId: String): Path = {
    dir.resolve(sanitizeFileName(templateId) + ".json")
  }

  private def writeTemplateFile(targetPath: Path, template: DiagnosticTemplate): Unit = {
    val json = DiagnosticTemplateJson.toJson(template)
    Files.writeString(
      targetPath,
      json,
      StandardCharsets.UTF_8,
      StandardOpenOption.CREATE,
      StandardOpenOption.TRUNCATE_EXISTING
    )
  }

  private def writeMarkerFile(markerPath: Path): Unit = {
    Files.writeString(
      markerPath,
      "seeded\n",
      StandardCharsets.UTF_8,
      StandardOpenOption.CREATE,
      StandardOpenOption.TRUNCATE_EXISTING
    )
  }

  private def sanitizeFileName(rawId: String): String = {
    val cleaned = rawId.trim.replaceAll("[^a-zA-Z0-9._-]", "_")
    if (cleaned.isEmpty) "template" else cleaned
  }
}
