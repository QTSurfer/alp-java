package com.wualabs.qtsurfer.alp;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Streaming ALP reader: reads compressed vectors from an {@link InputStream} and yields double
 * values one at a time.
 *
 * <p>Usage:
 *
 * <pre>
 * try (AlpReader reader = new AlpReader(inputStream)) {
 *     while (reader.hasNext()) {
 *         double value = reader.next();
 *     }
 * }
 * </pre>
 *
 * <p>Or read all values at once:
 *
 * <pre>
 * try (AlpReader reader = new AlpReader(inputStream)) {
 *     double[] values = reader.readAll();
 * }
 * </pre>
 */
public class AlpReader implements Closeable {

  private final DataInputStream in;
  private final int totalCount;
  private double[] currentVector;
  private int vectorPos;
  private int vectorLen;
  private int totalRead;

  /**
   * Create a new streaming ALP reader.
   *
   * @param inputStream source stream containing ALP-compressed data
   * @throws IOException if reading the header fails
   */
  public AlpReader(InputStream inputStream) throws IOException {
    this.in = new DataInputStream(inputStream);
    this.totalCount = in.readInt();
  }

  /** Returns the total number of values as declared in the stream header. */
  public int getCount() {
    return totalCount;
  }

  /** Returns true if there are more values to read. */
  public boolean hasNext() {
    return vectorPos < vectorLen || totalRead < totalCount;
  }

  /**
   * Read the next double value.
   *
   * @return the next decompressed double
   * @throws IOException if reading from the stream fails
   * @throws java.util.NoSuchElementException if no more values
   */
  public double next() throws IOException {
    if (vectorPos >= vectorLen) {
      readNextVector();
    }
    return currentVector[vectorPos++];
  }

  /**
   * Read all remaining values into an array.
   *
   * @return array of all decompressed doubles
   * @throws IOException if reading from the stream fails
   */
  public double[] readAll() throws IOException {
    double[] result = new double[totalCount];
    int offset = 0;
    while (offset < totalCount) {
      if (vectorPos >= vectorLen) {
        readNextVector();
      }
      int toCopy = Math.min(vectorLen - vectorPos, totalCount - offset);
      System.arraycopy(currentVector, vectorPos, result, offset, toCopy);
      vectorPos += toCopy;
      offset += toCopy;
    }
    return result;
  }

  private void readNextVector() throws IOException {
    int remaining = totalCount - totalRead;
    if (remaining <= 0) {
      throw new java.util.NoSuchElementException("No more values");
    }
    int vectorSize = Math.min(AlpConstants.VECTOR_SIZE, remaining);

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

    currentVector = new double[vectorSize];
    for (int i = 0; i < vectorSize; i++) {
      currentVector[i] = AlpEncoder.decode(encoded[i], e, f);
    }

    for (int i = 0; i < exceptionCount; i++) {
      int idx = in.readShort() & 0xFFFF;
      long originalBits = in.readLong();
      currentVector[idx] = Double.longBitsToDouble(originalBits);
    }

    vectorPos = 0;
    vectorLen = vectorSize;
    totalRead += vectorSize;
  }

  /** Closes the underlying stream. */
  @Override
  public void close() throws IOException {
    in.close();
  }
}
