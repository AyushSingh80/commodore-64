package com.c64emu.bus;

import com.c64emu.cpu.Cpu6510;
import com.c64emu.memory.Ram;
import com.c64emu.memory.Rom;
import com.c64emu.video.VicII;
import com.c64emu.input.Cia;

/**
 * Central system bus implementing the C64 memory map with PLA banking logic.
 * Manages communication between CPU, RAM, ROMs, VIC-II, and CIA.
 */
public class Bus {
    private Cpu6510 cpu;
    private final Ram ram;
    private Rom basicRom;
    private Rom kernalRom;
    private Rom charRom;
    private VicII vic;
    private Cia cia;

    public Bus() {
        this.ram = new Ram();
        // Initialize CPU port: default bank configuration (all ROMs visible)
        // $0000 = data direction, $0001 = port value
        ram.write(0x0000, 0x2F); // direction: bits 0-5 output
        ram.write(0x0001, 0x37); // default: all ROMs + I/O visible
    }

    public void setCpu(Cpu6510 cpu) {
        this.cpu = cpu;
    }

    public void setBasicRom(Rom basicRom) {
        this.basicRom = basicRom;
    }

    public void setKernalRom(Rom kernalRom) {
        this.kernalRom = kernalRom;
    }

    public void setCharRom(Rom charRom) {
        this.charRom = charRom;
    }

    public void setVic(VicII vic) {
        this.vic = vic;
    }

    public void setCia(Cia cia) {
        this.cia = cia;
    }

    public Ram getRam() {
        return ram;
    }

    /**
     * Read a byte from the memory map using PLA banking logic.
     * The bottom 3 bits of $0001 determine which devices are visible.
     */
    public int read(int addr) {
        addr &= 0xFFFF;

        // CPU port registers
        if (addr == 0x0000 || addr == 0x0001) {
            return ram.read(addr);
        }

        int bankConfig = ram.read(0x0001) & 0x07;

        // $A000-$BFFF: BASIC ROM or RAM
        if (addr >= 0xA000 && addr <= 0xBFFF) {
            if ((bankConfig & 0x03) == 0x03 && basicRom != null && basicRom.isLoaded()) {
                return basicRom.read(addr - 0xA000);
            }
            return ram.read(addr);
        }

        // $D000-$DFFF: I/O, Char ROM, or RAM
        if (addr >= 0xD000 && addr <= 0xDFFF) {
            if ((bankConfig & 0x04) == 0 && (bankConfig & 0x03) != 0) {
                // Char ROM visible
                if (charRom != null && charRom.isLoaded()) {
                    return charRom.read(addr - 0xD000);
                }
                return ram.read(addr);
            }
            if ((bankConfig & 0x04) != 0) {
                // I/O area
                if (addr >= 0xD000 && addr <= 0xD3FF) {
                    return (vic != null) ? vic.read(addr & 0x3F) : 0;
                }
                if (addr >= 0xD800 && addr <= 0xDBFF) {
                    // Color RAM
                    return ram.read(addr);
                }
                if (addr >= 0xDC00 && addr <= 0xDCFF) {
                    return (cia != null) ? cia.read(addr & 0x0F) : 0;
                }
                if (addr >= 0xDD00 && addr <= 0xDDFF) {
                    // CIA2 - stub for now
                    return 0;
                }
                return ram.read(addr);
            }
            // All RAM
            return ram.read(addr);
        }

        // $E000-$FFFF: Kernal ROM or RAM
        if (addr >= 0xE000 && addr <= 0xFFFF) {
            if ((bankConfig & 0x02) != 0 && kernalRom != null && kernalRom.isLoaded()) {
                return kernalRom.read(addr - 0xE000);
            }
            return ram.read(addr);
        }

        // Everything else: plain RAM
        return ram.read(addr);
    }

    /**
     * Write a byte. Writes always go to RAM (ROMs are read-only),
     * but I/O area writes are routed to devices.
     */
    public void write(int addr, int data) {
        addr &= 0xFFFF;

        // CPU port registers
        if (addr == 0x0000 || addr == 0x0001) {
            ram.write(addr, data);
            return;
        }

        int bankConfig = ram.read(0x0001) & 0x07;

        // $D000-$DFFF: I/O writes go to devices
        if (addr >= 0xD000 && addr <= 0xDFFF && (bankConfig & 0x04) != 0) {
            if (addr >= 0xD000 && addr <= 0xD3FF) {
                if (vic != null) vic.write(addr & 0x3F, data);
                return;
            }
            if (addr >= 0xD800 && addr <= 0xDBFF) {
                // Color RAM
                ram.write(addr, data & 0x0F);
                return;
            }
            if (addr >= 0xDC00 && addr <= 0xDCFF) {
                if (cia != null) cia.write(addr & 0x0F, data);
                return;
            }
            if (addr >= 0xDD00 && addr <= 0xDDFF) {
                // CIA2 - stub
                return;
            }
            ram.write(addr, data);
            return;
        }

        // All other writes go to RAM (including under ROM)
        ram.write(addr, data);
    }
}
