package com.wualabs.qtsurfer.alp;

/**
 * Encoding parameters for an ALP-compressed vector.
 */
public final class AlpParameters {

    /** e: multiply by 10^e to convert doubles to integers. */
    public final int exponent;

    /** f: divide by 10^f to keep integers in range. */
    public final int factor;

    /** Number of bits for the FOR-encoded integers (after subtracting the frame). */
    public final int bitWidth;

    /** The minimum encoded integer (Frame of Reference). */
    public final long frame;

    public AlpParameters(int exponent, int factor, int bitWidth, long frame) {
        this.exponent = exponent;
        this.factor = factor;
        this.bitWidth = bitWidth;
        this.frame = frame;
    }
}
