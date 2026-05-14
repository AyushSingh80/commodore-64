package com.c64emu.input;

import com.c64emu.bus.Bus;

/**
 * CIA (Complex Interface Adapter) - handles keyboard I/O and timers.
 * CIA1 is at $DC00-$DC0F, mapped to the C64 keyboard matrix (8x8 grid).
 */
public class Cia {
    private final int[] registers = new int[16];
    private Bus bus;

    // Keyboard matrix: 8 rows x 8 columns
    // Each bit represents a key state (0 = pressed, 1 = not pressed)
    private final int[] keyMatrix = new int[8];

    // Timer A
    private int timerALatch;
    private int timerACounter;
    private boolean timerARunning;
    private boolean timerAIrqEnabled;

    // Timer B
    private int timerBLatch;
    private int timerBCounter;
    private boolean timerBRunning;
    private boolean timerBIrqEnabled;

    private boolean irqFlag;

    public Cia() {
        // All keys released (1 = not pressed)
        for (int i = 0; i < 8; i++) {
            keyMatrix[i] = 0xFF;
        }
    }

    public void connectBus(Bus bus) {
        this.bus = bus;
    }

    public int read(int addr) {
        addr &= 0x0F;
        switch (addr) {
            case 0x00: // Port A (keyboard column select / joystick)
                return registers[0x00];
            case 0x01: // Port B (keyboard row read)
                return readKeyboard();
            case 0x04: // Timer A low
                return timerACounter & 0xFF;
            case 0x05: // Timer A high
                return (timerACounter >> 8) & 0xFF;
            case 0x06: // Timer B low
                return timerBCounter & 0xFF;
            case 0x07: // Timer B high
                return (timerBCounter >> 8) & 0xFF;
            case 0x0D: // Interrupt control/status
                int result = irqFlag ? 0x80 : 0x00;
                irqFlag = false; // reading clears
                return result;
            default:
                return registers[addr];
        }
    }

    public void write(int addr, int data) {
        addr &= 0x0F;
        data &= 0xFF;
        registers[addr] = data;

        switch (addr) {
            case 0x00: // Port A (keyboard column select)
                break;
            case 0x04: // Timer A latch low
                timerALatch = (timerALatch & 0xFF00) | data;
                break;
            case 0x05: // Timer A latch high
                timerALatch = (timerALatch & 0x00FF) | (data << 8);
                break;
            case 0x06: // Timer B latch low
                timerBLatch = (timerBLatch & 0xFF00) | data;
                break;
            case 0x07: // Timer B latch high
                timerBLatch = (timerBLatch & 0x00FF) | (data << 8);
                break;
            case 0x0D: // Interrupt control
                if ((data & 0x80) != 0) {
                    // Set bits
                    timerAIrqEnabled |= (data & 0x01) != 0;
                    timerBIrqEnabled |= (data & 0x02) != 0;
                } else {
                    // Clear bits
                    if ((data & 0x01) != 0) timerAIrqEnabled = false;
                    if ((data & 0x02) != 0) timerBIrqEnabled = false;
                }
                break;
            case 0x0E: // Control register A
                timerARunning = (data & 0x01) != 0;
                if ((data & 0x10) != 0) {
                    timerACounter = timerALatch; // force load
                }
                break;
            case 0x0F: // Control register B
                timerBRunning = (data & 0x01) != 0;
                if ((data & 0x10) != 0) {
                    timerBCounter = timerBLatch; // force load
                }
                break;
        }
    }

    /**
     * Clock the CIA timers. Returns true if an IRQ should fire.
     */
    public boolean clock() {
        boolean triggerIrq = false;

        if (timerARunning) {
            timerACounter--;
            if (timerACounter < 0) {
                timerACounter = timerALatch;
                if (timerAIrqEnabled) {
                    irqFlag = true;
                    triggerIrq = true;
                }
            }
        }

        if (timerBRunning) {
            timerBCounter--;
            if (timerBCounter < 0) {
                timerBCounter = timerBLatch;
                if (timerBIrqEnabled) {
                    irqFlag = true;
                    triggerIrq = true;
                }
            }
        }

        return triggerIrq;
    }

    /**
     * Read the keyboard matrix based on the column selection in Port A.
     */
    private int readKeyboard() {
        int columnMask = registers[0x00];
        int result = 0xFF;

        for (int row = 0; row < 8; row++) {
            if ((columnMask & (1 << row)) == 0) {
                // This column is selected (active low)
                result &= keyMatrix[row];
            }
        }

        return result;
    }

    /**
     * Set a key state in the matrix.
     * @param row    matrix row (0-7)
     * @param col    matrix column (0-7)
     * @param pressed true if pressed
     */
    public void setKey(int row, int col, boolean pressed) {
        if (row < 0 || row > 7 || col < 0 || col > 7) return;
        if (pressed) {
            keyMatrix[row] &= ~(1 << col); // 0 = pressed; indexed by row (PA scan), bit = col (PB bit)
        } else {
            keyMatrix[row] |= (1 << col);  // 1 = released
        }
    }

    public void releaseAllKeys() {
        for (int i = 0; i < 8; i++) {
            keyMatrix[i] = 0xFF;
        }
    }
}
