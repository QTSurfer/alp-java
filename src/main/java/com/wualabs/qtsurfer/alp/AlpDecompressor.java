package com.wualabs.qtsurfer.alp;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * ALP decompressor: decodes ALP-compressed data back to double arrays.
 *
 * <p>Reads the wire format written by {@link AlpCompressor}. Supports both in-memory and streaming
 * usage:
 *
 * <pre>
 * // In-memory
 * double[] values = new AlpDecompressor().decompress(compressedBytes);
 *
 * // Streaming
 * double[] values = new AlpDecompressor().decompress(inputStream);
 * </pre>
 */
public class AlpDecompressor {

  /**
   * Decompress an ALP-compressed byte array.
   *
   * @param data the compressed data
   * @return the original double values
   */
  public double[] decompress(byte[] data) {
    return decompress(new ByteArrayInputStream(data));
  }

  /**
   * Decompress ALP-compressed data from an {@link InputStream}.
   *
   * <p>The stream is read but not closed.
   *
   * @param inputStream source stream containing ALP-compressed data
   * @return the original double values
   */
  public double[] decompress(InputStream inputStream) {
    try {
      DataInputStream in = new DataInputStream(inputStream);

      int count = in.readInt();
      double[] result = new double[count];

      int offset = 0;
      while (offset < count) {
        int vectorSize = Math.min(AlpConstants.VECTOR_SIZE, count - offset);
        decompressVector(in, result, offset, vectorSize);
        offset += vectorSize;
      }

      return result;
    } catch (IOException e) {
      throw new RuntimeException("ALP decompression failed", e);
    }
  }

  private void decompressVector(DataInputStream in, double[] output, int offset, int vectorSize)
      throws IOException {
    int e = in.readByte() & 0xFF;
    int f = in.readByte() & 0xFF;
    int bitWidth = in.readByte() & 0xFF;
    long frame = in.readLong();
    int exceptionCount = in.readShort() & 0xFFFF;

    int packedLength = in.readShort() & 0xFFFF;
    byte[] packed = new byte[packedLength];
    in.readFully(packed);

    long[] encoded = new long[vectorSize];
    BitPacking.unpack(packed, vectorSize, frame, bitWidth, encoded);

    for (int i = 0; i < vectorSize; i++) {
      output[offset + i] = AlpEncoder.decode(encoded[i], e, f);
    }

    for (int i = 0; i < exceptionCount; i++) {
      int idx = in.readShort() & 0xFFFF;
      long originalBits = in.readLong();
      output[offset + idx] = Double.longBitsToDouble(originalBits);
    }
  }
}
