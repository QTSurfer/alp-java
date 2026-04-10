package com.wualabs.qtsurfer.alp;

import static com.wualabs.qtsurfer.alp.AlpConstants.*;

/**
 * ALP encoder: converts a vector of doubles into integers via decimal scaling.
 *
 * <p>For each value: {@code encoded = round(value * 10^e / 10^f)}. Values that don't round-trip
 * cleanly are marked as exceptions and stored separately.
 *
 * <p>The best (e, f) pair is chosen by sampling the first values and picking the combination that
 * produces the fewest exceptions.
 */
public final class AlpEncoder {

  private AlpEncoder() {}

  /**
   * Find the best (e, f) parameters for a vector of doubles.
   *
   * <p>Samples up to {@code sampleSize} values from the input and tests all (e, f) combinations,
   * choosing the one with the fewest exceptions (non-round-tripping values).
   *
   * @param values the input double values
   * @param count number of values to consider
   * @param sampleSize maximum number of values to sample for parameter selection
   * @return the best (e, f) pair, or null if no valid combination found
   */
  public static int[] findBestExponents(double[] values, int count, int sampleSize) {
    int n = Math.min(count, sampleSize);
    int bestE = 0;
    int bestF = 0;
    int bestExceptions = Integer.MAX_VALUE;

    for (int e = 0; e <= MAX_EXPONENT; e++) {
      for (int f = 0; f <= Math.min(e, MAX_FACTOR); f++) {
        int exceptions = 0;
        for (int i = 0; i < n; i++) {
          long encoded = encode(values[i], e, f);
          double decoded = decode(encoded, e, f);
          if (Double.doubleToRawLongBits(decoded) != Double.doubleToRawLongBits(values[i])) {
            exceptions++;
          }
        }
        if (exceptions < bestExceptions) {
          bestExceptions = exceptions;
          bestE = e;
          bestF = f;
          if (exceptions == 0) {
            return new int[] {bestE, bestF};
          }
        }
      }
    }
    return new int[] {bestE, bestF};
  }

  /**
   * Encode a double value to a long integer using ALP decimal scaling.
   *
   * @param value the double to encode
   * @param e exponent (multiply by 10^e)
   * @param f factor (divide by 10^f)
   * @return the encoded long integer
   */
  /** Magic number for branchless rounding: 2^51 + 2^52 = 3 * 2^51. */
  private static final double MAGIC = 6755399441055744.0;

  public static long encode(double value, int e, int f) {
    double scaled = value * POW10_DOUBLE[e] * INV_POW10[f];
    return (long) (scaled + MAGIC - MAGIC);
  }

  /**
   * Decode an encoded long integer back to a double.
   *
   * @param encoded the encoded integer
   * @param e exponent
   * @param f factor
   * @return the decoded double
   */
  public static double decode(long encoded, int e, int f) {
    return (double) encoded * POW10_DOUBLE[f] / POW10_DOUBLE[e];
  }

  /**
   * Encode a vector of doubles into longs. Returns the encoded array and populates the exceptions
   * arrays.
   *
   * @param values input doubles
   * @param count number of values
   * @param e exponent
   * @param f factor
   * @param encoded output array for encoded longs (must be at least count-sized)
   * @param exceptionIndices output list of exception positions (indices where round-trip failed)
   * @param exceptionValues output list of original double values for exceptions
   * @return number of exceptions
   */
  public static int encodeVector(
      double[] values,
      int count,
      int e,
      int f,
      long[] encoded,
      int[] exceptionIndices,
      long[] exceptionValues) {
    int exceptionCount = 0;
    for (int i = 0; i < count; i++) {
      encoded[i] = encode(values[i], e, f);
      double decoded = decode(encoded[i], e, f);
      if (Double.doubleToRawLongBits(decoded) != Double.doubleToRawLongBits(values[i])) {
        exceptionIndices[exceptionCount] = i;
        exceptionValues[exceptionCount] = Double.doubleToRawLongBits(values[i]);
        exceptionCount++;
      }
    }
    return exceptionCount;
  }
}
