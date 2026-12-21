package umbrix.core.classifier

import munit.FunSuite
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import umbrix.core.types.LineIndex
import umbrix.index.PhysicalLineIndexerImpl
import umbrix.vfs.LogStorageReader
import umbrix.vfs.MemoryMappedLogReader

class EventBoundaryClassifierTest extends FunSuite {

  test("EventBoundaryClassifier groups multi-line stack traces under parent event headers") {
    val logWithTraces =
      """2026-09-22 10:00:00 [main] ERROR java.lang.NullPointerException: Null session pointer
        |	at com.umbrix.session.SessionManager.open(SessionManager.scala:42)
        |	at com.umbrix.app.Main.run(Main.scala:18)
        |Caused by: java.lang.IllegalArgumentException: Missing config key
        |	at com.umbrix.config.ConfigReader.load(ConfigReader.scala:10)
        |2026-09-22 10:00:01 [main] INFO Application recovered
        |""".stripMargin

    val tempFile: File = File.createTempFile("umbrix-classifier-test-", ".log")
    tempFile.deleteOnExit()
    Files.write(tempFile.toPath, logWithTraces.getBytes(StandardCharsets.UTF_8))

    val storageReader: LogStorageReader = MemoryMappedLogReader.open(tempFile.toPath)
    try {
      val indexer: PhysicalLineIndexerImpl = PhysicalLineIndexerImpl.build(storageReader)
      val classifier: EventBoundaryClassifier = EventBoundaryClassifier.build(indexer)

      // Total physical lines: 6
      assertEquals(indexer.totalLines.value, 6L)
      // Total logical events: 2 (line 0 and line 5)
      assertEquals(classifier.totalEvents, 2L)

      assert(classifier.isEventHeader(LineIndex(0L)))
      assert(!classifier.isEventHeader(LineIndex(1L)))
      assert(!classifier.isEventHeader(LineIndex(2L)))
      assert(!classifier.isEventHeader(LineIndex(3L)))
      assert(!classifier.isEventHeader(LineIndex(4L)))
      assert(classifier.isEventHeader(LineIndex(5L)))

      // Verify parent line resolution
      assertEquals(classifier.parentEventForLine(LineIndex(0L)).value, 0L)
      assertEquals(classifier.parentEventForLine(LineIndex(1L)).value, 0L)
      assertEquals(classifier.parentEventForLine(LineIndex(2L)).value, 0L)
      assertEquals(classifier.parentEventForLine(LineIndex(3L)).value, 0L)
      assertEquals(classifier.parentEventForLine(LineIndex(4L)).value, 0L)
      assertEquals(classifier.parentEventForLine(LineIndex(5L)).value, 5L)

      // Verify event line spans
      assertEquals(classifier.eventLineSpan(LineIndex(0L)), 5L)
      assertEquals(classifier.eventLineSpan(LineIndex(5L)), 1L)
    } finally {
      storageReader.close()
    }
  }

  test("EventBoundaryClassifier groups unindented multi-line timestamped logs and expands matches to full events") {
    val multiLineJsonLog =
      """2026-09-22 10:00:00.100 INFO Request received payload:
        |{
        |"userId": "u-42",
        |"error": "TIMEOUT_EXCEEDED"
        |}
        |2026-09-22 10:00:01.200 INFO Health check OK
        |2026-09-22 10:00:02.300 ERROR Downstream call failed
        |Details: connection reset by peer
        |Retry attempt 3 exhausted
        |""".stripMargin

    val tempFile: File = File.createTempFile("umbrix-timestamp-group-test-", ".log")
    tempFile.deleteOnExit()
    Files.write(tempFile.toPath, multiLineJsonLog.getBytes(StandardCharsets.UTF_8))

    val storageReader: LogStorageReader = MemoryMappedLogReader.open(tempFile.toPath)
    try {
      val indexer: PhysicalLineIndexerImpl = PhysicalLineIndexerImpl.build(storageReader)
      val classifier: EventBoundaryClassifier = EventBoundaryClassifier.build(indexer)

      assertEquals(indexer.totalLines.value, 9L)
      assertEquals(classifier.totalEvents, 3L)

      // Event 0: lines 0..4 (span 5)
      assert(classifier.isEventHeader(LineIndex(0L)))
      assert(!classifier.isEventHeader(LineIndex(1L)))
      assert(!classifier.isEventHeader(LineIndex(2L)))
      assert(!classifier.isEventHeader(LineIndex(3L)))
      assert(!classifier.isEventHeader(LineIndex(4L)))
      assertEquals(classifier.eventLineSpan(LineIndex(0L)), 5L)

      // Event 1: line 5 (span 1)
      assert(classifier.isEventHeader(LineIndex(5L)))
      assertEquals(classifier.eventLineSpan(LineIndex(5L)), 1L)

      // Event 2: lines 6..8 (span 3)
      assert(classifier.isEventHeader(LineIndex(6L)))
      assert(!classifier.isEventHeader(LineIndex(7L)))
      assert(!classifier.isEventHeader(LineIndex(8L)))
      assertEquals(classifier.eventLineSpan(LineIndex(6L)), 3L)

      // Collapsed headers bitmap contains only [0, 5, 6]
      val headers = classifier.eventHeadersBitmap()
      assertEquals(headers.getLongCardinality, 3L)
      assert(headers.contains(0L))
      assert(headers.contains(5L))
      assert(headers.contains(6L))

      // Matching line 3 ("TIMEOUT_EXCEEDED") expands to entire event 0 (lines 0..4)
      val rawMatches = new org.roaringbitmap.longlong.Roaring64NavigableMap()
      rawMatches.addLong(3L)
      val expanded = classifier.expandMatchesToFullEvents(rawMatches)
      assertEquals(expanded.getLongCardinality, 5L)
      for (line <- 0L to 4L) {
        assert(expanded.contains(line), s"Expected expanded event to contain line $line")
      }
      assert(!expanded.contains(5L))
    } finally {
      storageReader.close()
    }
  }

  test("time-of-day header format preserves unindented, digit-leading, and embedded-timestamp continuation lines") {
    val logContent: String =
      """15:09:12.123 [INFO] [svc-a] thread-xyz: order processing started
        |orderId=ORD-9912
        |200 OK status from downstream
        |"createdAt": "15:09:10.000", "retryCount": 2
        |final summary line for order ORD-9912
        |15:09:13.456 [WARN] [svc-a] thread-abc: next independent log event
        |""".stripMargin

    val tempFile: File = File.createTempFile("umbrix-tod-multiline-test-", ".log")
    tempFile.deleteOnExit()
    Files.write(tempFile.toPath, logContent.getBytes(StandardCharsets.UTF_8))

    val storageReader: LogStorageReader = MemoryMappedLogReader.open(tempFile.toPath)
    try {
      val indexer: PhysicalLineIndexerImpl = PhysicalLineIndexerImpl.build(storageReader)
      val classifier: EventBoundaryClassifier = EventBoundaryClassifier.build(indexer)

      assertEquals(classifier.totalEvents, 2L)
      assert(classifier.isEventHeader(LineIndex(0L)))
      assert(!classifier.isEventHeader(LineIndex(1L)))
      assert(!classifier.isEventHeader(LineIndex(2L)))
      assert(!classifier.isEventHeader(LineIndex(3L)))
      assert(!classifier.isEventHeader(LineIndex(4L)))
      assert(classifier.isEventHeader(LineIndex(5L)))
      assertEquals(classifier.eventLineSpan(LineIndex(0L)), 5L)

      val rawMatches = new org.roaringbitmap.longlong.Roaring64NavigableMap()
      rawMatches.addLong(1L) // hits "orderId=ORD-9912"
      val expanded = classifier.expandMatchesToFullEvents(rawMatches)
      assertEquals(expanded.getLongCardinality, 5L)
      for (line <- 0L to 4L) {
        assert(expanded.contains(line), s"Expected full event to include line $line")
      }
      assert(!expanded.contains(5L))
    } finally {
      storageReader.close()
    }
  }
}
