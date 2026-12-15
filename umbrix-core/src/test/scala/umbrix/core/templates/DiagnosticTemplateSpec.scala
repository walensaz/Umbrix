package umbrix.core.templates

import munit.FunSuite
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import umbrix.core.session.LogSession

class DiagnosticTemplateSpec extends FunSuite {

  test("DiagnosticTemplateJson round-trips templates with regexes, quotes, and thresholds") {
    val original = DiagnosticTemplate(
      id = "custom-db-triage",
      name = "DB \"Deadlock\" & Timeout Triage",
      description = "Checks for lock wait timeouts\nand deadlocks.",
      version = "2.1",
      author = "SRE Team",
      tags = List("database", "postgres", "lock"),
      rules = List(
        DiagnosticRule(
          id = "lock-timeout",
          name = "Lock Wait Timeout",
          description = "Detects lock wait timeouts",
          query = "ERROR:\\s+canceling statement due to lock timeout",
          isRegex = true,
          isQueryMode = false,
          matchCase = true,
          severity = DiagnosticSeverity.Critical,
          minMatchThreshold = 2L,
          remediationHint = "Check pg_stat_activity for blocking transactions.",
          runbookUrl = "https://wiki.example.com/runbooks/db-locks"
        )
      )
    )

    val json = DiagnosticTemplateJson.toJson(original)
    val parsed = DiagnosticTemplateJson.fromJson(json, source = "user")
    assert(parsed.isRight, s"Expected Right but got $parsed")
    val roundTripped = parsed.toOption.get
    assertEquals(roundTripped.id, original.id)
    assertEquals(roundTripped.name, original.name)
    assertEquals(roundTripped.description, original.description)
    assertEquals(roundTripped.version, original.version)
    assertEquals(roundTripped.author, original.author)
    assertEquals(roundTripped.tags, original.tags)
    assertEquals(roundTripped.rules.size, 1)
    assertEquals(roundTripped.rules.head, original.rules.head)
  }

  test("DiagnosticTemplateRepository loads user and shared team templates with correct precedence") {
    val tempUserDir = Files.createTempDirectory("umbrix-user-templates-")
    val tempTeamDir = Files.createTempDirectory("umbrix-team-templates-")
    try {
      DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(Some(tempUserDir))
      DiagnosticTemplateRepository.setSharedTeamDirectory(tempTeamDir.toString)

      val teamTemplate = DiagnosticTemplate(
        id = "team-kafka-triage",
        name = "Kafka Consumer Lag (Team)",
        description = "Shared team template",
        tags = List("kafka"),
        rules = List(DiagnosticRule(id = "r1", name = "Rebalance", query = "Revoking previously assigned partitions"))
      )
      DiagnosticTemplateRepository.exportTemplateToFile(teamTemplate, tempTeamDir.resolve("team-kafka-triage.json"))

      val loaded = DiagnosticTemplateRepository.listTemplates()
      assert(loaded.exists(_.id == "jvm-oom-gc-triage"))
      assert(loaded.exists(t => t.id == "team-kafka-triage" && t.name == "Kafka Consumer Lag (Team)"))

      // User template with same ID overrides team template
      val userOverride = teamTemplate.copy(name = "Kafka Consumer Lag (User Override)")
      DiagnosticTemplateRepository.saveUserTemplate(userOverride)
      val found = DiagnosticTemplateRepository.findTemplateById("team-kafka-triage")
      assertEquals(found.map(_.name), Some("Kafka Consumer Lag (User Override)"))

      // Delete user override restores team template
      assert(DiagnosticTemplateRepository.deleteUserTemplate("team-kafka-triage"))
      val restored = DiagnosticTemplateRepository.findTemplateById("team-kafka-triage")
      assertEquals(restored.map(_.name), Some("Kafka Consumer Lag (Team)"))
    } finally {
      DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(None)
      DiagnosticTemplateRepository.setSharedTeamDirectory("")
      deleteRecursively(tempUserDir.toFile)
      deleteRecursively(tempTeamDir.toFile)
    }
  }

  test("DiagnosticTemplateEngine flags matching rules and builds combined filter bitmap") {
    val sampleLog =
      """2026-09-22 10:00:00 INFO Starting payment-service
        |2026-09-22 10:00:01 ERROR java.lang.OutOfMemoryError: Java heap space
        |2026-09-22 10:00:02 WARN GC Pause: Allocation Failure took 1840ms
        |2026-09-22 10:00:03 INFO Request completed
        |""".stripMargin

    val tempFile = File.createTempFile("umbrix-template-engine-", ".log")
    tempFile.deleteOnExit()
    Files.writeString(tempFile.toPath, sampleLog, StandardCharsets.UTF_8)

    val session = LogSession.open(tempFile.toPath)
    try {
      val template = DiagnosticTemplateRepository.findTemplateById("jvm-oom-gc-triage").get
      val report = DiagnosticTemplateEngine.evaluate(session, template, maxSamplesPerRule = 3)

      assertEquals(report.totalRuleCount, 3)
      assertEquals(report.flaggedRuleCount, 2) // OOM + GC Allocation Failure flagged; deadlock clear
      assertEquals(report.totalFlaggedLines, 2L)
      assert(report.combinedFlaggedLines.contains(1L))
      assert(report.combinedFlaggedLines.contains(2L))

      val mcpText = report.formatForMcp()
      assert(mcpText.contains("FLAGGED [CRITICAL]"))
      assert(mcpText.contains("OutOfMemoryError"))
      assert(mcpText.contains("CLEAR"))
    } finally {
      session.close()
    }
  }

  private def deleteRecursively(file: File): Unit = {
    if (file.isDirectory) {
      val children = file.listFiles()
      if (children != null) {
        children.foreach(deleteRecursively)
      }
    }
    file.delete()
  }
}
