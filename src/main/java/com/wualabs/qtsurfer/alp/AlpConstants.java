package com.wualabs.qtsurfer.alp;

/**
 * Constants for the ALP (Adaptive Lossless floating-Point) compression algorithm.
 *
 * <p>Reference: Afroozeh &amp; Boncz, "ALP: Adaptive Lossless floating-Point Compression", ACM
 * SIGMOD 2024.
 */
public final class AlpConstants {

  private AlpConstants() {}

  /** Default vector size for ALP encoding (matches DuckDB/columnar convention). */
  public static final int VECTOR_SIZE = 1024;

  /**
   * Maximum exponent e (power of 10 to multiply). ALP tries e in [0, MAX_EXPONENT] to find a
   * multiplier that makes the value an integer.
   */
  public static final int MAX_EXPONENT = 18;

  /**
   * Maximum factor f (power of 10 to divide). Used when the integer part is very large. ALP tries f
   * in [0, MAX_FACTOR] to keep the encoded integer within 64-bit range.
   */
  public static final int MAX_FACTOR = 10;

  /**
   * Maximum fraction of values allowed as exceptions. If more than this fraction fail the round-trip
   * check, ALP falls back to ALP-RD or stores uncompressed.
   */
  public static final double MAX_EXCEPTION_FRACTION = 0.05;

  /** Powers of 10 as longs. */
  public static final long[] POW10_LONG = new long[MAX_EXPONENT + 1];

  /** Powers of 10 as doubles. */
  public static final double[] POW10_DOUBLE = new double[MAX_EXPONENT + 1];

  /** Reciprocals of powers of 10 (1/10^f) precomputed for the factor range. */
  public static final double[] INV_POW10 = new double[MAX_FACTOR + 1];

  static {
    POW10_LONG[0] = 1L;
    POW10_DOUBLE[0] = 1.0;
    for (int i = 1; i <= MAX_EXPONENT; i++) {
      POW10_LONG[i] = POW10_LONG[i - 1] * 10;
      POW10_DOUBLE[i] = POW10_LONG[i];
    }
    INV_POW10[0] = 1.0;
    for (int i = 1; i <= MAX_FACTOR; i++) {
      INV_POW10[i] = 1.0 / POW10_DOUBLE[i];
    }
  }
}
