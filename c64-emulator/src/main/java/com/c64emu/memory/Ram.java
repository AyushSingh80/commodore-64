package com.c64emu.memory;

import com.c64emu.bus.Device;

/**
 * 64KB RAM - Simple byte array wrapper with unsigned read support.
 */
public class Ram implements Device {
    private final byte[] data = new byte[65536];

    @Override
    public int read(int addr) {
        return data[addr & 0xFFFF] & 0xFF;
    }

    @Override
    public void write(int addr, int val) {
        data[addr & 0xFFFF] = (byte) val;
    }
}
