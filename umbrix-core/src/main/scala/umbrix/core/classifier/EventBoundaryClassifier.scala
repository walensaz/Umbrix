package umbrix.core.classifier

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardOpenOption}
import java.util.concurrent.{CompletableFuture, Executor, ForkJoinPool}
import org.roaringbitmap.longlong.Roaring64NavigableMap
import umbrix.core.types.LineIndex
import umbrix.index.{PhysicalLineIndexer, TemporalCheckpointBuilder, TemporalCheckpointTable}
import umbrix.simd.VectorScanner
import umbrix.vfs.LogStorageReader
import umbrix.vfs.platform.PlatformMemoryAdvisor

/**
 * Two-Tier Logical Event Boundary Classifier.
 *
 * Classifies physical lines into logical multi-line events (grouping Java/Python/Rust
 * stack traces, multi-line JSON payloads, and continuation frames under their parent event header).
 *
 * Stores continuation lines (the rare <0.1% case of stack traces / multi-line payloads) in a compressed
 * Roaring64NavigableMap, achieving near-zero heap memory and eliminating millions of bitmap insertions
 * on clean logs.
 *
 * Evaluates line prefixes via high-throughput off-heap SIMD streaming without JVM heap allocations.
 */
class EventBoundaryClassifier(
  val indexer: PhysicalLineIndexer,
  val continuationLinesBitmap: Roaring64NavigableMap
) {

  /** Compatibility alias for callers accessing the underlying bitmap. */
  def eventBoundaryBitmap: Roaring64NavigableMap = continuationLinesBitmap

  /** Total count of distinct logical events identified in the document. */
  def totalEvents: Long = {
    val total = indexer.totalLines.value
    if (total <= 0L) {
      0L
    } else {
      math.max(1L, total - continuationLinesBitmap.getLongCardinality)
    }
  }

  /** True if physical line `lineIndex` represents the beginning of a logical event. */
  def isEventHeader(lineIndex: LineIndex): Boolean = {
    val rawLine = lineIndex.value
    if (rawLine < 0L || rawLine >= indexer.totalLines.value) {
      false
    } else if (rawLine == 0L) {
      true
    } else {
      !continuationLinesBitmap.contains(rawLine)
    }
  }

  /**
   * Resolves the parent event header line index for any arbitrary line.
   *
   * Executes in sub-microsecond time:
   * If lineIndex is an event header, returns lineIndex immediately.
   * If lineIndex is a continuation frame (e.g. stack trace line), walks backward
   * to find the enclosing event header.
   *
   * @param lineIndex 0-based physical line index
   * @return 0-based physical line index of the parent event header as LineIndex
   */
  def parentEventForLine(lineIndex: LineIndex): LineIndex = {
    val rawLine = lineIndex.value
    if (rawLine <= 0L) {
      LineIndex.Zero
    } else if (!continuationLinesBitmap.contains(rawLine)) {
      val maxValid = if (indexer.totalLines > LineIndex.Zero) indexer.totalLines - 1L else LineIndex.Zero
      lineIndex.coerceIn(LineIndex.Zero, maxValid)
    } else {
      var candidateLine = rawLine - 1L
      while (candidateLine > 0L && continuationLinesBitmap.contains(candidateLine)) {
        candidateLine -= 1L
      }
      LineIndex(candidateLine)
    }
  }

  /**
   * Computes the number of physical lines spanned by the event beginning at `eventHeaderLine`.
   */
  def eventLineSpan(eventHeaderLine: LineIndex): Long = {
    val headerLine = eventHeaderLine.value
    if (headerLine < 0L || headerLine >= indexer.totalLines.value || !isEventHeader(eventHeaderLine)) {
      1L
    } else {
      val total = indexer.totalLines.value
      var next = headerLine + 1L
      while (next < total && continuationLinesBitmap.contains(next)) {
        next += 1L
      }
      next - headerLine
    }
  }

  /**
   * Expands a bitmap of matching physical lines so that every matched line pulls in its entire
   * enclosing logical event (`[parentEventHeader .. parentEventHeader + eventLineSpan - 1]`).
   *
   * Zero-boxing hot path operating directly on primitive `Long` iterators and 64-bit Roaring bitmaps.
   */
  def expandMatchesToFullEvents(matchingLines: Roaring64NavigableMap): Roaring64NavigableMap = {
    val expanded: Roaring64NavigableMap = new Roaring64NavigableMap()
    if (matchingLines != null && !matchingLines.isEmpty) {
      val iterator = matchingLines.getLongIterator
      while (iterator.hasNext) {
        val matchedPhysicalLine: Long = iterator.next()
        val headerLine: Long = parentEventForLine(LineIndex(matchedPhysicalLine)).value
        if (!expanded.contains(headerLine)) {
          val span: Long = eventLineSpan(LineIndex(headerLine))
          expanded.addRange(headerLine, headerLine + span)
        }
      }
    }
    expanded
  }

  /**
   * Returns a compressed 64-bit bitmap containing only logical event header lines within
   * `[startLine, endLineExclusive)`. Enables O(1) collapsed/grouped scrolling over timestamped events.
   */
  def eventHeadersBitmap(
    startLine: Long = 0L,
    endLineExclusive: Long = indexer.totalLines.value
  ): Roaring64NavigableMap = {
    val clampedStart: Long = math.max(0L, startLine)
    val clampedEnd: Long = math.min(indexer.totalLines.value, endLineExclusive)
    val headers: Roaring64NavigableMap = new Roaring64NavigableMap()
    if (clampedStart < clampedEnd) {
      headers.addRange(clampedStart, clampedEnd)
      if (!continuationLinesBitmap.isEmpty) {
        headers.andNot(continuationLinesBitmap)
      }
    }
    headers
  }
}

object EventBoundaryClassifier {

  private val CausedByPrefixBytes: Array[Byte] = "Caused by:".getBytes(StandardCharsets.US_ASCII)
  private val SuppressedPrefixBytes: Array[Byte] = "Suppressed:".getBytes(StandardCharsets.US_ASCII)
  private final val TimestampCheckSliceBytes: Long = 64L

  private val EmptyContinuationBitmap: Roaring64NavigableMap = new Roaring64NavigableMap()

  /**
   * Constructs an unclassified fallback instance where every line is treated as an independent event header.
   * Employed during progressive background indexing to allow immediate viewport interaction without blocking.
   */
  def unclassified(lineIndexer: PhysicalLineIndexer): EventBoundaryClassifier = {
    new EventBoundaryClassifier(lineIndexer, EmptyContinuationBitmap)
  }

  /**
   * Builds an EventBoundaryClassifier using anti-thrashing streaming channel I/O when possible,
   * avoiding page-cache pollution on 25GB-100GB files.
   */
  def build(
    indexer: PhysicalLineIndexer,
    progressConsumer: java.util.function.DoubleConsumer = _ => ()
  ): EventBoundaryClassifier = {
    val storageReader: LogStorageReader = indexer.storageReader
    if (storageReader.path != null && Files.exists(storageReader.path)) {
      buildStreaming(indexer, storageReader.path, progressConsumer = progressConsumer)
    } else {
      buildFromReader(indexer, progressConsumer = progressConsumer)
    }
  }

  /**
   * Builds the classifier by streaming sequentially through FileChannel into a single reusable direct buffer.
   */
  def buildStreaming(
    indexer: PhysicalLineIndexer,
    filePath: Path,
    bufferCapacity: Long = PlatformMemoryAdvisor.MaximumStreamingBufferBytes,
    progressConsumer: java.util.function.DoubleConsumer = _ => ()
  ): EventBoundaryClassifier = {
    val totalDocumentLines: Long = indexer.totalLines.value
    val continuationBitmap: Roaring64NavigableMap = new Roaring64NavigableMap()

    if (totalDocumentLines > 1L) {
      val fileChannel: FileChannel = FileChannel.open(filePath, StandardOpenOption.READ)
      try {
        val documentSizeBytes: Long = fileChannel.size()
        val clampedCapacity: Long = bufferCapacity.max(1024L * 1024L).min(documentSizeBytes.max(1024L * 1024L))
        val arena: Arena = Arena.ofConfined()
        try {
          val directSegment: MemorySegment = arena.allocate(clampedCapacity, 64)
          val directByteBuffer: ByteBuffer = directSegment.asByteBuffer()

          val headerDetectBytes: Long = math.min(documentSizeBytes, 65536L)
          val detectedFormat: Int = if (headerDetectBytes > 0L) {
            val headerSlice: MemorySegment = indexer.storageReader.readSlice(0L, headerDetectBytes)
            TemporalCheckpointBuilder.detectDominantFormatFromSegment(headerSlice)
          } else {
            TemporalCheckpointTable.FormatUnknown
          }

          var chunkStartOffset: Long = 0L
          var currentLineIndexCounter: Long = 0L

          while (chunkStartOffset < documentSizeBytes && !Thread.currentThread().isInterrupted) {
            val bytesToRead: Long = clampedCapacity.min(documentSizeBytes - chunkStartOffset)
            directByteBuffer.clear()
            directByteBuffer.limit(bytesToRead.toInt)

            var bytesTransferred: Int = 0
            while (bytesTransferred < bytesToRead.toInt) {
              val readResult: Int = fileChannel.read(directByteBuffer, chunkStartOffset + bytesTransferred.toLong)
              if (readResult < 0) {
                bytesTransferred = bytesToRead.toInt
              } else {
                bytesTransferred += readResult
              }
            }

            val chunkMemorySlice: MemorySegment = directSegment.asSlice(0L, bytesTransferred.toLong)
            val localChunkBaseOffset: Long = chunkStartOffset
            val currentChunkLength: Long = bytesTransferred.toLong

            VectorScanner.scanNewlines(
              chunkMemorySlice,
              0L,
              currentChunkLength,
              (relativeNewlineOffset: Long) => {
                val absoluteNewlineOffset: Long = localChunkBaseOffset + relativeNewlineOffset
                val nextLineStartOffset: Long = absoluteNewlineOffset + 1L

                if (nextLineStartOffset < documentSizeBytes) {
                  currentLineIndexCounter += 1L
                  val offsetWithinChunk: Long = relativeNewlineOffset + 1L
                  val remainingBytesInChunk: Long = currentChunkLength - offsetWithinChunk

                  val isContinuation: Boolean = evaluateContinuationAtLine(
                    chunkMemorySlice = chunkMemorySlice,
                    offsetWithinChunk = offsetWithinChunk,
                    remainingBytesInChunk = remainingBytesInChunk,
                    nextLineStartOffset = nextLineStartOffset,
                    documentSizeBytes = documentSizeBytes,
                    detectedFormat = detectedFormat,
                    storageReader = indexer.storageReader
                  )

                  if (isContinuation) {
                    continuationBitmap.addLong(currentLineIndexCounter)
                  }
                }
              }
            )

            chunkStartOffset += bytesTransferred.toLong
            progressConsumer.accept(chunkStartOffset.toDouble / documentSizeBytes.toDouble)
          }
          progressConsumer.accept(1.0)
        } finally {
          arena.close()
        }
      } finally {
        fileChannel.close()
      }
    }

    new EventBoundaryClassifier(indexer, continuationBitmap)
  }

  /**
   * Fallback in-memory builder scanning through `indexer.storageReader`.
   */
  private def buildFromReader(
    indexer: PhysicalLineIndexer,
    progressConsumer: java.util.function.DoubleConsumer = _ => ()
  ): EventBoundaryClassifier = {
    val storageReader: LogStorageReader = indexer.storageReader
    val totalDocumentLines: Long = indexer.totalLines.value
    val documentSizeBytes: Long = storageReader.sizeBytes
    val continuationBitmap: Roaring64NavigableMap = new Roaring64NavigableMap()

    if (totalDocumentLines > 1L && documentSizeBytes > 0L) {
      val headerDetectBytes: Long = math.min(documentSizeBytes, 65536L)
      val detectedFormat: Int = if (headerDetectBytes > 0L) {
        val headerSlice: MemorySegment = storageReader.readSlice(0L, headerDetectBytes)
        TemporalCheckpointBuilder.detectDominantFormatFromSegment(headerSlice)
      } else {
        TemporalCheckpointTable.FormatUnknown
      }

      val scanChunkSizeBytes: Long = PlatformMemoryAdvisor.MaximumStreamingBufferBytes
      var chunkStartOffset: Long = 0L
      var currentLineIndexCounter: Long = 0L

      while (chunkStartOffset < documentSizeBytes && !Thread.currentThread().isInterrupted) {
        val currentChunkLength: Long = scanChunkSizeBytes.min(documentSizeBytes - chunkStartOffset)
        val chunkMemorySlice: MemorySegment = storageReader.readSlice(chunkStartOffset, currentChunkLength)
        val localChunkBaseOffset: Long = chunkStartOffset

        VectorScanner.scanNewlines(
          chunkMemorySlice,
          0L,
          currentChunkLength,
          (relativeNewlineOffset: Long) => {
            val absoluteNewlineOffset: Long = localChunkBaseOffset + relativeNewlineOffset
            val nextLineStartOffset: Long = absoluteNewlineOffset + 1L

            if (nextLineStartOffset < documentSizeBytes) {
              currentLineIndexCounter += 1L
              val offsetWithinChunk: Long = relativeNewlineOffset + 1L
              val remainingBytesInChunk: Long = currentChunkLength - offsetWithinChunk

              val isContinuation: Boolean = evaluateContinuationAtLine(
                chunkMemorySlice = chunkMemorySlice,
                offsetWithinChunk = offsetWithinChunk,
                remainingBytesInChunk = remainingBytesInChunk,
                nextLineStartOffset = nextLineStartOffset,
                documentSizeBytes = documentSizeBytes,
                detectedFormat = detectedFormat,
                storageReader = storageReader
              )

              if (isContinuation) {
                continuationBitmap.addLong(currentLineIndexCounter)
              }
            }
          }
        )
        chunkStartOffset += currentChunkLength
        progressConsumer.accept(chunkStartOffset.toDouble / documentSizeBytes.toDouble)
      }
      progressConsumer.accept(1.0)
    }

    new EventBoundaryClassifier(indexer, continuationBitmap)
  }

  def buildAsync(
    indexer: PhysicalLineIndexer,
    progressConsumer: java.util.function.DoubleConsumer,
    executor: Executor
  ): CompletableFuture[EventBoundaryClassifier] = {
    CompletableFuture.supplyAsync(() => build(indexer, progressConsumer), executor)
  }

  def buildAsync(
    indexer: PhysicalLineIndexer,
    progressConsumer: java.util.function.DoubleConsumer
  ): CompletableFuture[EventBoundaryClassifier] = {
    buildAsync(indexer, progressConsumer, ForkJoinPool.commonPool())
  }

  def buildAsync(
    indexer: PhysicalLineIndexer,
    executor: Executor
  ): CompletableFuture[EventBoundaryClassifier] = {
    buildAsync(indexer, _ => (), executor)
  }

  def buildAsync(
    indexer: PhysicalLineIndexer
  ): CompletableFuture[EventBoundaryClassifier] = {
    buildAsync(indexer, _ => (), ForkJoinPool.commonPool())
  }

  private def evaluateContinuationAtLine(
    chunkMemorySlice: MemorySegment,
    offsetWithinChunk: Long,
    remainingBytesInChunk: Long,
    nextLineStartOffset: Long,
    documentSizeBytes: Long,
    detectedFormat: Int,
    storageReader: LogStorageReader
  ): Boolean = {
    if (detectedFormat != TemporalCheckpointTable.FormatUnknown) {
      val requiredSliceBytes: Long = math.min(TimestampCheckSliceBytes, documentSizeBytes - nextLineStartOffset)
      if (requiredSliceBytes <= 0L) {
        false
      } else if (remainingBytesInChunk >= requiredSliceBytes) {
        !isTimestampedEventHeader(chunkMemorySlice, offsetWithinChunk, remainingBytesInChunk, detectedFormat)
      } else {
        val edgeSlice: MemorySegment = storageReader.readSlice(nextLineStartOffset, requiredSliceBytes)
        !isTimestampedEventHeader(edgeSlice, 0L, edgeSlice.byteSize(), detectedFormat)
      }
    } else {
      val firstByte: Byte = if (remainingBytesInChunk > 0L) {
        chunkMemorySlice.get(ValueLayout.JAVA_BYTE, offsetWithinChunk)
      } else {
        storageReader.readSlice(nextLineStartOffset, 1L).get(ValueLayout.JAVA_BYTE, 0L)
      }

      if (firstByte != '\t'.toByte && firstByte != ' '.toByte &&
          firstByte != 'a'.toByte && firstByte != '.'.toByte &&
          firstByte != 'C'.toByte && firstByte != 'S'.toByte) {
        false
      } else if (remainingBytesInChunk >= 12L) {
        !isEventHeaderPrefix(chunkMemorySlice, offsetWithinChunk, remainingBytesInChunk)
      } else {
        val remainingBytesInFile: Long = documentSizeBytes - nextLineStartOffset
        if (remainingBytesInFile <= 0L) {
          false
        } else {
          val edgeSlice: MemorySegment = storageReader.readSlice(nextLineStartOffset, remainingBytesInFile.min(12L))
          !isEventHeaderPrefix(edgeSlice, 0L, edgeSlice.byteSize())
        }
      }
    }
  }

  /**
   * Detects whether leading off-heap bytes begin a new logical event header.
   *
   * When `detectedFormat != FormatUnknown`, a line is treated as a new event header only if it
   * carries a recognized leading timestamp; all non-timestamped lines (multi-line JSON/XML/SQL,
   * stack traces, wrapped log payloads) are grouped as continuations of the enclosing timestamped event.
   * When `detectedFormat == FormatUnknown`, falls back to structural stack-trace heuristics.
   */
  private[core] def isTimestampedEventHeader(
    segment: MemorySegment,
    offset: Long,
    availableLength: Long,
    detectedFormat: Int
  ): Boolean = {
    if (segment == MemorySegment.NULL || availableLength <= 0L) {
      false
    } else if (detectedFormat == TemporalCheckpointTable.FormatUnknown) {
      isEventHeaderPrefix(segment, offset, availableLength)
    } else {
      val firstByte: Byte = segment.get(ValueLayout.JAVA_BYTE, offset)
      if (firstByte == '\n'.toByte || firstByte == '\r'.toByte || firstByte == '\t'.toByte) {
        false
      } else if (firstByte == ' '.toByte && availableLength > 1L && segment.get(ValueLayout.JAVA_BYTE, offset + 1L) == ' '.toByte) {
        false
      } else {
        val sliceLen: Long = math.min(TimestampCheckSliceBytes, availableLength)
        val lineSlice: MemorySegment = if (offset == 0L && sliceLen == segment.byteSize()) {
          segment
        } else {
          segment.asSlice(offset, sliceLen)
        }
        TemporalCheckpointBuilder.tryParseAnchoredHeaderTimestamp(lineSlice, detectedFormat).isDefined
      }
    }
  }

  /**
   * Detects whether leading off-heap bytes represent a new logical event header
   * rather than an indented continuation line, exception cause, or stack frame.
   */
  private[core] def isEventHeaderPrefix(
    segment: MemorySegment,
    offset: Long,
    availableLength: Long
  ): Boolean = {
    if (segment == MemorySegment.NULL || availableLength <= 0L) {
      false
    } else {
      val firstByte: Byte = segment.get(ValueLayout.JAVA_BYTE, offset)
      if (firstByte == '\n'.toByte || firstByte == '\r'.toByte) {
        false
      } else if (firstByte == '\t'.toByte) {
        false
      } else if (firstByte == ' '.toByte && availableLength > 1L && segment.get(ValueLayout.JAVA_BYTE, offset + 1L) == ' '.toByte) {
        false
      } else if (firstByte == 'a'.toByte && availableLength >= 3L &&
              segment.get(ValueLayout.JAVA_BYTE, offset + 1L) == 't'.toByte &&
              segment.get(ValueLayout.JAVA_BYTE, offset + 2L) == ' '.toByte) {
        false
      } else if (firstByte == '.'.toByte && availableLength >= 4L &&
              segment.get(ValueLayout.JAVA_BYTE, offset + 1L) == '.'.toByte &&
              segment.get(ValueLayout.JAVA_BYTE, offset + 2L) == '.'.toByte &&
              segment.get(ValueLayout.JAVA_BYTE, offset + 3L) == ' '.toByte) {
        false
      } else if (firstByte == 'C'.toByte && availableLength >= CausedByPrefixBytes.length.toLong && matchesPrefix(segment, offset, CausedByPrefixBytes)) {
        false
      } else if (firstByte == 'S'.toByte && availableLength >= SuppressedPrefixBytes.length.toLong && matchesPrefix(segment, offset, SuppressedPrefixBytes)) {
        false
      } else {
        true
      }
    }
  }

  private def matchesPrefix(segment: MemorySegment, offset: Long, prefixBytes: Array[Byte]): Boolean = {
    var byteIndex: Int = 0
    var prefixMatches: Boolean = true
    while (byteIndex < prefixBytes.length && prefixMatches) {
      if (segment.get(ValueLayout.JAVA_BYTE, offset + byteIndex.toLong) != prefixBytes(byteIndex)) {
        prefixMatches = false
      }
      byteIndex += 1
    }
    prefixMatches
  }
}
