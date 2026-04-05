package com.wualabs.qtsurfer.alp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Random;
import org.junit.jupiter.api.Test;

class AlpStreamingTest {

  @Test
  void testCompressToOutputStream() throws Exception {
    double[] values = {65000.17, 65001.28, 64999.33, 65010.00, 64990.55};

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    new AlpCompressor().compress(values, values.length, baos);

    double[] restored = new AlpDecompressor().decompress(baos.toByteArray());
    assertThat(restored).containsExactly(values);
  }

  @Test
  void testDecompressFromInputStream() throws Exception {
    double[] values = {65000.17, 65001.28, 64999.33};
    byte[] compressed = new AlpCompressor().compress(values, values.length);

    double[] restored = new AlpDecompressor().decompress(new ByteArrayInputStream(compressed));
    assertThat(restored).containsExactly(values);
  }

  @Test
  void testWriterWithKnownCount() throws Exception {
    int count = 3000;
    double[] values = generateDecimalData(count);

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (AlpWriter writer = new AlpWriter(baos, count)) {
      for (double v : values) {
        writer.write(v);
      }
    }

    double[] restored = new AlpDecompressor().decompress(baos.toByteArray());
    assertBitExactEqual(values, restored);
  }

  @Test
  void testWriterBulkWrite() throws Exception {
    int count = 5000;
    double[] values = generateDecimalData(count);

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (AlpWriter writer = new AlpWriter(baos, count)) {
      writer.write(values, 0, count);
    }
    assertThat(new AlpDecompressor().decompress(baos.toByteArray()))
        .containsExactly(values);
  }

  @Test
  void testReaderIterative() throws Exception {
    int count = 2500;
    double[] values = generateDecimalData(count);
    byte[] compressed = new AlpCompressor().compress(values, count);

    try (AlpReader reader = new AlpReader(new ByteArrayInputStream(compressed))) {
      assertThat(reader.getCount()).isEqualTo(count);
      for (int i = 0; i < count; i++) {
        assertThat(reader.hasNext()).isTrue();
        assertThat(Double.doubleToRawLongBits(reader.next()))
            .as("value[%d]", i)
            .isEqualTo(Double.doubleToRawLongBits(values[i]));
      }
      assertThat(reader.hasNext()).isFalse();
    }
  }

  @Test
  void testReaderReadAll() throws Exception {
    int count = 4000;
    double[] values = generateDecimalData(count);
    byte[] compressed = new AlpCompressor().compress(values, count);

    try (AlpReader reader = new AlpReader(new ByteArrayInputStream(compressed))) {
      double[] restored = reader.readAll();
      assertBitExactEqual(values, restored);
    }
  }

  @Test
  void testWriterReaderRoundtrip() throws Exception {
    int count = 10_000;
    double[] values = generateDecimalData(count);

    // Write with AlpWriter
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (AlpWriter writer = new AlpWriter(baos, count)) {
      writer.write(values, 0, count);
    }

    // Read with AlpReader
    try (AlpReader reader = new AlpReader(new ByteArrayInputStream(baos.toByteArray()))) {
      double[] restored = reader.readAll();
      assertBitExactEqual(values, restored);
    }

    double ratio = (double) (count * 8) / baos.size();
    System.out.printf("AlpWriter/Reader: %d values, %d bytes, ratio=%.2fx%n",
        count, baos.size(), ratio);
  }

  private static double[] generateDecimalData(int count) {
    double[] values = new double[count];
    Random rng = new Random(42);
    for (int i = 0; i < count; i++) {
      double raw = 65000.0 + Math.sin(i * 0.001) * 500 + rng.nextDouble() * 10;
      values[i] = Math.round(raw * 100.0) / 100.0;
    }
    return values;
  }

  private static void assertBitExactEqual(double[] expected, double[] actual) {
    assertThat(actual).hasSize(expected.length);
    for (int i = 0; i < expected.length; i++) {
      assertThat(Double.doubleToRawLongBits(actual[i]))
          .as("value[%d] expected=%s got=%s", i, expected[i], actual[i])
          .isEqualTo(Double.doubleToRawLongBits(expected[i]));
    }
  }
}
