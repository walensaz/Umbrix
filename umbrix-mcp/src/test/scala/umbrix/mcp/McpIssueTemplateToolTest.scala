package umbrix.mcp

import munit.FunSuite
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import umbrix.core.session.LogSession
import umbrix.mcp.tools.ForensicToolRegistry

class McpIssueTemplateToolTest extends FunSuite {

  test("list_issue_templates and get_issue_template work even without an active log session") {
    val tempUserDir = Files.createTempDirectory("umbrix-mcp-list-tpl-")
    umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(Some(tempUserDir))
    try {
      val registry = new ForensicToolRegistry(() => None)

      val listRes = registry.executeTool("list_issue_templates", Map("tag" -> "jvm"))
      assert(!listRes.isError)
      val listText = listRes.content.get.head.text
      assert(listText.contains("jvm-oom-gc-triage"))

      val getRes = registry.executeTool("get_issue_template", Map("template_id" -> "jvm-oom-gc-triage"))
      assert(!getRes.isError)
      val jsonText = getRes.content.get.head.text
      assert(jsonText.contains("OutOfMemoryError"))
    } finally {
      umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(None)
      deleteDirectory(tempUserDir.toFile)
    }
  }

  test("run_issue_template executes triage checks against the active LogSession") {
    val tempUserDir = Files.createTempDirectory("umbrix-mcp-run-tpl-")
    umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(Some(tempUserDir))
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
      umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(None)
      deleteDirectory(tempUserDir.toFile)
    }
  }

  test("get_issue_template_schema, save_issue_template, and delete_issue_template support AI template authoring") {
    val tempUserDir = Files.createTempDirectory("umbrix-mcp-user-tpl-")
    umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(Some(tempUserDir))
    try {
      val registry = new ForensicToolRegistry(() => None)

      val schemaRes = registry.executeTool("get_issue_template_schema", Map.empty)
      assert(!schemaRes.isError)
      val schemaText = schemaRes.content.get.head.text
      assert(schemaText.contains("process_filter"))
      assert(schemaText.contains("aggregate"))
      assert(schemaText.contains("execution"))

      // Reject invalid RE2 regex (lookahead is forbidden in RE2)
      val invalidJson =
        """{
          |  "id": "bad-regex-tpl",
          |  "name": "Bad Regex",
          |  "rules": [{ "id": "r1", "name": "Lookahead", "query": "(?=foo)bar", "isRegex": true }]
          |}""".stripMargin
      val badRes = registry.executeTool("save_issue_template", Map("template_json" -> invalidJson))
      assert(badRes.isError)

      // Save valid template
      val validJson =
        """{
          |  "id": "ai-created-order-check",
          |  "name": "AI Order Latency Check",
          |  "tags": ["orders", "ai"],
          |  "rules": [
          |    {
          |      "id": "r1",
          |      "name": "Slow Order",
          |      "ruleType": "process_filter",
          |      "query": "order=",
          |      "extractPattern": "latency=(\\d+)",
          |      "valueGroup": 1,
          |      "postFilterMetric": "value",
          |      "postFilterOp": ">",
          |      "postFilterValue": "500"
          |    }
          |  ]
          |}""".stripMargin
      val saveRes = registry.executeTool("save_issue_template", Map("template_json" -> validJson))
      assert(!saveRes.isError, s"Expected save to succeed: ${saveRes.content}")

      val getRes = registry.executeTool("get_issue_template", Map("template_id" -> "ai-created-order-check"))
      assert(!getRes.isError)
      assert(getRes.content.get.head.text.contains("process_filter"))

      val delRes = registry.executeTool("delete_issue_template", Map("template_id" -> "ai-created-order-check"))
      assert(!delRes.isError)
      assert(registry.executeTool("get_issue_template", Map("template_id" -> "ai-created-order-check")).isError)

      val delStarterRes = registry.executeTool("delete_issue_template", Map("template_id" -> "http-5xx-auth-triage"))
      assert(!delStarterRes.isError)
      assert(registry.executeTool("get_issue_template", Map("template_id" -> "http-5xx-auth-triage")).isError)
    } finally {
      umbrix.core.templates.DiagnosticTemplateRepository.setUserTemplatesDirectoryForTest(None)
      deleteDirectory(tempUserDir.toFile)
    }
  }

  private def deleteDirectory(file: File): Unit = {
    if (file.isDirectory) {
      val children = file.listFiles()
      if (children != null) {
        children.foreach(deleteDirectory)
      }
    }
    file.delete()
  }
}
