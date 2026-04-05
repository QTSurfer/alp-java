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
}
