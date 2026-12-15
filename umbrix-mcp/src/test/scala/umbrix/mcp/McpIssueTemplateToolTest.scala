package umbrix.mcp

import munit.FunSuite
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import umbrix.core.session.LogSession
import umbrix.mcp.tools.ForensicToolRegistry

class McpIssueTemplateToolTest extends FunSuite {

  test("list_issue_templates and get_issue_template work even without an active log session") {
    val registry = new ForensicToolRegistry(() => None)

    val listRes = registry.executeTool("list_issue_templates", Map("tag" -> "jvm"))
    assert(!listRes.isError)
    val listText = listRes.content.get.head.text
    assert(listText.contains("jvm-oom-gc-triage"))

    val getRes = registry.executeTool("get_issue_template", Map("template_id" -> "jvm-oom-gc-triage"))
    assert(!getRes.isError)
    val jsonText = getRes.content.get.head.text
    assert(jsonText.contains("OutOfMemoryError"))
  }

  test("run_issue_template executes triage checks against the active LogSession") {
    val logText =
      """2026-09-22 10:00:00 INFO Service booted
        |2026-09-22 10:00:01 ERROR java.net.SocketTimeoutException: Read timed out
        |2026-09-22 10:00:02 ERROR HikariPool-1 - Connection is not available, request timed out
        |""".stripMargin

    val tempFile = File.createTempFile("umbrix-mcp-template-", ".log")
    tempFile.deleteOnExit()
    Files.writeString(tempFile.toPath, logText, StandardCharsets.UTF_8)

    val session = LogSession.open(tempFile.toPath)
    try {
      val registry = new ForensicToolRegistry(() => Some(session))
      val runRes = registry.executeTool(
        "run_issue_template",
        Map("template_id" -> "network-timeout-pool-triage", "max_samples" -> "3")
      )
      assert(!runRes.isError, s"Unexpected MCP error: ${runRes.content}")
      val reportText = runRes.content.get.head.text
      assert(reportText.contains("Diagnostic Triage Report"))
      assert(reportText.contains("Socket / Read Timeout"))
      assert(reportText.contains("Connection Pool Exhaustion"))
      assert(reportText.contains("L2:"))
      assert(reportText.contains("L3:"))
    } finally {
      session.close()
    }
  }
}
