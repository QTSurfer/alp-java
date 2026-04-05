package com.wualabs.qtsurfer.alp;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * ALP compressor: encodes vectors of doubles using decimal scaling + FOR + bit-packing.
 *
 * <p>Wire format:
 *
 * <pre>
 * [4 bytes] total count (int)
 * For each vector (up to VECTOR_SIZE values):
 *   [1 byte]  e (exponent)
 *   [1 byte]  f (factor)
 *   [1 byte]  bitWidth
 *   [8 bytes] frame (FOR base, long)
 *   [2 bytes] exceptionCount (short)
 *   [2 bytes] packedLength (short)
 *   [N bytes] bit-packed deltas
 *   For each exception:
 *     [2 bytes] index (short)
 *     [8 bytes] original value bits (long)
 * </pre>
 *
 * <p>Supports both in-memory and streaming usage:
 *
 * <pre>
 * // In-memory
 * byte[] compressed = new AlpCompressor().compress(values, values.length);
 *
 * // Streaming
 * new AlpCompressor().compress(values, values.length, outputStream);
 * </pre>
 */
public class AlpCompressor {

  private static final int SAMPLE_SIZE = 64;

  /**
   * Compress an array of doubles to a byte array.
   *
   * @param values the input doubles
   * @param count number of values to compress
   * @return compressed byte array
   */
  public byte[] compress(double[] values, int count) {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    compress(values, count, baos);
    return baos.toByteArray();
  }

  /**
   * Compress an array of doubles and write to an {@link OutputStream}.
   *
   * <p>The stream is flushed but not closed after writing.
   *
   * @param values the input doubles
   * @param count number of values to compress
   * @param outputStream destination stream
   */
  public void compress(double[] values, int count, OutputStream outputStream) {
    try {
      DataOutputStream out = new DataOutputStream(outputStream);
      out.writeInt(count);

      int offset = 0;
      while (offset < count) {
        int vectorSize = Math.min(AlpConstants.VECTOR_SIZE, count - offset);
        compressVector(values, offset, vectorSize, out);
        offset += vectorSize;
      }

      out.flush();
    } catch (IOException e) {
      throw new RuntimeException("ALP compression failed", e);
    }
  }

  private void compressVector(double[] values, int offset, int vectorSize, DataOutputStream out)
      throws IOException {
    double[] sample = new double[vectorSize];
    System.arraycopy(values, offset, sample, 0, vectorSize);

    int[] ef = AlpEncoder.findBestExponents(sample, vectorSize, SAMPLE_SIZE);
    int e = ef[0];
    int f = ef[1];

    long[] encoded = new long[vectorSize];
    int[] exceptionIndices = new int[vectorSize];
    long[] exceptionValues = new long[vectorSize];
    int exceptionCount =
        AlpEncoder.encodeVector(sample, vectorSize, e, f, encoded, exceptionIndices, exceptionValues);

    long frame = BitPacking.findFrame(encoded, vectorSize);
    int bitWidth = BitPacking.computeBitWidth(encoded, vectorSize, frame);

    out.writeByte(e);
    out.writeByte(f);
    out.writeByte(bitWidth);
    out.writeLong(frame);
    out.writeShort(exceptionCount);

    byte[] packed = BitPacking.pack(encoded, vectorSize, frame, bitWidth);
    out.writeShort(packed.length);
    out.write(packed);

    for (int i = 0; i < exceptionCount; i++) {
      out.writeShort(exceptionIndices[i]);
      out.writeLong(exceptionValues[i]);
    }
  }
}
