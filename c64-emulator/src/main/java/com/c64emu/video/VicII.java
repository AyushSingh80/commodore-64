package com.c64emu.video;

import com.c64emu.bus.Bus;

/**
 * VIC-II (Video Interface Chip) - manages the C64 display.
 * Handles character mode rendering, raster interrupts, and color.
 */
public class VicII {
    private final int[] registers = new int[64];
    private Bus bus;

    // PAL timing constants
    public static final int LINES_PER_FRAME = 312;
    public static final int CYCLES_PER_LINE = 63;
    public static final int CYCLES_PER_FRAME = LINES_PER_FRAME * CYCLES_PER_LINE; // 19656

    // Display area
    public static final int SCREEN_WIDTH = 320;
    public static final int SCREEN_HEIGHT = 200;
    public static final int VISIBLE_WIDTH = 403;
    public static final int VISIBLE_HEIGHT = 284;

    // C64 color palette (ARGB)
    public static final int[] PALETTE = {
        0xFF000000, // 0  Black
        0xFFFFFFFF, // 1  White
        0xFF880000, // 2  Red
        0xFFAAFFEE, // 3  Cyan
        0xFFCC44CC, // 4  Purple
        0xFF00CC55, // 5  Green
        0xFF0000AA, // 6  Blue
        0xFFEEEE77, // 7  Yellow
        0xFFDD8855, // 8  Orange
        0xFF664400, // 9  Brown
        0xFFFF7777, // 10 Light Red
        0xFF333333, // 11 Dark Grey
        0xFF777777, // 12 Grey
        0xFFAAFF66, // 13 Light Green
        0xFF0088FF, // 14 Light Blue
        0xFFBBBBBB  // 15 Light Grey
    };

    private int rasterLine;
    private int rasterCycle;
    private boolean rasterInterruptEnabled;
    private int rasterInterruptLine;
    private boolean irqFlag;

    private int[] screenBuffer;

    public VicII() {
        screenBuffer = new int[VISIBLE_WIDTH * VISIBLE_HEIGHT];
        rasterLine = 0;
        rasterCycle = 0;
    }

    public void connectBus(Bus bus) {
        this.bus = bus;
    }

    public int read(int addr) {
        addr &= 0x3F;
        switch (addr) {
            case 0x11: // Control register 1
                return (registers[0x11] & 0x7F) | ((rasterLine & 0x100) >> 1);
            case 0x12: // Raster counter
                return rasterLine & 0xFF;
            case 0x19: // Interrupt register
                return irqFlag ? 0x81 : 0x00;
            case 0x1A: // Interrupt enable
                return registers[0x1A];
            default:
                return registers[addr];
        }
    }

    public void write(int addr, int data) {
        addr &= 0x3F;
        data &= 0xFF;
        registers[addr] = data;

        switch (addr) {
            case 0x11:
                rasterInterruptLine = (rasterInterruptLine & 0xFF) | ((data & 0x80) << 1);
                break;
            case 0x12:
                rasterInterruptLine = (rasterInterruptLine & 0x100) | data;
                break;
            case 0x19:
                // Acknowledge interrupt by writing 1
                if ((data & 0x01) != 0) irqFlag = false;
                break;
            case 0x1A:
                rasterInterruptEnabled = (data & 0x01) != 0;
                break;
        }
    }

    /**
     * Clock the VIC-II by one cycle.
     * Returns true if a raster IRQ should be triggered.
     */
    public boolean clock() {
        boolean triggerIrq = false;

        // Render pixel if in visible area
        if (rasterLine >= 14 && rasterLine < 14 + VISIBLE_HEIGHT
                && rasterCycle >= 0 && rasterCycle < VISIBLE_WIDTH / 8 + 12) {
            renderCycle();
        }

        rasterCycle++;
        if (rasterCycle >= CYCLES_PER_LINE) {
            rasterCycle = 0;
            rasterLine++;
            if (rasterLine >= LINES_PER_FRAME) {
                rasterLine = 0;
            }
            // Check raster interrupt
            if (rasterInterruptEnabled && rasterLine == rasterInterruptLine) {
                irqFlag = true;
                triggerIrq = true;
            }
        }

        return triggerIrq;
    }

    private void renderCycle() {
        if (bus == null) return;

        int visibleY = rasterLine - 14;
        if (visibleY < 0 || visibleY >= VISIBLE_HEIGHT) return;

        // Character mode rendering
        int screenY = rasterLine - 51; // first visible character line
        if (screenY < 0 || screenY >= SCREEN_HEIGHT) {
            // Border area - fill with border color
            int borderColor = PALETTE[registers[0x20] & 0x0F];
            int baseX = (rasterCycle - 12) * 8;
            for (int px = 0; px < 8; px++) {
                int x = baseX + px;
                if (x >= 0 && x < VISIBLE_WIDTH) {
                    screenBuffer[visibleY * VISIBLE_WIDTH + x] = borderColor;
                }
            }
            return;
        }

        int charRow = screenY / 8;
        int charLine = screenY % 8;
        int baseX = (rasterCycle - 12) * 8;
        int screenX = baseX - 42; // first visible character pixel

        if (screenX < 0 || screenX >= SCREEN_WIDTH) {
            // Border
            int borderColor = PALETTE[registers[0x20] & 0x0F];
            for (int px = 0; px < 8; px++) {
                int x = baseX + px;
                if (x >= 0 && x < VISIBLE_WIDTH) {
                    screenBuffer[visibleY * VISIBLE_WIDTH + x] = borderColor;
                }
            }
            return;
        }

        int charCol = screenX / 8;
        if (charCol < 0 || charCol >= 40) return;

        // Screen RAM base at $0400
        int screenAddr = 0x0400 + charRow * 40 + charCol;
        int charCode = bus.getRam().read(screenAddr);
        int colorByte = bus.getRam().read(0xD800 + charRow * 40 + charCol);

        // Character ROM data
        int charDataAddr = charCode * 8 + charLine;
        int charData = 0;
        // Read from char ROM via bus
        // CharROM is at $D000 in the character ROM mapping
        if (bus != null) {
            // Temporarily read char data - we access charRom directly through the render path
            charData = readCharRom(charDataAddr);
        }

        int bgColor = PALETTE[registers[0x21] & 0x0F];
        int fgColor = PALETTE[colorByte & 0x0F];

        for (int px = 0; px < 8; px++) {
            int x = baseX + px;
            if (x >= 0 && x < VISIBLE_WIDTH) {
                boolean bit = ((charData >> (7 - px)) & 1) != 0;
                screenBuffer[visibleY * VISIBLE_WIDTH + x] = bit ? fgColor : bgColor;
            }
        }
    }

    private int readCharRom(int addr) {
        // The VIC always reads the char ROM directly (not through banking)
        // We need to read from char ROM for character data
        if (bus != null) {
            // Save and restore bank config to read char ROM
            int savedPort = bus.getRam().read(0x0001);
            bus.getRam().write(0x0001, savedPort & ~0x04); // switch to char ROM
            int data = bus.read(0xD000 + addr);
            bus.getRam().write(0x0001, savedPort); // restore
            return data;
        }
        return 0;
    }

    public int[] getScreenBuffer() {
        return screenBuffer;
    }

    public int getRasterLine() {
        return rasterLine;
    }

    public boolean isFrameComplete() {
        return rasterLine == 0 && rasterCycle == 0;
    }
}
