package com.wualabs.qtsurfer.alp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import org.junit.jupiter.api.Test;

class AlpRoundtripTest {

  @Test
  void testEncoderDecoder() {
    double value = 65432.17;
    int e = 2, f = 0;
    long encoded = AlpEncoder.encode(value, e, f);
    assertThat(encoded).isEqualTo(6543217L);
    double decoded = AlpEncoder.decode(encoded, e, f);
    assertThat(decoded).isEqualTo(value);
  }

  @Test
  void testFindBestExponents() {
    double[] values = {65000.17, 65001.28, 64999.33, 65010.00, 64990.55};
    int[] ef = AlpEncoder.findBestExponents(values, values.length, values.length);
    assertThat(ef[0]).isGreaterThanOrEqualTo(2); // at least 2 decimal places
    System.out.println("Best e=" + ef[0] + " f=" + ef[1]);

    // Verify all values round-trip with these parameters
    for (double v : values) {
      long enc = AlpEncoder.encode(v, ef[0], ef[1]);
      double dec = AlpEncoder.decode(enc, ef[0], ef[1]);
      assertThat(Double.doubleToRawLongBits(dec)).as("round-trip for %s", v)
          .isEqualTo(Double.doubleToRawLongBits(v));
    }
  }

  @Test
  void testBitPacking() {
    long[] values = {10, 20, 15, 30, 5};
    long frame = 5;
    int bitWidth = BitPacking.computeBitWidth(values, values.length, frame);
    assertThat(bitWidth).isEqualTo(5); // max delta = 25, needs 5 bits

    byte[] packed = BitPacking.pack(values, values.length, frame, bitWidth);
    long[] unpacked = new long[values.length];
    BitPacking.unpack(packed, values.length, frame, bitWidth, unpacked);

    assertThat(unpacked).containsExactly(values);
  }

  @Test
  void testBitPackingZeroWidth() {
    long[] values = {42, 42, 42};
    long frame = 42;
    int bitWidth = BitPacking.computeBitWidth(values, values.length, frame);
    assertThat(bitWidth).isEqualTo(0);

    byte[] packed = BitPacking.pack(values, values.length, frame, bitWidth);
    assertThat(packed).isEmpty();

    long[] unpacked = new long[values.length];
    BitPacking.unpack(packed, values.length, frame, bitWidth, unpacked);
    assertThat(unpacked).containsExactly(values);
  }

  @Test
  void testCompressDecompressDecimalData() {
    int count = 10_000;
    double[] values = new double[count];
    Random rng = new Random(42);
    for (int i = 0; i < count; i++) {
      double raw = 65000.0 + Math.sin(i * 0.001) * 500 + rng.nextDouble() * 10;
      values[i] = Math.round(raw * 100.0) / 100.0;
    }

    AlpCompressor compressor = new AlpCompressor();
    byte[] compressed = compressor.compress(values, count);

    double ratio = (double) (count * 8) / compressed.length;
    System.out.printf(
        "ALP: %d values, raw=%d bytes, compressed=%d bytes, ratio=%.2fx%n",
        count, count * 8, compressed.length, ratio);

    AlpDecompressor decompressor = new AlpDecompressor();
    double[] decompressed = decompressor.decompress(compressed);

    assertThat(decompressed).hasSize(count);
    for (int i = 0; i < count; i++) {
      assertThat(Double.doubleToRawLongBits(decompressed[i]))
          .as("value[%d] expected=%s got=%s", i, values[i], decompressed[i])
          .isEqualTo(Double.doubleToRawLongBits(values[i]));
    }
  }

  @Test
  void testCompressDecompressRandomData() {
    int count = 5_000;
    double[] values = new double[count];
    Random rng = new Random(123);
    for (int i = 0; i < count; i++) {
      values[i] = 65000.0 + Math.sin(i * 0.001) * 500 + rng.nextDouble() * 10;
    }

    AlpCompressor compressor = new AlpCompressor();
    byte[] compressed = compressor.compress(values, count);

    double ratio = (double) (count * 8) / compressed.length;
    System.out.printf(
        "ALP (random): %d values, raw=%d bytes, compressed=%d bytes, ratio=%.2fx%n",
        count, count * 8, compressed.length, ratio);

    AlpDecompressor decompressor = new AlpDecompressor();
    double[] decompressed = decompressor.decompress(compressed);

    assertThat(decompressed).hasSize(count);
    for (int i = 0; i < count; i++) {
      assertThat(Double.doubleToRawLongBits(decompressed[i]))
          .as("value[%d]", i)
          .isEqualTo(Double.doubleToRawLongBits(values[i]));
    }
  }

  @Test
  void testEdgeCases() {
    double[] values = {0.0, -0.0, Double.MAX_VALUE, Double.MIN_VALUE, 1.0, -1.0, 42.0};

    AlpCompressor compressor = new AlpCompressor();
    byte[] compressed = compressor.compress(values, values.length);

    AlpDecompressor decompressor = new AlpDecompressor();
    double[] decompressed = decompressor.decompress(compressed);

    assertThat(decompressed).hasSize(values.length);
    for (int i = 0; i < values.length; i++) {
      assertThat(Double.doubleToRawLongBits(decompressed[i]))
          .as("value[%d] expected=%s got=%s", i, values[i], decompressed[i])
          .isEqualTo(Double.doubleToRawLongBits(values[i]));
    }
  }

  /**
   * Regression: the 32-wide word-aligned fast path in {@link BitPacking} silently dropped the high
   * bits of any value with {@code bitWidth > 56} (a value straddled a 9th byte the fast path never
   * touched), corrupting the packed bytes at write time. {@code n > GROUP_SIZE} so the group path is
   * exercised. Must round-trip losslessly at every bit width.
   */
  @Test
  void bitPackingIsLosslessForEveryBitWidth() {
    int n = 60;
    for (int bitWidth = 1; bitWidth <= 64; bitWidth++) {
      long span = (bitWidth >= 63) ? Long.MAX_VALUE : (1L << bitWidth) - 1;
      long[] values = new long[n];
      for (int i = 0; i < n; i++) {
        values[i] = (i % 2 == 0) ? 0L : span - (i * 1234567L & span);
      }
      long frame = BitPacking.findFrame(values, n);
      int actualWidth = BitPacking.computeBitWidth(values, n, frame);
      byte[] packed = BitPacking.pack(values, n, frame, actualWidth);
      long[] out = new long[n];
      BitPacking.unpack(packed, n, frame, actualWidth, out);
      assertThat(out).as("round-trip at bitWidth=%d", actualWidth).containsExactly(values);
    }
  }

  /**
   * Regression at the ALP level: high-precision values force a large exponent, which pushes the
   * FOR-encoded integers past 56 bits (bitWidth 61 for this input). Before the fix this corrupted
   * ~1/3 of the vector by an order of magnitude. Must be bit-exact lossless.
   */
  @Test
  void compressIsLosslessWhenExponentForcesWideBitWidth() {
    int n = 64;
    double[] values = new double[n];
    for (int i = 0; i < n; i++) {
      values[i] = 63000.0 + i * 270.0 + ((i * 2654435761L) >>> 8 & 0x1FFFFFL) * 1e-13;
    }
    byte[] compressed = new AlpCompressor().compress(values, n);
    double[] decompressed = new AlpDecompressor().decompress(compressed);

    assertThat(decompressed).hasSize(n);
    for (int i = 0; i < n; i++) {
      assertThat(Double.doubleToRawLongBits(decompressed[i]))
          .as("value[%d] in=%s out=%s", i, values[i], decompressed[i])
          .isEqualTo(Double.doubleToRawLongBits(values[i]));
    }
  }

  /**
   * Pins the full-width path directly: pack/unpack at an explicit bitWidth of 64. The width sweep
   * above tops out at 63 (frame 0 + non-negative longs can never force width 64), so without this
   * the byte-accurate fallback is never exercised at its widest. Full 64-bit patterns must
   * round-trip losslessly.
   */
  @Test
  void bitPackingIsLosslessAtExplicitWidth64() {
    int n = 60;
    long[] values = new long[n];
    for (int i = 0; i < n; i++) {
      values[i] = (i % 2 == 0) ? 0x8000000000000000L + i : 0x7FFFFFFFFFFFFFFFL - i;
    }
    long frame = 0L; // deltas == raw values → full-range 64-bit patterns
    byte[] packed = BitPacking.pack(values, n, frame, 64);
    long[] out = new long[n];
    BitPacking.unpack(packed, n, frame, 64, out);
    assertThat(out).containsExactly(values);
  }

  /**
   * Regression: {@link BitPacking#computeBitWidth} carried its running max with a SIGNED compare, so
   * a frame→max span wider than {@code Long.MAX_VALUE} overflowed each delta to a negative-looking
   * long that was dropped — the method returned 0 (or an under-count), packing emitted an empty/short
   * buffer and every value decoded back as the frame. With the unsigned compare the width is 64 and
   * the round-trip is lossless.
   */
  @Test
  void computeBitWidthIsUnsignedForSpansWiderThanLongMax() {
    long[] values = {Long.MIN_VALUE, 0L, Long.MAX_VALUE};
    int n = values.length;
    long frame = BitPacking.findFrame(values, n);
    int bitWidth = BitPacking.computeBitWidth(values, n, frame);
    assertThat(bitWidth).as("span 2^64-1 needs the full width").isEqualTo(64);

    byte[] packed = BitPacking.pack(values, n, frame, bitWidth);
    long[] out = new long[n];
    BitPacking.unpack(packed, n, frame, bitWidth, out);
    assertThat(out).as("lossless across a full-range span").containsExactly(values);
  }
}
