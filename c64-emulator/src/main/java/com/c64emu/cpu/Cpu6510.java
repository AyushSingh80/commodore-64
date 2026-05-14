package com.c64emu.cpu;

import com.c64emu.bus.Bus;

/**
 * MOS 6510 CPU emulation - the heart of the Commodore 64.
 * Implements all 56 official 6502 instructions with all addressing modes.
 */
public class Cpu6510 {
    // Registers
    private int a;      // Accumulator
    private int x;      // Index X
    private int y;      // Index Y
    private int sp;     // Stack Pointer
    private int pc;     // Program Counter
    private int status; // Status Register (NV-BDIZC)

    private Bus bus;
    private int cycles; // remaining cycles for current instruction
    private long totalCycles;
    private boolean irqPending;
    private boolean nmiPending;
    private boolean nmiEdge;

    // Temp storage for addressing modes
    private int addrAbs;  // absolute address
    private int addrRel;  // relative address offset
    private int fetched;  // fetched data

    public Cpu6510() {
        reset();
    }

    public void connectBus(Bus bus) {
        this.bus = bus;
    }

    // ========== Register accessors ==========
    public int getA() { return a; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getSP() { return sp; }
    public int getPC() { return pc; }
    public int getStatus() { return status; }
    public long getTotalCycles() { return totalCycles; }

    public void setA(int v) { a = v & 0xFF; }
    public void setX(int v) { x = v & 0xFF; }
    public void setY(int v) { y = v & 0xFF; }
    public void setSP(int v) { sp = v & 0xFF; }
    public void setPC(int v) { pc = v & 0xFFFF; }
    public void setStatus(int v) { status = v & 0xFF; }

    // ========== Flag helpers ==========
    private boolean getFlag(StatusFlag f) {
        return (status & f.mask) != 0;
    }

    private void setFlag(StatusFlag f, boolean v) {
        if (v) {
            status |= f.mask;
        } else {
            status &= ~f.mask;
        }
    }

    private void updateNZ(int value) {
        setFlag(StatusFlag.ZERO, (value & 0xFF) == 0);
        setFlag(StatusFlag.NEGATIVE, (value & 0x80) != 0);
    }

    // ========== Bus access helpers ==========
    private int read(int addr) {
        return bus.read(addr & 0xFFFF);
    }

    private void write(int addr, int data) {
        bus.write(addr & 0xFFFF, data & 0xFF);
    }

    private int readWord(int addr) {
        int lo = read(addr);
        int hi = read(addr + 1);
        return (hi << 8) | lo;
    }

    private void pushByte(int val) {
        write(0x0100 + sp, val);
        sp = (sp - 1) & 0xFF;
    }

    private int pullByte() {
        sp = (sp + 1) & 0xFF;
        return read(0x0100 + sp);
    }

    private void pushWord(int val) {
        pushByte((val >> 8) & 0xFF);
        pushByte(val & 0xFF);
    }

    private int pullWord() {
        int lo = pullByte();
        int hi = pullByte();
        return (hi << 8) | lo;
    }

    // ========== Reset & Interrupts ==========
    public void reset() {
        a = 0;
        x = 0;
        y = 0;
        sp = 0xFD;
        status = 0x24; // IRQ disabled, unused bit set
        cycles = 0;
        irqPending = false;
        nmiPending = false;
        nmiEdge = false;

        if (bus != null) {
            pc = readWord(0xFFFC); // Reset vector
        } else {
            pc = 0;
        }
        cycles = 0;
    }

    public void irq() {
        irqPending = true;
    }

    public void nmi() {
        nmiPending = true;
    }

    // ========== Addressing Modes ==========
    // Each returns extra cycles needed (for page boundary crossing)

    private int addr_IMP() { return 0; }

    private int addr_ACC() { return 0; }

    private int addr_IMM() {
        addrAbs = pc;
        pc = (pc + 1) & 0xFFFF;
        return 0;
    }

    private int addr_ZP() {
        addrAbs = read(pc) & 0xFF;
        pc = (pc + 1) & 0xFFFF;
        return 0;
    }

    private int addr_ZPX() {
        addrAbs = (read(pc) + x) & 0xFF;
        pc = (pc + 1) & 0xFFFF;
        return 0;
    }

    private int addr_ZPY() {
        addrAbs = (read(pc) + y) & 0xFF;
        pc = (pc + 1) & 0xFFFF;
        return 0;
    }

    private int addr_ABS() {
        int lo = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int hi = read(pc);
        pc = (pc + 1) & 0xFFFF;
        addrAbs = (hi << 8) | lo;
        return 0;
    }

    private int addr_ABX() {
        int lo = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int hi = read(pc);
        pc = (pc + 1) & 0xFFFF;
        addrAbs = ((hi << 8) | lo) + x;
        addrAbs &= 0xFFFF;
        // Extra cycle if page boundary crossed
        if ((addrAbs & 0xFF00) != (hi << 8)) return 1;
        return 0;
    }

    private int addr_ABY() {
        int lo = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int hi = read(pc);
        pc = (pc + 1) & 0xFFFF;
        addrAbs = ((hi << 8) | lo) + y;
        addrAbs &= 0xFFFF;
        if ((addrAbs & 0xFF00) != (hi << 8)) return 1;
        return 0;
    }

    private int addr_IND() {
        int lo = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int hi = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int ptr = (hi << 8) | lo;
        // 6502 bug: if pointer is at page boundary, wrap within page
        if (lo == 0xFF) {
            addrAbs = (read(ptr & 0xFF00) << 8) | read(ptr);
        } else {
            addrAbs = (read(ptr + 1) << 8) | read(ptr);
        }
        return 0;
    }

    private int addr_IZX() {
        int zp = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int ptr = (zp + x) & 0xFF;
        int lo = read(ptr);
        int hi = read((ptr + 1) & 0xFF);
        addrAbs = (hi << 8) | lo;
        return 0;
    }

    private int addr_IZY() {
        int zp = read(pc);
        pc = (pc + 1) & 0xFFFF;
        int lo = read(zp & 0xFF);
        int hi = read((zp + 1) & 0xFF);
        addrAbs = ((hi << 8) | lo) + y;
        addrAbs &= 0xFFFF;
        if ((addrAbs & 0xFF00) != (hi << 8)) return 1;
        return 0;
    }

    private int addr_REL() {
        addrRel = read(pc);
        pc = (pc + 1) & 0xFFFF;
        if ((addrRel & 0x80) != 0) {
            addrRel |= 0xFFFFFF00; // sign extend
        }
        return 0;
    }

    // ========== Fetch ==========
    private int fetch() {
        fetched = read(addrAbs);
        return fetched;
    }

    // ========== Instructions ==========

    // Load/Store
    private void LDA(int mode) { a = fetch(); updateNZ(a); }
    private void LDX(int mode) { x = fetch(); updateNZ(x); }
    private void LDY(int mode) { y = fetch(); updateNZ(y); }
    private void STA() { write(addrAbs, a); }
    private void STX() { write(addrAbs, x); }
    private void STY() { write(addrAbs, y); }

    // Transfers
    private void TAX() { x = a; updateNZ(x); }
    private void TAY() { y = a; updateNZ(y); }
    private void TXA() { a = x; updateNZ(a); }
    private void TYA() { a = y; updateNZ(a); }
    private void TSX() { x = sp; updateNZ(x); }
    private void TXS() { sp = x; }

    // Stack
    private void PHA() { pushByte(a); }
    private void PHP() { pushByte(status | StatusFlag.BREAK.mask | StatusFlag.UNUSED.mask); }
    private void PLA() { a = pullByte(); updateNZ(a); }
    private void PLP() { status = pullByte() & ~StatusFlag.BREAK.mask; status |= StatusFlag.UNUSED.mask; }

    // Arithmetic
    private void ADC() {
        int operand = fetch();
        if (getFlag(StatusFlag.DECIMAL)) {
            // BCD mode
            int lo = (a & 0x0F) + (operand & 0x0F) + (getFlag(StatusFlag.CARRY) ? 1 : 0);
            int hi = (a & 0xF0) + (operand & 0xF0);
            if (lo > 0x09) {
                lo += 0x06;
                hi += 0x10;
            }
            // Overflow uses binary result
            int binResult = a + operand + (getFlag(StatusFlag.CARRY) ? 1 : 0);
            setFlag(StatusFlag.OVERFLOW, ((a ^ binResult) & (operand ^ binResult) & 0x80) != 0);
            int result = hi + (lo & 0x0F);
            if (result > 0x9F) {
                result += 0x60;
            }
            setFlag(StatusFlag.CARRY, result > 0xFF);
            a = result & 0xFF;
            setFlag(StatusFlag.NEGATIVE, (a & 0x80) != 0);
            setFlag(StatusFlag.ZERO, (binResult & 0xFF) == 0);
        } else {
            int result = a + operand + (getFlag(StatusFlag.CARRY) ? 1 : 0);
            setFlag(StatusFlag.CARRY, result > 0xFF);
            setFlag(StatusFlag.OVERFLOW, ((a ^ result) & (operand ^ result) & 0x80) != 0);
            a = result & 0xFF;
            updateNZ(a);
        }
    }

    private void SBC() {
        int operand = fetch();
        if (getFlag(StatusFlag.DECIMAL)) {
            // BCD mode
            int borrow = getFlag(StatusFlag.CARRY) ? 0 : 1;
            int lo = (a & 0x0F) - (operand & 0x0F) - borrow;
            int hi = (a & 0xF0) - (operand & 0xF0);
            if (lo < 0) {
                lo -= 0x06;
                hi -= 0x10;
            }
            int result = hi + (lo & 0x0F);
            if (result < 0) {
                result -= 0x60;
            }
            // Flags based on binary operation
            int binResult = a - operand - borrow;
            setFlag(StatusFlag.CARRY, binResult >= 0);
            setFlag(StatusFlag.OVERFLOW, ((a ^ binResult) & (~operand ^ binResult) & 0x80) != 0);
            a = result & 0xFF;
            setFlag(StatusFlag.NEGATIVE, (a & 0x80) != 0);
            setFlag(StatusFlag.ZERO, (binResult & 0xFF) == 0);
        } else {
            int complement = operand ^ 0xFF;
            int result = a + complement + (getFlag(StatusFlag.CARRY) ? 1 : 0);
            setFlag(StatusFlag.CARRY, result > 0xFF);
            setFlag(StatusFlag.OVERFLOW, ((a ^ result) & (complement ^ result) & 0x80) != 0);
            a = result & 0xFF;
            updateNZ(a);
        }
    }

    private void CMP() { int r = a - fetch(); setFlag(StatusFlag.CARRY, r >= 0); updateNZ(r); }
    private void CPX() { int r = x - fetch(); setFlag(StatusFlag.CARRY, r >= 0); updateNZ(r); }
    private void CPY() { int r = y - fetch(); setFlag(StatusFlag.CARRY, r >= 0); updateNZ(r); }

    // Increment/Decrement
    private void INC() {
        int val = (fetch() + 1) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }
    private void DEC() {
        int val = (fetch() - 1) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }
    private void INX() { x = (x + 1) & 0xFF; updateNZ(x); }
    private void INY() { y = (y + 1) & 0xFF; updateNZ(y); }
    private void DEX() { x = (x - 1) & 0xFF; updateNZ(x); }
    private void DEY() { y = (y - 1) & 0xFF; updateNZ(y); }

    // Logic
    private void AND() { a &= fetch(); updateNZ(a); }
    private void ORA() { a |= fetch(); updateNZ(a); }
    private void EOR() { a ^= fetch(); updateNZ(a); }
    private void BIT() {
        int val = fetch();
        setFlag(StatusFlag.ZERO, (a & val) == 0);
        setFlag(StatusFlag.NEGATIVE, (val & 0x80) != 0);
        setFlag(StatusFlag.OVERFLOW, (val & 0x40) != 0);
    }

    // Shifts
    private void ASL_A() {
        setFlag(StatusFlag.CARRY, (a & 0x80) != 0);
        a = (a << 1) & 0xFF;
        updateNZ(a);
    }
    private void ASL_M() {
        int val = fetch();
        setFlag(StatusFlag.CARRY, (val & 0x80) != 0);
        val = (val << 1) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }
    private void LSR_A() {
        setFlag(StatusFlag.CARRY, (a & 0x01) != 0);
        a = (a >> 1) & 0xFF;
        updateNZ(a);
    }
    private void LSR_M() {
        int val = fetch();
        setFlag(StatusFlag.CARRY, (val & 0x01) != 0);
        val = (val >> 1) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }
    private void ROL_A() {
        int c = getFlag(StatusFlag.CARRY) ? 1 : 0;
        setFlag(StatusFlag.CARRY, (a & 0x80) != 0);
        a = ((a << 1) | c) & 0xFF;
        updateNZ(a);
    }
    private void ROL_M() {
        int val = fetch();
        int c = getFlag(StatusFlag.CARRY) ? 1 : 0;
        setFlag(StatusFlag.CARRY, (val & 0x80) != 0);
        val = ((val << 1) | c) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }
    private void ROR_A() {
        int c = getFlag(StatusFlag.CARRY) ? 0x80 : 0;
        setFlag(StatusFlag.CARRY, (a & 0x01) != 0);
        a = ((a >> 1) | c) & 0xFF;
        updateNZ(a);
    }
    private void ROR_M() {
        int val = fetch();
        int c = getFlag(StatusFlag.CARRY) ? 0x80 : 0;
        setFlag(StatusFlag.CARRY, (val & 0x01) != 0);
        val = ((val >> 1) | c) & 0xFF;
        write(addrAbs, val);
        updateNZ(val);
    }

    // Branching
    private void branch(boolean condition) {
        if (condition) {
            cycles++;
            int target = (pc + addrRel) & 0xFFFF;
            if ((target & 0xFF00) != (pc & 0xFF00)) {
                cycles++; // page boundary crossed
            }
            pc = target;
        }
    }

    // Jump/Call
    private void JMP() { pc = addrAbs; }
    private void JSR() {
        pushWord((pc - 1) & 0xFFFF);
        pc = addrAbs;
    }
    private void RTS() {
        pc = (pullWord() + 1) & 0xFFFF;
    }
    private void RTI() {
        status = pullByte() & ~StatusFlag.BREAK.mask;
        status |= StatusFlag.UNUSED.mask;
        pc = pullWord();
    }

    // Flag instructions
    private void CLC() { setFlag(StatusFlag.CARRY, false); }
    private void SEC() { setFlag(StatusFlag.CARRY, true); }
    private void CLI() { setFlag(StatusFlag.IRQ_DISABLE, false); }
    private void SEI() { setFlag(StatusFlag.IRQ_DISABLE, true); }
    private void CLV() { setFlag(StatusFlag.OVERFLOW, false); }
    private void CLD() { setFlag(StatusFlag.DECIMAL, false); }
    private void SED() { setFlag(StatusFlag.DECIMAL, true); }

    // NOP & BRK
    private void NOP() { }
    private void BRK() {
        pc = (pc + 1) & 0xFFFF;
        pushWord(pc);
        pushByte(status | StatusFlag.BREAK.mask | StatusFlag.UNUSED.mask);
        setFlag(StatusFlag.IRQ_DISABLE, true);
        pc = readWord(0xFFFE);
    }

    // ========== Main Clock ==========
    public void clock() {
        if (cycles == 0) {
            // Handle NMI
            if (nmiPending) {
                nmiPending = false;
                pushWord(pc);
                pushByte(status & ~StatusFlag.BREAK.mask | StatusFlag.UNUSED.mask);
                setFlag(StatusFlag.IRQ_DISABLE, true);
                pc = readWord(0xFFFA);
                cycles = 7;
                return;
            }

            // Handle IRQ
            if (irqPending && !getFlag(StatusFlag.IRQ_DISABLE)) {
                irqPending = false;
                pushWord(pc);
                pushByte(status & ~StatusFlag.BREAK.mask | StatusFlag.UNUSED.mask);
                setFlag(StatusFlag.IRQ_DISABLE, true);
                pc = readWord(0xFFFE);
                cycles = 7;
                return;
            }
            irqPending = false;

            int opcode = read(pc);
            pc = (pc + 1) & 0xFFFF;

            // Set unused flag always
            setFlag(StatusFlag.UNUSED, true);

            execute(opcode);
        }
        cycles--;
        totalCycles++;
    }

    /**
     * Execute a single instruction to completion (for testing).
     */
    public void step() {
        // Complete any remaining cycles from a previous instruction or reset
        while (cycles > 0) { clock(); }
        // Execute the next instruction fully
        do { clock(); } while (cycles > 0);
    }

    private void execute(int opcode) {
        int extra = 0;
        switch (opcode) {
            // ===== LDA =====
            case 0xA9: cycles = 2; addr_IMM(); LDA(0); break;
            case 0xA5: cycles = 3; addr_ZP();  LDA(0); break;
            case 0xB5: cycles = 4; addr_ZPX(); LDA(0); break;
            case 0xAD: cycles = 4; addr_ABS(); LDA(0); break;
            case 0xBD: cycles = 4; extra = addr_ABX(); LDA(0); cycles += extra; break;
            case 0xB9: cycles = 4; extra = addr_ABY(); LDA(0); cycles += extra; break;
            case 0xA1: cycles = 6; addr_IZX(); LDA(0); break;
            case 0xB1: cycles = 5; extra = addr_IZY(); LDA(0); cycles += extra; break;

            // ===== LDX =====
            case 0xA2: cycles = 2; addr_IMM(); LDX(0); break;
            case 0xA6: cycles = 3; addr_ZP();  LDX(0); break;
            case 0xB6: cycles = 4; addr_ZPY(); LDX(0); break;
            case 0xAE: cycles = 4; addr_ABS(); LDX(0); break;
            case 0xBE: cycles = 4; extra = addr_ABY(); LDX(0); cycles += extra; break;

            // ===== LDY =====
            case 0xA0: cycles = 2; addr_IMM(); LDY(0); break;
            case 0xA4: cycles = 3; addr_ZP();  LDY(0); break;
            case 0xB4: cycles = 4; addr_ZPX(); LDY(0); break;
            case 0xAC: cycles = 4; addr_ABS(); LDY(0); break;
            case 0xBC: cycles = 4; extra = addr_ABX(); LDY(0); cycles += extra; break;

            // ===== STA =====
            case 0x85: cycles = 3; addr_ZP();  STA(); break;
            case 0x95: cycles = 4; addr_ZPX(); STA(); break;
            case 0x8D: cycles = 4; addr_ABS(); STA(); break;
            case 0x9D: cycles = 5; addr_ABX(); STA(); break;
            case 0x99: cycles = 5; addr_ABY(); STA(); break;
            case 0x81: cycles = 6; addr_IZX(); STA(); break;
            case 0x91: cycles = 6; addr_IZY(); STA(); break;

            // ===== STX =====
            case 0x86: cycles = 3; addr_ZP();  STX(); break;
            case 0x96: cycles = 4; addr_ZPY(); STX(); break;
            case 0x8E: cycles = 4; addr_ABS(); STX(); break;

            // ===== STY =====
            case 0x84: cycles = 3; addr_ZP();  STY(); break;
            case 0x94: cycles = 4; addr_ZPX(); STY(); break;
            case 0x8C: cycles = 4; addr_ABS(); STY(); break;

            // ===== Transfers =====
            case 0xAA: cycles = 2; addr_IMP(); TAX(); break;
            case 0xA8: cycles = 2; addr_IMP(); TAY(); break;
            case 0x8A: cycles = 2; addr_IMP(); TXA(); break;
            case 0x98: cycles = 2; addr_IMP(); TYA(); break;
            case 0xBA: cycles = 2; addr_IMP(); TSX(); break;
            case 0x9A: cycles = 2; addr_IMP(); TXS(); break;

            // ===== Stack =====
            case 0x48: cycles = 3; addr_IMP(); PHA(); break;
            case 0x08: cycles = 3; addr_IMP(); PHP(); break;
            case 0x68: cycles = 4; addr_IMP(); PLA(); break;
            case 0x28: cycles = 4; addr_IMP(); PLP(); break;

            // ===== ADC =====
            case 0x69: cycles = 2; addr_IMM(); ADC(); break;
            case 0x65: cycles = 3; addr_ZP();  ADC(); break;
            case 0x75: cycles = 4; addr_ZPX(); ADC(); break;
            case 0x6D: cycles = 4; addr_ABS(); ADC(); break;
            case 0x7D: cycles = 4; extra = addr_ABX(); ADC(); cycles += extra; break;
            case 0x79: cycles = 4; extra = addr_ABY(); ADC(); cycles += extra; break;
            case 0x61: cycles = 6; addr_IZX(); ADC(); break;
            case 0x71: cycles = 5; extra = addr_IZY(); ADC(); cycles += extra; break;

            // ===== SBC =====
            case 0xE9: cycles = 2; addr_IMM(); SBC(); break;
            case 0xE5: cycles = 3; addr_ZP();  SBC(); break;
            case 0xF5: cycles = 4; addr_ZPX(); SBC(); break;
            case 0xED: cycles = 4; addr_ABS(); SBC(); break;
            case 0xFD: cycles = 4; extra = addr_ABX(); SBC(); cycles += extra; break;
            case 0xF9: cycles = 4; extra = addr_ABY(); SBC(); cycles += extra; break;
            case 0xE1: cycles = 6; addr_IZX(); SBC(); break;
            case 0xF1: cycles = 5; extra = addr_IZY(); SBC(); cycles += extra; break;

            // ===== CMP =====
            case 0xC9: cycles = 2; addr_IMM(); CMP(); break;
            case 0xC5: cycles = 3; addr_ZP();  CMP(); break;
            case 0xD5: cycles = 4; addr_ZPX(); CMP(); break;
            case 0xCD: cycles = 4; addr_ABS(); CMP(); break;
            case 0xDD: cycles = 4; extra = addr_ABX(); CMP(); cycles += extra; break;
            case 0xD9: cycles = 4; extra = addr_ABY(); CMP(); cycles += extra; break;
            case 0xC1: cycles = 6; addr_IZX(); CMP(); break;
            case 0xD1: cycles = 5; extra = addr_IZY(); CMP(); cycles += extra; break;

            // ===== CPX =====
            case 0xE0: cycles = 2; addr_IMM(); CPX(); break;
            case 0xE4: cycles = 3; addr_ZP();  CPX(); break;
            case 0xEC: cycles = 4; addr_ABS(); CPX(); break;

            // ===== CPY =====
            case 0xC0: cycles = 2; addr_IMM(); CPY(); break;
            case 0xC4: cycles = 3; addr_ZP();  CPY(); break;
            case 0xCC: cycles = 4; addr_ABS(); CPY(); break;

            // ===== INC =====
            case 0xE6: cycles = 5; addr_ZP();  INC(); break;
            case 0xF6: cycles = 6; addr_ZPX(); INC(); break;
            case 0xEE: cycles = 6; addr_ABS(); INC(); break;
            case 0xFE: cycles = 7; addr_ABX(); INC(); break;

            // ===== DEC =====
            case 0xC6: cycles = 5; addr_ZP();  DEC(); break;
            case 0xD6: cycles = 6; addr_ZPX(); DEC(); break;
            case 0xCE: cycles = 6; addr_ABS(); DEC(); break;
            case 0xDE: cycles = 7; addr_ABX(); DEC(); break;

            // ===== INX, INY, DEX, DEY =====
            case 0xE8: cycles = 2; addr_IMP(); INX(); break;
            case 0xC8: cycles = 2; addr_IMP(); INY(); break;
            case 0xCA: cycles = 2; addr_IMP(); DEX(); break;
            case 0x88: cycles = 2; addr_IMP(); DEY(); break;

            // ===== AND =====
            case 0x29: cycles = 2; addr_IMM(); AND(); break;
            case 0x25: cycles = 3; addr_ZP();  AND(); break;
            case 0x35: cycles = 4; addr_ZPX(); AND(); break;
            case 0x2D: cycles = 4; addr_ABS(); AND(); break;
            case 0x3D: cycles = 4; extra = addr_ABX(); AND(); cycles += extra; break;
            case 0x39: cycles = 4; extra = addr_ABY(); AND(); cycles += extra; break;
            case 0x21: cycles = 6; addr_IZX(); AND(); break;
            case 0x31: cycles = 5; extra = addr_IZY(); AND(); cycles += extra; break;

            // ===== ORA =====
            case 0x09: cycles = 2; addr_IMM(); ORA(); break;
            case 0x05: cycles = 3; addr_ZP();  ORA(); break;
            case 0x15: cycles = 4; addr_ZPX(); ORA(); break;
            case 0x0D: cycles = 4; addr_ABS(); ORA(); break;
            case 0x1D: cycles = 4; extra = addr_ABX(); ORA(); cycles += extra; break;
            case 0x19: cycles = 4; extra = addr_ABY(); ORA(); cycles += extra; break;
            case 0x01: cycles = 6; addr_IZX(); ORA(); break;
            case 0x11: cycles = 5; extra = addr_IZY(); ORA(); cycles += extra; break;

            // ===== EOR =====
            case 0x49: cycles = 2; addr_IMM(); EOR(); break;
            case 0x45: cycles = 3; addr_ZP();  EOR(); break;
            case 0x55: cycles = 4; addr_ZPX(); EOR(); break;
            case 0x4D: cycles = 4; addr_ABS(); EOR(); break;
            case 0x5D: cycles = 4; extra = addr_ABX(); EOR(); cycles += extra; break;
            case 0x59: cycles = 4; extra = addr_ABY(); EOR(); cycles += extra; break;
            case 0x41: cycles = 6; addr_IZX(); EOR(); break;
            case 0x51: cycles = 5; extra = addr_IZY(); EOR(); cycles += extra; break;

            // ===== BIT =====
            case 0x24: cycles = 3; addr_ZP();  BIT(); break;
            case 0x2C: cycles = 4; addr_ABS(); BIT(); break;

            // ===== Shifts (Accumulator) =====
            case 0x0A: cycles = 2; addr_ACC(); ASL_A(); break;
            case 0x4A: cycles = 2; addr_ACC(); LSR_A(); break;
            case 0x2A: cycles = 2; addr_ACC(); ROL_A(); break;
            case 0x6A: cycles = 2; addr_ACC(); ROR_A(); break;

            // ===== ASL (Memory) =====
            case 0x06: cycles = 5; addr_ZP();  ASL_M(); break;
            case 0x16: cycles = 6; addr_ZPX(); ASL_M(); break;
            case 0x0E: cycles = 6; addr_ABS(); ASL_M(); break;
            case 0x1E: cycles = 7; addr_ABX(); ASL_M(); break;

            // ===== LSR (Memory) =====
            case 0x46: cycles = 5; addr_ZP();  LSR_M(); break;
            case 0x56: cycles = 6; addr_ZPX(); LSR_M(); break;
            case 0x4E: cycles = 6; addr_ABS(); LSR_M(); break;
            case 0x5E: cycles = 7; addr_ABX(); LSR_M(); break;

            // ===== ROL (Memory) =====
            case 0x26: cycles = 5; addr_ZP();  ROL_M(); break;
            case 0x36: cycles = 6; addr_ZPX(); ROL_M(); break;
            case 0x2E: cycles = 6; addr_ABS(); ROL_M(); break;
            case 0x3E: cycles = 7; addr_ABX(); ROL_M(); break;

            // ===== ROR (Memory) =====
            case 0x66: cycles = 5; addr_ZP();  ROR_M(); break;
            case 0x76: cycles = 6; addr_ZPX(); ROR_M(); break;
            case 0x6E: cycles = 6; addr_ABS(); ROR_M(); break;
            case 0x7E: cycles = 7; addr_ABX(); ROR_M(); break;

            // ===== Branches =====
            case 0x90: cycles = 2; addr_REL(); branch(!getFlag(StatusFlag.CARRY));    break; // BCC
            case 0xB0: cycles = 2; addr_REL(); branch(getFlag(StatusFlag.CARRY));     break; // BCS
            case 0xF0: cycles = 2; addr_REL(); branch(getFlag(StatusFlag.ZERO));      break; // BEQ
            case 0xD0: cycles = 2; addr_REL(); branch(!getFlag(StatusFlag.ZERO));     break; // BNE
            case 0x30: cycles = 2; addr_REL(); branch(getFlag(StatusFlag.NEGATIVE));  break; // BMI
            case 0x10: cycles = 2; addr_REL(); branch(!getFlag(StatusFlag.NEGATIVE)); break; // BPL
            case 0x70: cycles = 2; addr_REL(); branch(getFlag(StatusFlag.OVERFLOW));  break; // BVS
            case 0x50: cycles = 2; addr_REL(); branch(!getFlag(StatusFlag.OVERFLOW)); break; // BVC

            // ===== Jump/Call =====
            case 0x4C: cycles = 3; addr_ABS(); JMP(); break;
            case 0x6C: cycles = 5; addr_IND(); JMP(); break;
            case 0x20: cycles = 6; addr_ABS(); JSR(); break;
            case 0x60: cycles = 6; addr_IMP(); RTS(); break;
            case 0x40: cycles = 6; addr_IMP(); RTI(); break;

            // ===== Flags =====
            case 0x18: cycles = 2; addr_IMP(); CLC(); break;
            case 0x38: cycles = 2; addr_IMP(); SEC(); break;
            case 0x58: cycles = 2; addr_IMP(); CLI(); break;
            case 0x78: cycles = 2; addr_IMP(); SEI(); break;
            case 0xB8: cycles = 2; addr_IMP(); CLV(); break;
            case 0xD8: cycles = 2; addr_IMP(); CLD(); break;
            case 0xF8: cycles = 2; addr_IMP(); SED(); break;

            // ===== BRK =====
            case 0x00: cycles = 7; addr_IMP(); BRK(); break;

            // ===== NOP =====
            case 0xEA: cycles = 2; addr_IMP(); NOP(); break;

            // ===== Illegal/Undocumented NOPs =====
            default:
                cycles = 2;
                // Handle unofficial opcodes as NOPs with correct byte skipping
                handleIllegalOpcode(opcode);
                break;
        }
    }

    private void handleIllegalOpcode(int opcode) {
        // Determine instruction size for illegal opcodes to skip correct bytes
        // Most illegal opcodes are 1-byte NOPs but some read operands
        switch (opcode) {
            // 2-byte NOPs (skip 1 byte)
            case 0x80: case 0x82: case 0x89: case 0xC2: case 0xE2:
            case 0x04: case 0x44: case 0x64:
            case 0x14: case 0x34: case 0x54: case 0x74: case 0xD4: case 0xF4:
                pc = (pc + 1) & 0xFFFF;
                cycles = 2;
                break;
            // 3-byte NOPs (skip 2 bytes)
            case 0x0C:
            case 0x1C: case 0x3C: case 0x5C: case 0x7C: case 0xDC: case 0xFC:
                pc = (pc + 2) & 0xFFFF;
                cycles = 4;
                break;
            // 1-byte NOPs
            default:
                cycles = 2;
                break;
        }
    }
}
