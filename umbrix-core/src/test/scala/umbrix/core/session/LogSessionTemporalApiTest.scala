package umbrix.core.session

import it.unimi.dsi.fastutil.longs.LongArrayList
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import munit.FunSuite
import umbrix.core.classifier.EventBoundaryClassifier
import umbrix.core.search.SimdSearchEngine
import umbrix.core.slicing.LogSlicer
import umbrix.core.temporal.LatencyGapResult
import umbrix.core.types.{EpochMicros, LineIndex}
import umbrix.index.{PhysicalLineIndexerImpl, TemporalCheckpointTable, TwoLevelSparseIndex}
import umbrix.vfs.MemoryMappedLogReader

class LogSessionTemporalApiTest extends FunSuite {

  test("LogSession temporal queries return accurate Kotlin-compatible primitives") {
    val tempFile: File = File.createTempFile("umbrix_session_temporal_test", ".log")
    tempFile.deleteOnExit()

    val logContent: String =
      "2026-09-23 10:00:00 [INFO] Line 1 initialized\n" +
      "2026-09-23 10:00:05 [WARN] Line 2 warning after delay\n" +
      "2026-09-23 10:00:10 [ERROR] Line 3 fatal outage\n"

    Files.write(tempFile.toPath, logContent.getBytes(StandardCharsets.UTF_8))

    val storageReader = MemoryMappedLogReader.open(tempFile.toPath)
    val sparseIndex = TwoLevelSparseIndex.build(storageReader)
    val indexer = new PhysicalLineIndexerImpl(storageReader, sparseIndex)
    val searchEngine = new SimdSearchEngine(storageReader, indexer, None)
    val slicer = new LogSlicer(storageReader, indexer)

    val lines = new LongArrayList()
    val micros = new LongArrayList()
    lines.add(0L)
    micros.add(1000000L) // 1.0s

    lines.add(1L)
    micros.add(6000000L) // 6.0s -> delta 5.0s (gap)

    lines.add(2L)
    micros.add(11000000L) // 11.0s -> delta 5.0s (gap)

    val temporalTable = new TemporalCheckpointTable(lines, micros)
    val temporalFuture = CompletableFuture.completedFuture(temporalTable)

    val gapLines = new LongArrayList()
    val gapDurations = new LongArrayList()
    val gapMap = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap()
    gapLines.add(0L)
    gapDurations.add(5000000L)
    gapMap.put(0L, 5000000L)
    gapLines.add(1L)
    gapDurations.add(5000000L)
    gapMap.put(1L, 5000000L)
    val gapResult = new LatencyGapResult(gapLines, gapDurations, gapMap)
    val gapFuture = CompletableFuture.completedFuture(gapResult)

    val session = new LogSession(
      tempFile.toPath,
      storageReader,
      indexer,
      temporalFuture,
      searchEngine,
      slicer,
      CompletableFuture.completedFuture(EventBoundaryClassifier.unclassified(indexer)),
      10L,
      () => 1.0,
      () => 1.0,
      CompletableFuture.completedFuture(sparseIndex),
      () => 1.0,
      () => storageReader.sizeBytes,
      CompletableFuture.completedFuture(null),
      () => 1.0,
      umbrix.core.profile.JavaJvmProfile,
      gapFuture
    )

    try {
      assertEquals(session.isTemporalDataAvailable, true)
      assertEquals(session.firstTimestamp, Some(1000000L))
      assertEquals(session.lastTimestamp, Some(11000000L))

      // seekNearestLine
      assertEquals(session.seekNearestLine(EpochMicros(1000000L)), LineIndex(0L))
      assertEquals(session.seekNearestLine(EpochMicros(6000000L)), LineIndex(1L))
      assertEquals(session.seekNearestLine(EpochMicros(11000000L)), LineIndex(2L))

      // seekLineRangeBounds returning Array[Long]
      val range = session.seekLineRangeBounds(1000000L, 6000000L)
      assertEquals(range(0), 0L)
      assertEquals(range(1), 1L)
      assertEquals(session.lineCountInTimeRange(1000000L, 6000000L), 2L)

      // Latency gaps
      assertEquals(session.hasLatencyGapAt(0L), true)
      assertEquals(session.latencyGapDurationAt(0L), 5000000L)
      assertEquals(session.hasLatencyGapAt(1L), true)
      assertEquals(session.latencyGapDurationAt(1L), 5000000L)
      assertEquals(session.hasLatencyGapAt(2L), false)
      assertEquals(session.latencyGapDurationAt(2L), 0L)
    } finally {
      session.close()
    }
  }

  test("seekLineRangeBounds refines exact line boundaries on single-day and multi-day logs without pulling earlier days") {
    val sb = new StringBuilder()
    // Day 1: lines 0..99 (2026-10-10 08:00:00 .. 08:01:39)
    var i = 0
    while (i < 100) {
      val min = i / 60
      val sec = i % 60
      sb.append(f"2026-10-10 08:$min%02d:$sec%02d.000 [INFO] Day1 line $i\n")
      i += 1
    }
    // Day 2: lines 100..299 (2026-10-11 10:00:00 .. 10:03:19) with multi-line continuations on line 150
    var j = 0
    while (j < 200) {
      val min = j / 60
      val sec = j % 60
      sb.append(f"2026-10-11 10:$min%02d:$sec%02d.000 [INFO] Day2 line $j\n")
      if (j == 50) {
        sb.append("  continuation detail line 1 for j=50\n")
        sb.append("  continuation detail line 2 for j=50\n")
      }
      j += 1
    }
    // Day 3: lines 302..351 (2026-10-12 12:00:00 .. 12:00:49)
    var k = 0
    while (k < 50) {
      sb.append(f"2026-10-12 12:00:$k%02d.000 [INFO] Day3 line $k\n")
      k += 1
    }

    val tempFile = Files.createTempFile("umbrix-multiday-exact-", ".log").toFile
    tempFile.deleteOnExit()
    Files.writeString(tempFile.toPath, sb.toString, StandardCharsets.UTF_8)

    val session = LogSession.open(tempFile.toPath)
    try {
      // Wait for Tier 2 temporal index to finish
      var waited = 0
      while (!session.isTemporalIndexComplete && waited < 50) {
        Thread.sleep(20)
        waited += 1
      }
      assertEquals(session.isTemporalIndexComplete, true)

      val day2StartMicros = java.time.Instant.parse("2026-10-11T10:00:20Z").toEpochMilli * 1000L
      val day2EndMicros = java.time.Instant.parse("2026-10-11T10:00:50Z").toEpochMilli * 1000L

      val bounds = session.seekLineRangeBounds(day2StartMicros, day2EndMicros)
      val firstLineText = session.getLineText(LineIndex(bounds(0)), 256)
      val lastLineText = session.getLineText(LineIndex(bounds(1)), 256)

      // Must start exactly at Day 2 10:00:20 (zero Day 1 lines or earlier Day 2 lines)
      assert(firstLineText.startsWith("2026-10-11 10:00:20.000"), s"Unexpected start line: $firstLineText")
      // Must include trailing continuation lines of the j=50 event (10:00:50) and stop before 10:00:51
      assert(lastLineText.contains("continuation detail line 2 for j=50"), s"Unexpected end line: $lastLineText")
      val nextAfterEnd = session.getLineText(LineIndex(bounds(1) + 1L), 256)
      assert(nextAfterEnd.startsWith("2026-10-11 10:00:51.000"), s"Expected 10:00:51 right after end, got: $nextAfterEnd")
    } finally {
      session.close()
    }
  }
}
