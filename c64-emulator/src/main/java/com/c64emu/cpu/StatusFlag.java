package com.c64emu.cpu;

/**
 * Status register flags for the 6510 processor.
 * Bit layout: NV-BDIZC
 */
public enum StatusFlag {
    CARRY     (0, 0x01),  // C - Carry
    ZERO      (1, 0x02),  // Z - Zero
    IRQ_DISABLE(2, 0x04), // I - IRQ Disable
    DECIMAL   (3, 0x08),  // D - Decimal Mode
    BREAK     (4, 0x10),  // B - Break
    UNUSED    (5, 0x20),  // - - Always 1
    OVERFLOW  (6, 0x40),  // V - Overflow
    NEGATIVE  (7, 0x80);  // N - Negative

    public final int bit;
    public final int mask;

    StatusFlag(int bit, int mask) {
        this.bit = bit;
        this.mask = mask;
    }
}
