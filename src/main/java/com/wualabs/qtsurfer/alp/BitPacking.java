package com.wualabs.qtsurfer.alp;

/**
 * Bit-packing utilities for encoding/decoding arrays of integers using a fixed bit width.
 *
 * <p>Values are packed tightly into a byte array: each value uses exactly {@code bitWidth} bits,
 * with no padding between values. The byte order is little-endian within each packed word.
 */
public final class BitPacking {

  private BitPacking() {}

  /**
   * Compute the minimum number of bits required to represent all values in the array after
   * subtracting the frame (minimum value).
   *
   * @param values the encoded longs
   * @param count number of values
   * @param frame the minimum value (Frame of Reference)
   * @return bit width (0 if all values are equal)
   */
  public static int computeBitWidth(long[] values, int count, long frame) {
    long maxDelta = 0;
    for (int i = 0; i < count; i++) {
      // frame is the array minimum, so value - frame is a non-negative magnitude — but when the
      // span exceeds Long.MAX_VALUE the subtraction overflows into a negative-looking long. Compare
      // (and carry maxDelta) as UNSIGNED: a signed '>' would treat that wrapped delta as smaller
      // than 0 and drop it, under-reporting the width and silently truncating the widest values.
      long delta = values[i] - frame;
      if (Long.compareUnsigned(delta, maxDelta) > 0) {
        maxDelta = delta;
      }
    }
    if (maxDelta == 0) return 0;
    // numberOfLeadingZeros already treats the bits as unsigned, so a full-64-bit maxDelta yields 64.
    return 64 - Long.numberOfLeadingZeros(maxDelta);
  }

  /**
   * Find the minimum value in the array (used as Frame of Reference).
   *
   * @param values the encoded longs
   * @param count number of values
   * @return the minimum value
   */
  public static long findFrame(long[] values, int count) {
    long min = Long.MAX_VALUE;
    for (int i = 0; i < count; i++) {
      if (values[i] < min) {
        min = values[i];
      }
    }
    return min;
  }

  /**
   * Pack values into a byte array using fixed bit width after subtracting the frame.
   *
   * @param values input values
   * @param count number of values
   * @param frame Frame of Reference (subtracted from each value)
   * @param bitWidth bits per value
   * @return packed byte array
   */
  public static byte[] pack(long[] values, int count, long frame, int bitWidth) {
    if (bitWidth == 0) {
      return new byte[0]; // all values are identical
    }
    int totalBits = count * bitWidth;
    int totalBytes = (totalBits + 7) / 8;
    byte[] packed = new byte[totalBytes];

    long mask = (bitWidth == 64) ? -1L : (1L << bitWidth) - 1;
    // The 32-wide fast path assembles each value inside a single 64-bit word, which only holds a
    // value while bitOffset + bitWidth <= 64. Since bitOffset can be up to 7, that guarantee holds
    // only for bitWidth <= MAX_FAST_BITWIDTH (56); beyond that a value straddles a 9th byte and the
    // word-aligned write drops its high bits (long shift overflow), corrupting the data at rest.
    // Wider values fall back to the byte-accurate path, which is correct for any width up to 64.
    int fullGroups = (bitWidth <= MAX_FAST_BITWIDTH) ? count / GROUP_SIZE : 0;
    int remainder = count - fullGroups * GROUP_SIZE;

    int bitPos = 0;
    int inIdx = 0;
    for (int g = 0; g < fullGroups; g++) {
      packGroup32(packed, bitPos, bitWidth, mask, frame, values, inIdx);
      bitPos += GROUP_SIZE * bitWidth;
      inIdx += GROUP_SIZE;
    }

    // Remainder (and every value when bitWidth exceeds the fast-path limit)
    for (int i = 0; i < remainder; i++) {
      writeBits(packed, bitPos, (values[inIdx + i] - frame) & mask, bitWidth);
      bitPos += bitWidth;
    }
    return packed;
  }

  private static void packGroup32(byte[] buf, int bitPos, int bitWidth, long mask,
                                   long frame, long[] values, int inIdx) {
    for (int i = 0; i < GROUP_SIZE; i++) {
      long delta = (values[inIdx + i] - frame) & mask;
      int byteIdx = bitPos / 8;
      int bitOffset = bitPos % 8;

      // Write delta into the byte array using word-aligned writes
      long shifted = delta << bitOffset;
      int bytesNeeded = (bitOffset + bitWidth + 7) / 8;
      for (int b = 0; b < bytesNeeded && byteIdx + b < buf.length; b++) {
        buf[byteIdx + b] |= (byte) (shifted >>> (b * 8));
      }

      bitPos += bitWidth;
    }
  }

  /**
   * Unpack values from a packed byte array.
   *
   * @param packed the packed byte array
   * @param count number of values to unpack
   * @param frame Frame of Reference (added to each unpacked delta)
   * @param bitWidth bits per value
   * @param output output array for unpacked values (must be at least count-sized)
   */
  private static final int GROUP_SIZE = 32;

  /**
   * Largest bit width the 32-wide word-aligned fast path can handle correctly. Its inner loop reads a
   * single 64-bit word per value, which fully contains a value only while bitOffset + bitWidth &lt;=
   * 64; with bitOffset up to 7 that caps the width at 56. Wider values must use the byte-accurate
   * path ({@link #writeBits}/{@link #readBits}).
   */
  private static final int MAX_FAST_BITWIDTH = 56;

  public static void unpack(byte[] packed, int count, long frame, int bitWidth, long[] output) {
    if (bitWidth == 0) {
      java.util.Arrays.fill(output, 0, count, frame);
      return;
    }

    long mask = (bitWidth == 64) ? -1L : (1L << bitWidth) - 1;
    // See pack(): the group fast path is only correct up to MAX_FAST_BITWIDTH; wider values are
    // decoded value-by-value with the byte-accurate reader that mirrors writeBits().
    int fullGroups = (bitWidth <= MAX_FAST_BITWIDTH) ? count / GROUP_SIZE : 0;
    int remainder = count - fullGroups * GROUP_SIZE;

    // Process full groups of 32 — branchless inner loop, no per-value divisions
    int bitPos = 0;
    int outIdx = 0;
    for (int g = 0; g < fullGroups; g++) {
      unpackGroup32(packed, bitPos, bitWidth, mask, frame, output, outIdx);
      bitPos += GROUP_SIZE * bitWidth;
      outIdx += GROUP_SIZE;
    }

    // Remainder (< 32 values, or every value when bitWidth exceeds the fast-path limit)
    for (int i = 0; i < remainder; i++) {
      output[outIdx + i] = frame + readBits(packed, bitPos, bitWidth);
      bitPos += bitWidth;
    }
  }

  /**
   * Unpack exactly 32 values starting at the given bit position.
   * Reads from a word-aligned view of the packed bytes to minimize byte-level operations.
   */
  private static void unpackGroup32(byte[] packed, int bitPos, int bitWidth, long mask,
                                     long frame, long[] output, int outIdx) {
    for (int i = 0; i < GROUP_SIZE; i++) {
      int byteIdx = bitPos / 8;
      int bitOffset = bitPos % 8;

      // Read 8 bytes (64 bits) from the byte position — covers any bitWidth up to 56
      long raw = 0;
      int bytesAvail = Math.min(8, packed.length - byteIdx);
      for (int b = 0; b < bytesAvail; b++) {
        raw |= (long) (packed[byteIdx + b] & 0xFF) << (b * 8);
      }

      output[outIdx + i] = frame + ((raw >>> bitOffset) & mask);
      bitPos += bitWidth;
    }
  }

  private static void writeBits(byte[] buf, int bitPos, long value, int bitWidth) {
    long mask = (bitWidth == 64) ? -1L : (1L << bitWidth) - 1;
    value &= mask;
    int byteIdx = bitPos / 8;
    int bitOffset = bitPos % 8;

    // Write up to 9 bytes (64 bits + 7 bit offset)
    int bitsRemaining = bitWidth;
    while (bitsRemaining > 0) {
      int bitsToWrite = Math.min(8 - bitOffset, bitsRemaining);
      int byteMask = ((1 << bitsToWrite) - 1) << bitOffset;
      buf[byteIdx] = (byte) ((buf[byteIdx] & ~byteMask) | ((value << bitOffset) & byteMask));
      value >>>= bitsToWrite;
      bitsRemaining -= bitsToWrite;
      bitOffset = 0;
      byteIdx++;
    }
  }

  private static long readBits(byte[] buf, int bitPos, int bitWidth) {
    int byteIdx = bitPos / 8;
    int bitOffset = bitPos % 8;

    long result = 0;
    int bitsRead = 0;
    while (bitsRead < bitWidth) {
      int bitsToRead = Math.min(8 - bitOffset, bitWidth - bitsRead);
      int byteMask = (1 << bitsToRead) - 1;
      result |= (long) ((buf[byteIdx] >>> bitOffset) & byteMask) << bitsRead;
      bitsRead += bitsToRead;
      bitOffset = 0;
      byteIdx++;
    }
    return result;
  }
}
