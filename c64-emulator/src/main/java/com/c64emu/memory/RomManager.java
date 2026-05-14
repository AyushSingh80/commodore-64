package com.c64emu.memory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Manages loading and verification of C64 ROM files (BASIC, Kernal, CharGen).
 */
public class RomManager {
    private static final String ROMS_DIR = "src/main/resources/roms/";

    public static final String BASIC_ROM = "basic.901226-01.bin";
    public static final String KERNAL_ROM = "kernal.901227-03.bin";
    public static final String CHARGEN_ROM = "characters.901225-01.bin";

    // Expected sizes
    public static final int BASIC_SIZE = 8192;    // 8KB
    public static final int KERNAL_SIZE = 8192;   // 8KB
    public static final int CHARGEN_SIZE = 4096;  // 4KB

    private final Path romsPath;

    public RomManager() {
        this.romsPath = Path.of(ROMS_DIR);
    }

    public RomManager(String romsDir) {
        this.romsPath = Path.of(romsDir);
    }

    public boolean verifyRoms() {
        return Files.exists(romsPath.resolve(BASIC_ROM))
            && Files.exists(romsPath.resolve(KERNAL_ROM))
            && Files.exists(romsPath.resolve(CHARGEN_ROM));
    }

    public Rom loadBasicRom() throws IOException {
        Rom rom = new Rom();
        rom.load(romsPath.resolve(BASIC_ROM).toString());
        return rom;
    }

    public Rom loadKernalRom() throws IOException {
        Rom rom = new Rom();
        rom.load(romsPath.resolve(KERNAL_ROM).toString());
        return rom;
    }

    public Rom loadCharRom() throws IOException {
        Rom rom = new Rom();
        rom.load(romsPath.resolve(CHARGEN_ROM).toString());
        return rom;
    }

    /**
     * Try to load ROMs from the resources directory.
     * Returns true if all ROMs were loaded successfully.
     */
    public boolean tryLoadAll(Rom basicRom, Rom kernalRom, Rom charRom) {
        try {
            // Try classpath first
            InputStream basicIs = getClass().getResourceAsStream("/roms/" + BASIC_ROM);
            InputStream kernalIs = getClass().getResourceAsStream("/roms/" + KERNAL_ROM);
            InputStream charIs = getClass().getResourceAsStream("/roms/" + CHARGEN_ROM);

            if (basicIs != null && kernalIs != null && charIs != null) {
                basicRom.load(basicIs);
                kernalRom.load(kernalIs);
                charRom.load(charIs);
                return true;
            }

            // Try filesystem
            if (verifyRoms()) {
                basicRom.load(romsPath.resolve(BASIC_ROM).toString());
                kernalRom.load(romsPath.resolve(KERNAL_ROM).toString());
                charRom.load(romsPath.resolve(CHARGEN_ROM).toString());
                return true;
            }

            System.err.println("ROMs not found. Place the following files in " + romsPath + ":");
            System.err.println("  - " + BASIC_ROM + " (8KB)");
            System.err.println("  - " + KERNAL_ROM + " (8KB)");
            System.err.println("  - " + CHARGEN_ROM + " (4KB)");
            return false;
        } catch (IOException e) {
            System.err.println("Error loading ROMs: " + e.getMessage());
            return false;
        }
    }
}
