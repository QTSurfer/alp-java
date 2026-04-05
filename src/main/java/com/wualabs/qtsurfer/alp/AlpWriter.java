package com.wualabs.qtsurfer.alp;

import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Streaming ALP writer: accepts double values incrementally and writes compressed vectors to an
 * {@link OutputStream} as they fill up.
 *
 * <p>Values are buffered in vectors of {@link AlpConstants#VECTOR_SIZE}. Each full vector is
 * compressed and flushed to the output stream immediately. Remaining values are flushed on {@link
 * #close()}.
 *
 * <p>Wire format: same as {@link AlpCompressor}, except the total count is written on close (the
 * stream starts with a placeholder that is <b>not</b> updated — use {@link #getCount()} after
 * closing to know the total).
 *
 * <p>Usage:
 *
 * <pre>
 * try (AlpWriter writer = new AlpWriter(outputStream)) {
 *     for (double v : values) {
 *         writer.write(v);
 *     }
 * }
 * // outputStream now contains the compressed data
 * </pre>
 */
public class AlpWriter implements Closeable {

  private static final int SAMPLE_SIZE = 64;

  private final DataOutputStream out;
  private final double[] buffer = new double[AlpConstants.VECTOR_SIZE];
  private int bufferPos;
  private int totalCount;
  private boolean closed;

  /**
   * Create a new streaming ALP writer.
   *
   * <p>Writes the count header (4 bytes) immediately. The count is initially 0 and is <b>not</b>
   * retroactively updated in the stream — callers must use a seekable stream or {@link
   * AlpCompressor#compress(double[], int, OutputStream)} if an accurate header count is needed.
   *
   * <p>For non-seekable streams, the reader can use the vector structure to determine the actual
   * count.
   *
   * @param outputStream destination stream
   * @throws IOException if writing the header fails
   */
  public AlpWriter(OutputStream outputStream) throws IOException {
    this.out = new DataOutputStream(outputStream);
    // Placeholder count — will be wrong for non-seekable streams.
    // Use AlpCompressor.compress() when an accurate header is required.
    this.out.writeInt(0);
  }

  /**
   * Create a new streaming ALP writer with a known total count.
   *
   * <p>Writes the count header immediately with the provided value. The caller is responsible for
   * writing exactly {@code expectedCount} values before closing.
   *
   * @param outputStream destination stream
   * @param expectedCount the total number of values that will be written
   * @throws IOException if writing the header fails
   */
  public AlpWriter(OutputStream outputStream, int expectedCount) throws IOException {
    this.out = new DataOutputStream(outputStream);
    this.out.writeInt(expectedCount);
  }

  /**
   * Write a single double value. When the internal buffer fills a full vector, it is compressed and
   * flushed to the output stream.
   *
   * @param value the double to write
   * @throws IOException if flushing a vector fails
   */
  public void write(double value) throws IOException {
    if (closed) throw new IOException("Writer is closed");
    buffer[bufferPos++] = value;
    totalCount++;
    if (bufferPos == AlpConstants.VECTOR_SIZE) {
      flushVector(AlpConstants.VECTOR_SIZE);
    }
  }

  /**
   * Write an array of double values.
   *
   * @param values the doubles to write
   * @param offset start index in the array
   * @param count number of values to write
   * @throws IOException if flushing a vector fails
   */
  public void write(double[] values, int offset, int count) throws IOException {
    for (int i = 0; i < count; i++) {
      write(values[offset + i]);
    }
  }

  /** Returns the total number of values written so far. */
  public int getCount() {
    return totalCount;
  }

  /**
   * Flush any remaining buffered values and close the writer. The underlying stream is flushed but
   * <b>not</b> closed.
   */
  @Override
  public void close() throws IOException {
    if (closed) return;
    closed = true;
    if (bufferPos > 0) {
      flushVector(bufferPos);
    }
    out.flush();
  }

  private void flushVector(int count) throws IOException {
    int[] ef = AlpEncoder.findBestExponents(buffer, count, SAMPLE_SIZE);
    int e = ef[0];
    int f = ef[1];

    long[] encoded = new long[count];
    int[] exceptionIndices = new int[count];
    long[] exceptionValues = new long[count];
    int exceptionCount =
        AlpEncoder.encodeVector(buffer, count, e, f, encoded, exceptionIndices, exceptionValues);

    long frame = BitPacking.findFrame(encoded, count);
    int bitWidth = BitPacking.computeBitWidth(encoded, count, frame);

    out.writeByte(e);
    out.writeByte(f);
    out.writeByte(bitWidth);
    out.writeLong(frame);
    out.writeShort(exceptionCount);

    byte[] packed = BitPacking.pack(encoded, count, frame, bitWidth);
    out.writeShort(packed.length);
    out.write(packed);

    for (int i = 0; i < exceptionCount; i++) {
      out.writeShort(exceptionIndices[i]);
      out.writeLong(exceptionValues[i]);
    }

    bufferPos = 0;
  }
}
