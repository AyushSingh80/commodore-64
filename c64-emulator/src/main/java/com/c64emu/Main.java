package com.c64emu;

import com.c64emu.bus.Bus;
import com.c64emu.cpu.Cpu6510;
import com.c64emu.input.Cia;
import com.c64emu.memory.Rom;
import com.c64emu.memory.RomManager;
import com.c64emu.video.VicII;

import javafx.application.Application;
import javafx.animation.AnimationTimer;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Commodore 64 Emulator - JavaFX Application entry point.
 * Implements the main emulation loop using AnimationTimer (PAL: ~50Hz, 19656 cycles/frame).
 */
public class Main extends Application {
    private Bus bus;
    private Cpu6510 cpu;
    private VicII vic;
    private Cia cia;

    private static final int SCALE = 2;
    private static final int WINDOW_WIDTH = VicII.VISIBLE_WIDTH * SCALE;
    private static final int WINDOW_HEIGHT = VicII.VISIBLE_HEIGHT * SCALE;

    private WritableImage image;
    private Canvas canvas;
    private boolean running = true;

    // PRG file to load (passed as command line argument)
    private static String prgFile = null;

    @Override
    public void start(Stage primaryStage) {
        // Initialize hardware
        bus = new Bus();
        cpu = new Cpu6510();
        vic = new VicII();
        cia = new Cia();

        // Connect components
        cpu.connectBus(bus);
        vic.connectBus(bus);
        cia.connectBus(bus);
        bus.setCpu(cpu);
        bus.setVic(vic);
        bus.setCia(cia);

        // Load ROMs
        Rom basicRom = new Rom();
        Rom kernalRom = new Rom();
        Rom charRom = new Rom();
        RomManager romManager = new RomManager();

        if (!romManager.tryLoadAll(basicRom, kernalRom, charRom)) {
            System.err.println("WARNING: ROMs not found. Emulator may not function correctly.");
            System.err.println("The emulator will start but display a blank screen without ROMs.");
        }

        bus.setBasicRom(basicRom);
        bus.setKernalRom(kernalRom);
        bus.setCharRom(charRom);

        // Reset CPU (reads reset vector from Kernal ROM)
        cpu.reset();

        // Load PRG file if specified
        if (prgFile != null) {
            loadPrg(prgFile);
        }

        // Setup JavaFX UI
        canvas = new Canvas(WINDOW_WIDTH, WINDOW_HEIGHT);
        image = new WritableImage(VicII.VISIBLE_WIDTH, VicII.VISIBLE_HEIGHT);

        StackPane root = new StackPane(canvas);
        Scene scene = new Scene(root, WINDOW_WIDTH, WINDOW_HEIGHT);
        scene.setFill(Color.BLACK);

        // Keyboard input
        scene.setOnKeyPressed(this::handleKeyPressed);
        scene.setOnKeyReleased(this::handleKeyReleased);

        primaryStage.setTitle("Commodore 64 Emulator");
        primaryStage.setScene(scene);
        primaryStage.setResizable(false);
        primaryStage.show();

        // Main emulation loop - PAL: 19656 cycles per frame at ~50Hz
        AnimationTimer timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!running) return;

                int cyclesExecuted = 0;
                while (cyclesExecuted < VicII.CYCLES_PER_FRAME) {
                    cpu.clock();

                    boolean vicIrq = vic.clock();
                    boolean ciaIrq = cia.clock();

                    if (vicIrq || ciaIrq) {
                        cpu.irq();
                    }

                    cyclesExecuted++;
                }

                drawScreen();
            }
        };
        timer.start();

        primaryStage.setOnCloseRequest(e -> {
            running = false;
            timer.stop();
        });
    }

    private void drawScreen() {
        int[] buffer = vic.getScreenBuffer();
        PixelWriter pw = image.getPixelWriter();

        for (int y = 0; y < VicII.VISIBLE_HEIGHT; y++) {
            for (int x = 0; x < VicII.VISIBLE_WIDTH; x++) {
                int argb = buffer[y * VicII.VISIBLE_WIDTH + x];
                pw.setArgb(x, y, argb);
            }
        }

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.drawImage(image, 0, 0, WINDOW_WIDTH, WINDOW_HEIGHT);
    }

    /**
     * Load a .PRG file into memory.
     * PRG format: first 2 bytes = load address (little-endian), rest = data.
     */
    private void loadPrg(String path) {
        try {
            byte[] data = Files.readAllBytes(Path.of(path));
            if (data.length < 3) {
                System.err.println("PRG file too small: " + path);
                return;
            }
            int loadAddr = (data[0] & 0xFF) | ((data[1] & 0xFF) << 8);
            System.out.println("Loading PRG to $" + Integer.toHexString(loadAddr)
                    + " (" + (data.length - 2) + " bytes)");
            for (int i = 2; i < data.length; i++) {
                bus.getRam().write(loadAddr + (i - 2), data[i] & 0xFF);
            }
        } catch (IOException e) {
            System.err.println("Error loading PRG: " + e.getMessage());
        }
    }

    // ========== Keyboard Mapping ==========
    // Maps JavaFX KeyCode to C64 keyboard matrix [row, col]

    private void handleKeyPressed(KeyEvent e) {
        int[] pos = mapKey(e.getCode());
        if (pos != null) {
            cia.setKey(pos[0], pos[1], true);
        }
    }

    private void handleKeyReleased(KeyEvent e) {
        int[] pos = mapKey(e.getCode());
        if (pos != null) {
            cia.setKey(pos[0], pos[1], false);
        }
    }

    /**
     * Map JavaFX KeyCode to C64 keyboard matrix position [row, col].
     * Based on the C64 8x8 keyboard matrix.
     */
    private int[] mapKey(KeyCode code) {
        return switch (code) {
            // Row 0
            case BACK_SPACE -> new int[]{0, 0}; // DEL
            case ENTER      -> new int[]{0, 1}; // RETURN
            case RIGHT      -> new int[]{0, 2}; // CRSR RIGHT
            case F7         -> new int[]{0, 3};
            case F1         -> new int[]{0, 4};
            case F3         -> new int[]{0, 5};
            case F5         -> new int[]{0, 6};
            case DOWN       -> new int[]{0, 7}; // CRSR DOWN

            // Row 1
            case DIGIT3     -> new int[]{1, 0};
            case W          -> new int[]{1, 1};
            case A          -> new int[]{1, 2};
            case DIGIT4     -> new int[]{1, 3};
            case Z          -> new int[]{1, 4};
            case S          -> new int[]{1, 5};
            case E          -> new int[]{1, 6};
            case SHIFT      -> new int[]{1, 7}; // Left Shift

            // Row 2
            case DIGIT5     -> new int[]{2, 0};
            case R          -> new int[]{2, 1};
            case D          -> new int[]{2, 2};
            case DIGIT6     -> new int[]{2, 3};
            case C          -> new int[]{2, 4};
            case F          -> new int[]{2, 5};
            case T          -> new int[]{2, 6};
            case X          -> new int[]{2, 7};

            // Row 3
            case DIGIT7     -> new int[]{3, 0};
            case Y          -> new int[]{3, 1};
            case G          -> new int[]{3, 2};
            case DIGIT8     -> new int[]{3, 3};
            case B          -> new int[]{3, 4};
            case H          -> new int[]{3, 5};
            case U          -> new int[]{3, 6};
            case V          -> new int[]{3, 7};

            // Row 4
            case DIGIT9     -> new int[]{4, 0};
            case I          -> new int[]{4, 1};
            case J          -> new int[]{4, 2};
            case DIGIT0     -> new int[]{4, 3};
            case M          -> new int[]{4, 4};
            case K          -> new int[]{4, 5};
            case O          -> new int[]{4, 6};
            case N          -> new int[]{4, 7};

            // Row 5
            case PLUS       -> new int[]{5, 0};
            case P          -> new int[]{5, 1};
            case L          -> new int[]{5, 2};
            case MINUS      -> new int[]{5, 3};
            case PERIOD     -> new int[]{5, 4};
            case SEMICOLON  -> new int[]{5, 5};
            case OPEN_BRACKET -> new int[]{5, 6}; // @
            case COMMA      -> new int[]{5, 7};

            // Row 6
            case BACK_SLASH -> new int[]{6, 0}; // Pound sign
            case CLOSE_BRACKET -> new int[]{6, 1}; // *
            case QUOTE      -> new int[]{6, 2}; // ;
            case HOME       -> new int[]{6, 3}; // CLR/HOME
            case CONTROL    -> new int[]{6, 5}; // Right Shift (mapped to Ctrl)
            case EQUALS     -> new int[]{6, 5};
            case SLASH      -> new int[]{6, 7};

            // Row 7
            case DIGIT1     -> new int[]{7, 0};
            case ESCAPE     -> new int[]{7, 1}; // Back arrow
            case TAB        -> new int[]{7, 2}; // CTRL
            case DIGIT2     -> new int[]{7, 3};
            case SPACE      -> new int[]{7, 4};
            case ALT        -> new int[]{7, 5}; // C= key
            case Q          -> new int[]{7, 6};
            case END        -> new int[]{7, 7}; // RUN/STOP

            default -> null;
        };
    }

    public static void main(String[] args) {
        if (args.length > 0) {
            prgFile = args[0];
        }
        launch(args);
    }
}
