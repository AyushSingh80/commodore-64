package com.c64emu.bus;

/**
 * Interface for connectable hardware devices on the C64 system bus.
 */
public interface Device {
    int read(int addr);
    void write(int addr, int data);
}
