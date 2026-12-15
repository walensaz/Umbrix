package umbrix.core.version

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.Duration
import scala.annotation.tailrec
import scala.collection.mutable.ListBuffer
import scala.jdk.CollectionConverters.*

/**
 * Structured metadata for a newer Umbrix release discovered on GitHub Releases.
 */
final case class UpdateReleaseInfo(
    currentVersion: String,
    latestVersion: String,
    releaseName: String,
    releaseUrl: String,
    publishedDate: String,
    changelogLines: List[String],
    etag: String
) {
  def changelogLinesJava(): java.util.List[String] = changelogLines.asJava
}

/**
 * Outcome of checking GitHub Releases for a newer Umbrix Workstation version.
 */
sealed trait UpdateCheckResult

object UpdateCheckResult {
  final case class UpdateAvailable(info: UpdateReleaseInfo) extends UpdateCheckResult
  final case class UpToDate(currentVersion: String, etag: String) extends UpdateCheckResult
  final case class Unavailable(reason: String) extends UpdateCheckResult
}

/**
 * Minimal HTTP response wrapper enabling deterministic offline unit tests.
 */
final case class HttpFetchResponse(
    statusCode: Int,
    body: String,
    etag: String = ""
)

/**
 * Lightweight, zero-dependency GitHub Releases version checker using JDK 25 `java.net.http.HttpClient`.
 *
 * Designed to fail silently and quickly (3s connect / 5s request timeout) on offline or air-gapped
 * machines without ever throwing uncaught exceptions or impacting workstation startup latency.
 */
object UpdateChecker {

  /** Automatic background startup checks run at most once every 24 hours. */
  val DefaultCheckIntervalMs: Long = 24L * 60L * 60L * 1000L

  private val ConnectTimeoutSeconds: Long = 3L
  private val RequestTimeoutSeconds: Long = 5L
  private val MaxChangelogLines: Int = 8
  private val MaxChangelogLineLength: Int = 140

  /**
   * Returns true when an automatic startup check is allowed to run.
   */
  def shouldRunAutomaticCheck(
      isEnabled: Boolean,
      lastCheckEpochMs: Long,
      nowEpochMs: Long
  ): Boolean = {
    if (!isEnabled) {
      false
    } else if (lastCheckEpochMs <= 0L) {
      true
    } else {
      val elapsed = nowEpochMs - lastCheckEpochMs
      elapsed >= DefaultCheckIntervalMs || elapsed < 0L
    }
  }

  /**
   * Performs a live check against GitHub's latest release API.
   * Safe to invoke from a background I/O thread; all network errors return [UpdateCheckResult.Unavailable].
   */
  def checkForUpdates(
      currentVersion: String = AppVersion.current,
      previousEtag: String = "",
      apiUrl: String = AppVersion.LatestReleaseApiUrl
  ): UpdateCheckResult = {
    checkForUpdatesWithTransport(
      currentVersion = currentVersion,
      previousEtag = previousEtag,
      fetcher = (etag) => fetchViaJdkHttpClient(apiUrl, currentVersion, etag)
    )
  }

  /**
   * Executes update evaluation using an injectable HTTP transport (used by offline unit tests).
   */
  def checkForUpdatesWithTransport(
      currentVersion: String,
      previousEtag: String,
      fetcher: String => Either[String, HttpFetchResponse]
  ): UpdateCheckResult = {
    fetcher(previousEtag) match {
      case Left(errorMessage) =>
        UpdateCheckResult.Unavailable(errorMessage)

      case Right(response) =>
        response.statusCode match {
          case 304 =>
            val effectiveEtag = if (response.etag.nonEmpty) response.etag else previousEtag
            UpdateCheckResult.UpToDate(currentVersion, effectiveEtag)

          case 200 =>
            parseReleasePayload(response.body, currentVersion, response.etag)

          case 403 =>
            UpdateCheckResult.Unavailable("GitHub API rate limit reached. Try again later.")

          case 404 =>
            UpdateCheckResult.UpToDate(currentVersion, response.etag)

          case otherCode =>
            UpdateCheckResult.Unavailable(s"Release server returned HTTP $otherCode")
        }
    }
  }

  private def parseReleasePayload(
      jsonBody: String,
      currentVersion: String,
      responseEtag: String
  ): UpdateCheckResult = {
    val isDraft = extractJsonBoolean(jsonBody, "draft").getOrElse(false)
    val isPreRelease = extractJsonBoolean(jsonBody, "prerelease").getOrElse(false)
    val tagName = extractJsonString(jsonBody, "tag_name").map(_.trim).getOrElse("")

    if (tagName.isEmpty) {
      UpdateCheckResult.Unavailable("Release metadata did not include a version tag.")
    } else if (isDraft || isPreRelease) {
      UpdateCheckResult.UpToDate(currentVersion, responseEtag)
    } else if (SemVer.isNewerStableRelease(tagName, currentVersion)) {
      val parsedLatest = SemVer.parse(tagName).map(_.formatted).getOrElse(tagName.stripPrefix("v"))
      val releaseName = extractJsonString(jsonBody, "name").map(_.trim).filter(_.nonEmpty).getOrElse(s"Umbrix v$parsedLatest")
      val releaseUrl = extractJsonString(jsonBody, "html_url").map(_.trim).filter(_.startsWith("https://")).getOrElse(AppVersion.ReleasesPageUrl)
      val publishedRaw = extractJsonString(jsonBody, "published_at").map(_.trim).getOrElse("")
      val publishedDate = if (publishedRaw.length >= 10) publishedRaw.substring(0, 10) else publishedRaw
      val rawNotes = extractJsonString(jsonBody, "body").getOrElse("")
      val changelog = extractChangelogLines(rawNotes, MaxChangelogLines)

      UpdateCheckResult.UpdateAvailable(
        UpdateReleaseInfo(
          currentVersion = currentVersion,
          latestVersion = parsedLatest,
          releaseName = releaseName,
          releaseUrl = releaseUrl,
          publishedDate = publishedDate,
          changelogLines = changelog,
          etag = responseEtag
        )
      )
    } else {
      UpdateCheckResult.UpToDate(currentVersion, responseEtag)
    }
  }

  private def fetchViaJdkHttpClient(
      apiUrl: String,
      currentVersion: String,
      previousEtag: String
  ): Either[String, HttpFetchResponse] = {
    try {
      val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(ConnectTimeoutSeconds))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

      val requestBuilder = HttpRequest.newBuilder()
        .uri(URI.create(apiUrl))
        .timeout(Duration.ofSeconds(RequestTimeoutSeconds))
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", s"Umbrix-Workstation/$currentVersion")
        .GET()

      if (previousEtag != null && previousEtag.trim.nonEmpty) {
        requestBuilder.header("If-None-Match", previousEtag.trim)
      }

      val response = client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString())
      val etagHeader = response.headers().firstValue("ETag").orElse("")
      Right(HttpFetchResponse(response.statusCode(), Option(response.body()).getOrElse(""), etagHeader))
    } catch {
      case err: Throwable =>
        val detail = Option(err.getMessage).filter(_.nonEmpty).getOrElse(err.getClass.getSimpleName)
        Left(s"Unable to reach GitHub Releases ($detail)")
    }
  }

  /**
   * Converts raw GitHub Release markdown notes into a clean, compact list of highlights for the modal.
   */
  def extractChangelogLines(rawMarkdownBody: String, maxLines: Int = MaxChangelogLines): List[String] = {
    if (rawMarkdownBody == null || rawMarkdownBody.trim.isEmpty) {
      Nil
    } else {
      val result = ListBuffer.empty[String]
      val lines = rawMarkdownBody.linesIterator
      while (lines.hasNext && result.size < maxLines) {
        val cleaned = cleanMarkdownLine(lines.next())
        if (cleaned.nonEmpty && !isBoilerplateLine(cleaned)) {
          val clamped =
            if (cleaned.length > MaxChangelogLineLength) cleaned.substring(0, MaxChangelogLineLength - 1).trim + "…"
            else cleaned
          result += clamped
        }
      }
      result.toList
    }
  }

  private def cleanMarkdownLine(rawLine: String): String = {
    val trimmed = rawLine.trim
    if (trimmed.isEmpty || trimmed.startsWith("#") || trimmed.startsWith("---") || trimmed.startsWith("```")) {
      ""
    } else {
      val withoutBullet =
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
          trimmed.substring(2).trim
        } else {
          trimmed
        }
      withoutBullet
        .replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .trim
    }
  }

  private def isBoilerplateLine(line: String): Boolean = {
    val lower = line.toLowerCase
    lower.startsWith("full changelog:") || lower.startsWith("what's changed")
  }

  /**
   * Linear-time, zero-regex JSON string extractor for top-level GitHub Release fields.
   */
  private[version] def extractJsonString(json: String, fieldName: String): Option[String] = {
    locateJsonFieldValueStart(json, fieldName).flatMap { valueStart =>
      if (valueStart < json.length && json.charAt(valueStart) == '"') {
        readJsonStringLiteral(json, valueStart + 1)
      } else {
        None
      }
    }
  }

  private[version] def extractJsonBoolean(json: String, fieldName: String): Option[Boolean] = {
    locateJsonFieldValueStart(json, fieldName).flatMap { valueStart =>
      if (json.startsWith("true", valueStart)) {
        Some(true)
      } else if (json.startsWith("false", valueStart)) {
        Some(false)
      } else {
        None
      }
    }
  }

  private def locateJsonFieldValueStart(json: String, fieldName: String): Option[Int] = {
    val targetKey = "\"" + fieldName + "\""
    val len = json.length

    @tailrec
    def scan(pos: Int, depth: Int, inString: Boolean): Option[Int] = {
      if (pos >= len) {
        None
      } else {
        val ch = json.charAt(pos)
        if (inString) {
          if (ch == '\\') {
            scan(pos + 2, depth, inString = true)
          } else if (ch == '"') {
            scan(pos + 1, depth, inString = false)
          } else {
            scan(pos + 1, depth, inString = true)
          }
        } else {
          ch match {
            case '{' | '[' =>
              scan(pos + 1, depth + 1, inString = false)
            case '}' | ']' =>
              scan(pos + 1, (depth - 1).max(0), inString = false)
            case '"' =>
              if (depth == 1 && json.startsWith(targetKey, pos)) {
                val afterKey = skipWhitespace(json, pos + targetKey.length)
                if (afterKey < len && json.charAt(afterKey) == ':') {
                  Some(skipWhitespace(json, afterKey + 1))
                } else {
                  scan(pos + targetKey.length, depth, inString = false)
                }
              } else {
                scan(pos + 1, depth, inString = true)
              }
            case _ =>
              scan(pos + 1, depth, inString = false)
          }
        }
      }
    }

    scan(0, 0, inString = false)
  }

  @tailrec
  private def skipWhitespace(text: String, index: Int): Int = {
    if (index < text.length && Character.isWhitespace(text.charAt(index))) {
      skipWhitespace(text, index + 1)
    } else {
      index
    }
  }

  private def readJsonStringLiteral(json: String, startIndex: Int): Option[String] = {
    val sb = new java.lang.StringBuilder(64)
    val len = json.length

    @tailrec
    def loop(index: Int): Option[String] = {
      if (index >= len) {
        None
      } else {
        val ch = json.charAt(index)
        if (ch == '"') {
          Some(sb.toString)
        } else if (ch == '\\' && index + 1 < len) {
          val escaped = json.charAt(index + 1)
          escaped match {
            case '"'  => sb.append('"'); loop(index + 2)
            case '\\' => sb.append('\\'); loop(index + 2)
            case '/'  => sb.append('/'); loop(index + 2)
            case 'n'  => sb.append('\n'); loop(index + 2)
            case 'r'  => sb.append('\r'); loop(index + 2)
            case 't'  => sb.append('\t'); loop(index + 2)
            case 'u' if index + 5 < len =>
              val hex = json.substring(index + 2, index + 6)
              scala.util.Try(Integer.parseInt(hex, 16).toChar).foreach(sb.append)
              loop(index + 6)
            case other =>
              sb.append(other)
              loop(index + 2)
          }
        } else {
          sb.append(ch)
          loop(index + 1)
        }
      }
    }

    loop(startIndex)
  }
}
