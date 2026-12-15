package umbrix.core.version

import munit.FunSuite

class UpdateCheckerSpec extends FunSuite {

  test("AppVersion resolves build-generated version string") {
    val version = AppVersion.current
    assert(version.nonEmpty, s"Expected non-empty version, got '$version'")
    assert(SemVer.parse(version).isDefined, s"Expected valid SemVer, got '$version'")
  }

  test("SemVer parses standard, v-prefixed, and prerelease versions") {
    assertEquals(SemVer.parse("1.0.1"), Some(SemVer(1, 0, 1)))
    assertEquals(SemVer.parse("v1.2.3"), Some(SemVer(1, 2, 3)))
    assertEquals(SemVer.parse("V2.0"), Some(SemVer(2, 0, 0)))
    assertEquals(SemVer.parse("v1.3.0-rc.1"), Some(SemVer(1, 3, 0, "rc.1")))
    assertEquals(SemVer.parse("1.2.3+build.42"), Some(SemVer(1, 2, 3)))
    assertEquals(SemVer.parse("invalid"), None)
    assertEquals(SemVer.parse(""), None)
  }

  test("SemVer detects strictly newer stable releases and ignores prereleases") {
    assert(SemVer.isNewerStableRelease("v1.1.0", "1.0.1"))
    assert(SemVer.isNewerStableRelease("1.0.2", "1.0.1"))
    assert(SemVer.isNewerStableRelease("v2.0.0", "1.9.9"))
    assert(!SemVer.isNewerStableRelease("v1.0.1", "1.0.1"))
    assert(!SemVer.isNewerStableRelease("v1.0.0", "1.0.1"))
    assert(!SemVer.isNewerStableRelease("v1.2.0-rc.1", "1.0.1"))
  }

  test("UpdateChecker parses GitHub latest release JSON with changelog highlights") {
    val sampleJson =
      """{
        |  "tag_name": "v1.1.0",
        |  "name": "Umbrix Workstation v1.1.0",
        |  "html_url": "https://github.com/walensaz/Umbrix/releases/tag/v1.1.0",
        |  "draft": false,
        |  "prerelease": false,
        |  "published_at": "2026-12-15T18:00:00Z",
        |  "body": "## What's Changed\r\n- **Shareable Templates**: Import/export JSON triage rules\r\n- Added `MCP` issue template tools\r\n- Reduced memory overhead\r\n\r\n**Full Changelog**: https://github.com/walensaz/Umbrix/compare/v1.0.1...v1.1.0"
        |}""".stripMargin

    val result = UpdateChecker.checkForUpdatesWithTransport(
      currentVersion = "1.0.1",
      previousEtag = "",
      fetcher = _ => Right(HttpFetchResponse(200, sampleJson, "W/\"abc123\""))
    )

    result match {
      case UpdateCheckResult.UpdateAvailable(info) =>
        assertEquals(info.currentVersion, "1.0.1")
        assertEquals(info.latestVersion, "1.1.0")
        assertEquals(info.releaseName, "Umbrix Workstation v1.1.0")
        assertEquals(info.releaseUrl, "https://github.com/walensaz/Umbrix/releases/tag/v1.1.0")
        assertEquals(info.publishedDate, "2026-12-15")
        assertEquals(info.etag, "W/\"abc123\"")
        assertEquals(
          info.changelogLines,
          List(
            "Shareable Templates: Import/export JSON triage rules",
            "Added MCP issue template tools",
            "Reduced memory overhead"
          )
        )
      case other =>
        fail(s"Expected UpdateAvailable, got $other")
    }
  }

  test("UpdateChecker treats 304 Not Modified and equal version as UpToDate") {
    val notModified = UpdateChecker.checkForUpdatesWithTransport(
      currentVersion = "1.0.1",
      previousEtag = "W/\"etag-1\"",
      fetcher = sentEtag => {
        assertEquals(sentEtag, "W/\"etag-1\"")
        Right(HttpFetchResponse(304, "", ""))
      }
    )
    assertEquals(notModified, UpdateCheckResult.UpToDate("1.0.1", "W/\"etag-1\""))

    val sameVersion = UpdateChecker.checkForUpdatesWithTransport(
      currentVersion = "1.0.1",
      previousEtag = "",
      fetcher = _ => Right(HttpFetchResponse(200, """{"tag_name":"v1.0.1","draft":false,"prerelease":false}""", "e2"))
    )
    assertEquals(sameVersion, UpdateCheckResult.UpToDate("1.0.1", "e2"))
  }

  test("UpdateChecker ignores draft or prerelease payloads and degrades gracefully offline") {
    val prereleaseResult = UpdateChecker.checkForUpdatesWithTransport(
      currentVersion = "1.0.1",
      previousEtag = "",
      fetcher = _ => Right(HttpFetchResponse(200, """{"tag_name":"v1.2.0","draft":false,"prerelease":true}""", ""))
    )
    assertEquals(prereleaseResult, UpdateCheckResult.UpToDate("1.0.1", ""))

    val offlineResult = UpdateChecker.checkForUpdatesWithTransport(
      currentVersion = "1.0.1",
      previousEtag = "",
      fetcher = _ => Left("Unable to reach GitHub Releases (timeout)")
    )
    assert(offlineResult.isInstanceOf[UpdateCheckResult.Unavailable])
  }

  test("shouldRunAutomaticCheck honors disabled flag and 24-hour throttle") {
    val dayMs = UpdateChecker.DefaultCheckIntervalMs
    assert(!UpdateChecker.shouldRunAutomaticCheck(isEnabled = false, lastCheckEpochMs = 0L, nowEpochMs = 1_000_000L))
    assert(UpdateChecker.shouldRunAutomaticCheck(isEnabled = true, lastCheckEpochMs = 0L, nowEpochMs = 1_000_000L))
    assert(!UpdateChecker.shouldRunAutomaticCheck(isEnabled = true, lastCheckEpochMs = 10_000L, nowEpochMs = 10_000L + dayMs - 1L))
    assert(UpdateChecker.shouldRunAutomaticCheck(isEnabled = true, lastCheckEpochMs = 10_000L, nowEpochMs = 10_000L + dayMs))
  }
}
