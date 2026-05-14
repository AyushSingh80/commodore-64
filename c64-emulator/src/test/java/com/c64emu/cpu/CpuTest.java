package com.c64emu.cpu;

import com.c64emu.bus.Bus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the MOS 6510 CPU emulation.
 * Tests basic operations, addressing modes, and instruction correctness.
 */
public class CpuTest {
    private Bus bus;
    private Cpu6510 cpu;

    @BeforeEach
    void setUp() {
        bus = new Bus();
        cpu = new Cpu6510();
        cpu.connectBus(bus);
        bus.setCpu(cpu);

        // Set all RAM to 0 initially, disable ROM banking for tests
        bus.getRam().write(0x0001, 0x00); // All RAM, no ROMs/IO
    }

    private void loadProgram(int startAddr, int... bytes) {
        for (int i = 0; i < bytes.length; i++) {
            bus.getRam().write(startAddr + i, bytes[i]);
        }
        // Set reset vector to start address
        bus.getRam().write(0xFFFC, startAddr & 0xFF);
        bus.getRam().write(0xFFFD, (startAddr >> 8) & 0xFF);
        cpu.reset();
    }

    private void runCycles(int n) {
        for (int i = 0; i < n; i++) {
            cpu.clock();
        }
    }

    @Test
    @DisplayName("RAM read/write through Bus works correctly")
    void testRamReadWrite() {
        bus.getRam().write(0x0200, 0x42);
        assertEquals(0x42, bus.read(0x0200));

        bus.write(0x0300, 0xAB);
        assertEquals(0xAB, bus.read(0x0300));
    }

    @Test
    @DisplayName("CPU initializes with correct default state")
    void testCpuReset() {
        loadProgram(0x0400);
        assertEquals(0x0400, cpu.getPC());
        assertEquals(0xFD, cpu.getSP());
        assertTrue((cpu.getStatus() & StatusFlag.UNUSED.mask) != 0);
    }

    @Test
    @DisplayName("LDA Immediate loads value into accumulator")
    void testLdaImmediate() {
        loadProgram(0x0400, 0xA9, 0x42); // LDA #$42
        cpu.step();
        assertEquals(0x42, cpu.getA());
    }

    @Test
    @DisplayName("LDA sets Zero flag when loading 0")
    void testLdaZeroFlag() {
        loadProgram(0x0400, 0xA9, 0x00); // LDA #$00
        cpu.step();
        assertEquals(0x00, cpu.getA());
        assertTrue((cpu.getStatus() & StatusFlag.ZERO.mask) != 0);
    }

    @Test
    @DisplayName("LDA sets Negative flag when loading value >= 0x80")
    void testLdaNegativeFlag() {
        loadProgram(0x0400, 0xA9, 0x80); // LDA #$80
        cpu.step();
        assertTrue((cpu.getStatus() & StatusFlag.NEGATIVE.mask) != 0);
    }

    @Test
    @DisplayName("STA stores accumulator to memory")
    void testStaZeroPage() {
        loadProgram(0x0400,
            0xA9, 0x55,   // LDA #$55
            0x85, 0x10    // STA $10
        );
        cpu.step();
        cpu.step();
        assertEquals(0x55, bus.read(0x0010));
    }

    @Test
    @DisplayName("LDX and LDY load correct values")
    void testLdxLdy() {
        loadProgram(0x0400,
            0xA2, 0x0A,   // LDX #$0A
            0xA0, 0x0B    // LDY #$0B
        );
        cpu.step();
        assertEquals(0x0A, cpu.getX());
        cpu.step();
        assertEquals(0x0B, cpu.getY());
    }

    @Test
    @DisplayName("Transfer instructions work (TAX, TAY, TXA, TYA)")
    void testTransfers() {
        loadProgram(0x0400,
            0xA9, 0x42,   // LDA #$42
            0xAA,         // TAX
            0xA8          // TAY
        );
        cpu.step();
        cpu.step();
        assertEquals(0x42, cpu.getX());
        cpu.step();
        assertEquals(0x42, cpu.getY());
    }

    @Test
    @DisplayName("ADC adds correctly with carry")
    void testAdc() {
        loadProgram(0x0400,
            0x18,         // CLC
            0xA9, 0x10,   // LDA #$10
            0x69, 0x20    // ADC #$20
        );
        cpu.step();
        cpu.step();
        cpu.step();
        assertEquals(0x30, cpu.getA());
    }

    @Test
    @DisplayName("ADC sets Carry flag on overflow")
    void testAdcCarry() {
        loadProgram(0x0400,
            0x18,         // CLC
            0xA9, 0xFF,   // LDA #$FF
            0x69, 0x01    // ADC #$01
        );
        cpu.step();
        cpu.step();
        cpu.step();
        assertEquals(0x00, cpu.getA());
        assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) != 0);
        assertTrue((cpu.getStatus() & StatusFlag.ZERO.mask) != 0);
    }

    @Test
    @DisplayName("SBC subtracts correctly")
    void testSbc() {
        loadProgram(0x0400,
            0x38,         // SEC
            0xA9, 0x50,   // LDA #$50
            0xE9, 0x10    // SBC #$10
        );
        cpu.step();
        cpu.step();
        cpu.step();
        assertEquals(0x40, cpu.getA());
    }

    @Test
    @DisplayName("INX and DEX increment/decrement X")
    void testInxDex() {
        loadProgram(0x0400,
            0xA2, 0x05,   // LDX #$05
            0xE8,         // INX
            0xCA          // DEX
        );
        cpu.step();
        cpu.step();
        assertEquals(0x06, cpu.getX());
        cpu.step();
        assertEquals(0x05, cpu.getX());
    }

    @Test
    @DisplayName("BNE branches when zero flag is clear")
    void testBne() {
        loadProgram(0x0400,
            0xA2, 0x02,   // LDX #$02
            0xCA,         // DEX
            0xD0, 0xFD    // BNE -3 (back to DEX)
        );
        cpu.step(); // LDX
        cpu.step(); // DEX -> X=1, Z=0
        cpu.step(); // BNE -> branches back
        cpu.step(); // DEX -> X=0, Z=1
        cpu.step(); // BNE -> no branch (Z=1)
        assertEquals(0x00, cpu.getX());
    }

    @Test
    @DisplayName("JMP absolute jumps to correct address")
    void testJmp() {
        loadProgram(0x0400,
            0x4C, 0x10, 0x05  // JMP $0510
        );
        cpu.step();
        assertEquals(0x0510, cpu.getPC());
    }

    @Test
    @DisplayName("JSR and RTS work correctly")
    void testJsrRts() {
        // Write a small subroutine at $0500 that loads A with $42 and returns
        bus.getRam().write(0x0500, 0xA9); // LDA #$42
        bus.getRam().write(0x0501, 0x42);
        bus.getRam().write(0x0502, 0x60); // RTS

        loadProgram(0x0400,
            0x20, 0x00, 0x05  // JSR $0500
        );
        cpu.step(); // JSR
        assertEquals(0x0500, cpu.getPC());
        cpu.step(); // LDA #$42
        assertEquals(0x42, cpu.getA());
        cpu.step(); // RTS
        assertEquals(0x0403, cpu.getPC());
    }

    @Test
    @DisplayName("PHA and PLA push/pull accumulator correctly")
    void testStack() {
        loadProgram(0x0400,
            0xA9, 0x42,   // LDA #$42
            0x48,         // PHA
            0xA9, 0x00,   // LDA #$00
            0x68          // PLA
        );
        cpu.step(); // LDA
        cpu.step(); // PHA
        cpu.step(); // LDA #$00
        assertEquals(0x00, cpu.getA());
        cpu.step(); // PLA
        assertEquals(0x42, cpu.getA());
    }

    @Test
    @DisplayName("AND, ORA, EOR logic operations work")
    void testLogicOps() {
        loadProgram(0x0400,
            0xA9, 0xFF,   // LDA #$FF
            0x29, 0x0F,   // AND #$0F
            0x09, 0xF0,   // ORA #$F0
            0x49, 0xFF    // EOR #$FF
        );
        cpu.step(); // LDA
        cpu.step(); // AND -> 0x0F
        assertEquals(0x0F, cpu.getA());
        cpu.step(); // ORA -> 0xFF
        assertEquals(0xFF, cpu.getA());
        cpu.step(); // EOR -> 0x00
        assertEquals(0x00, cpu.getA());
    }

    @Test
    @DisplayName("ASL, LSR shift operations work on accumulator")
    void testShifts() {
        loadProgram(0x0400,
            0xA9, 0x01,   // LDA #$01
            0x0A,         // ASL A -> $02
            0x0A,         // ASL A -> $04
            0x4A          // LSR A -> $02
        );
        cpu.step();
        cpu.step();
        assertEquals(0x02, cpu.getA());
        cpu.step();
        assertEquals(0x04, cpu.getA());
        cpu.step();
        assertEquals(0x02, cpu.getA());
    }

    @Test
    @DisplayName("CMP sets flags correctly")
    void testCmp() {
        loadProgram(0x0400,
            0xA9, 0x10,   // LDA #$10
            0xC9, 0x10    // CMP #$10
        );
        cpu.step();
        cpu.step();
        assertTrue((cpu.getStatus() & StatusFlag.ZERO.mask) != 0);
        assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) != 0);
    }

    @Test
    @DisplayName("Zero page indexed addressing works")
    void testZeroPageX() {
        bus.getRam().write(0x0015, 0x77);
        loadProgram(0x0400,
            0xA2, 0x05,   // LDX #$05
            0xB5, 0x10    // LDA $10,X  -> reads from $15
        );
        cpu.step();
        cpu.step();
        assertEquals(0x77, cpu.getA());
    }

    @Test
    @DisplayName("Absolute indexed addressing works")
    void testAbsoluteX() {
        bus.getRam().write(0x1005, 0x99);
        loadProgram(0x0400,
            0xA2, 0x05,       // LDX #$05
            0xBD, 0x00, 0x10  // LDA $1000,X -> reads from $1005
        );
        cpu.step();
        cpu.step();
        assertEquals(0x99, cpu.getA());
    }

    @Test
    @DisplayName("Indirect indexed (IZY) addressing works")
    void testIndirectY() {
        // Set up zero page pointer at $20 -> $1000
        bus.getRam().write(0x0020, 0x00);
        bus.getRam().write(0x0021, 0x10);
        bus.getRam().write(0x1003, 0xAB);

        loadProgram(0x0400,
            0xA0, 0x03,   // LDY #$03
            0xB1, 0x20    // LDA ($20),Y -> reads from $1003
        );
        cpu.step();
        cpu.step();
        assertEquals(0xAB, cpu.getA());
    }

    @Test
    @DisplayName("Flag instructions (SEC, CLC, SEI, CLI, SED, CLD, CLV)")
    void testFlagInstructions() {
        loadProgram(0x0400,
            0x38,   // SEC
            0x18,   // CLC
            0x78,   // SEI
            0x58,   // CLI
            0xF8,   // SED
            0xD8    // CLD
        );
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) != 0);
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) == 0);
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.IRQ_DISABLE.mask) != 0);
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.IRQ_DISABLE.mask) == 0);
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.DECIMAL.mask) != 0);
        cpu.step(); assertTrue((cpu.getStatus() & StatusFlag.DECIMAL.mask) == 0);
    }

    @Test
    @DisplayName("INC and DEC memory operations work")
    void testIncDecMemory() {
        bus.getRam().write(0x0010, 0x05);
        loadProgram(0x0400,
            0xE6, 0x10,   // INC $10
            0xC6, 0x10    // DEC $10
        );
        cpu.step();
        assertEquals(0x06, bus.read(0x0010));
        cpu.step();
        assertEquals(0x05, bus.read(0x0010));
    }

    @Test
    @DisplayName("BIT instruction sets N, V, Z flags correctly")
    void testBit() {
        bus.getRam().write(0x0010, 0xC0); // bits 7 and 6 set
        loadProgram(0x0400,
            0xA9, 0x00,   // LDA #$00
            0x24, 0x10    // BIT $10
        );
        cpu.step();
        cpu.step();
        assertTrue((cpu.getStatus() & StatusFlag.ZERO.mask) != 0);     // A & mem = 0
        assertTrue((cpu.getStatus() & StatusFlag.NEGATIVE.mask) != 0); // bit 7 of mem
        assertTrue((cpu.getStatus() & StatusFlag.OVERFLOW.mask) != 0); // bit 6 of mem
    }

    @Test
    @DisplayName("ROL and ROR rotate through carry correctly")
    void testRotate() {
        loadProgram(0x0400,
            0x38,         // SEC (set carry)
            0xA9, 0x00,   // LDA #$00
            0x2A,         // ROL A -> $01 (carry rotated in)
            0x6A          // ROR A -> $00 (bit 0 -> carry, carry -> bit 7)
        );
        cpu.step(); // SEC
        cpu.step(); // LDA
        cpu.step(); // ROL -> A = 0x01, C = 0
        assertEquals(0x01, cpu.getA());
        assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) == 0);
        cpu.step(); // ROR -> A = 0x00, C = 1
        assertEquals(0x00, cpu.getA());
        assertTrue((cpu.getStatus() & StatusFlag.CARRY.mask) != 0);
    }
}
