package com.c64emu.memory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Read-Only Memory. Loads binary data from a file and provides read access.
 */
public class Rom {
    private byte[] data;

    public Rom() {
        this.data = new byte[0];
    }

    public Rom(int size) {
        this.data = new byte[size];
    }

    public void load(String path) throws IOException {
        this.data = Files.readAllBytes(Path.of(path));
    }

    public void load(InputStream is) throws IOException {
        this.data = is.readAllBytes();
    }

    public void setData(byte[] data) {
        this.data = data;
    }

    public int read(int addr) {
        if (addr < 0 || addr >= data.length) {
            return 0;
        }
        return data[addr] & 0xFF;
    }

    public int size() {
        return data.length;
    }

    public boolean isLoaded() {
        return data.length > 0;
    }
}
