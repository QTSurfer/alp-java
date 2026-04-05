# alp-java

[![CI](https://github.com/QTSurfer/alp-java/actions/workflows/ci.yml/badge.svg)](https://github.com/QTSurfer/alp-java/actions/workflows/ci.yml)
[![JitPack](https://jitpack.io/v/QTSurfer/alp-java.svg)](https://jitpack.io/#QTSurfer/alp-java)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

Pure Java implementation of the **ALP** (Adaptive Lossless floating-Point) compression algorithm.

Based on: Afroozeh & Boncz, *"ALP: Adaptive Lossless floating-Point Compression"*, ACM SIGMOD 2024.
([paper](https://dl.acm.org/doi/10.1145/3626717) · [pdf](https://ir.cwi.nl/pub/33334/33334.pdf))

## Features

- **Lossless** compression of IEEE 754 `double` arrays
- **Zero dependencies** — pure Java, no native libraries
- **Streaming API** — `AlpWriter`/`AlpReader` for incremental I/O on any `OutputStream`/`InputStream`
- Decimal-aware encoding: `value * 10^e / 10^f → int64 → FOR + bit-packing`
- Automatic exception handling for non-decimal-native values
- Vectorized processing (1024-value blocks)
- Java 11+

## Performance

Compression ratios on financial ticker data (BTC/USDT, 2 decimal places):

| Samples | Raw size | Compressed | Ratio |
|---------|----------|------------|-------|
| 1,000 | 8 KB | 1.5 KB | **5.26x** |
| 10,000 | 80 KB | 14.6 KB | **5.46x** |
| 100,000 | 800 KB | 146 KB | **5.46x** |
| 600,000 | 4.8 MB | 879 KB | **5.46x** |

ALP excels with decimal-origin data (prices, sensor readings, financial metrics). For random/scientific doubles, compression is lower (~1.2x) as most values become exceptions.

## Usage

### In-memory

```java
double[] values = {65000.17, 65001.28, 64999.33, 65010.00, 64990.55};

// Compress
byte[] compressed = new AlpCompressor().compress(values, values.length);

// Decompress
double[] restored = new AlpDecompressor().decompress(compressed);
// restored is bit-exact equal to the original values
```

### Streaming — write to any OutputStream

```java
try (AlpWriter writer = new AlpWriter(outputStream, expectedCount)) {
    for (double v : values) {
        writer.write(v);
    }
}
// or bulk: writer.write(values, 0, values.length);
```

### Streaming — read from any InputStream

```java
try (AlpReader reader = new AlpReader(inputStream)) {
    // Iterative
    while (reader.hasNext()) {
        double value = reader.next();
    }

    // Or read all at once
    double[] all = reader.readAll();
}
```

### With OutputStream/InputStream (no streaming state)

```java
// Compress directly to an OutputStream
new AlpCompressor().compress(values, values.length, outputStream);

// Decompress directly from an InputStream
double[] restored = new AlpDecompressor().decompress(inputStream);
```

### Low-level API

```java
// Find optimal encoding parameters
int[] ef = AlpEncoder.findBestExponents(values, values.length, 64);
int e = ef[0], f = ef[1];

// Encode/decode individual values
long encoded = AlpEncoder.encode(65432.17, e, f);  // → 6543217
double decoded = AlpEncoder.decode(encoded, e, f);  // → 65432.17 (bit-exact)
```

## API

| Class | Description |
|-------|-------------|
| `AlpCompressor` | Compress `double[]` to `byte[]` or `OutputStream` |
| `AlpDecompressor` | Decompress from `byte[]` or `InputStream` to `double[]` |
| `AlpWriter` | Streaming writer — `write(double)` incrementally to any `OutputStream` |
| `AlpReader` | Streaming reader — `hasNext()`/`next()` or `readAll()` from any `InputStream` |
| `AlpEncoder` | Low-level encode/decode and parameter selection |
| `BitPacking` | FOR (Frame of Reference) + bit-packing utilities |

## Dependency (JitPack)

### Maven

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>

<dependency>
    <groupId>com.github.qtsurfer</groupId>
    <artifactId>alp-java</artifactId>
    <version>0.1.0</version>
</dependency>
```

### Gradle

```groovy
repositories {
    maven { url 'https://jitpack.io' }
}

dependencies {
    implementation 'com.github.qtsurfer:alp-java:0.1.0'
}
```

## How ALP works

1. **Parameter selection**: Sample values and find the best `(e, f)` pair where `round(value * 10^e / 10^f)` produces a lossless integer encoding for most values
2. **Encoding**: Convert each double to `int64` via decimal scaling
3. **FOR + bit-packing**: Subtract the minimum (Frame of Reference), then pack the deltas using the minimum number of bits
4. **Exceptions**: Values that don't round-trip cleanly are stored separately with their original IEEE 754 bits

## References

- Afroozeh, A. & Boncz, P. (2024). *ALP: Adaptive Lossless floating-Point Compression*. ACM SIGMOD.
- [DuckDB ALP implementation](https://duckdb.org/2024/02/13/announcing-duckdb-0100.html#adaptive-lossless-floating-point-compression-alp) (C++)
- [CWI reference implementation](https://github.com/cwida/ALP) (C++)

## License

Copyright 2026 Wualabs LTD. Apache License 2.0 — see [LICENSE](LICENSE).
