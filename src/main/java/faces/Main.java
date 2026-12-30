package faces;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.SwingUtilities;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        boolean nativeImage = nativeImage();
        if (nativeImage && System.getProperty("java.home") == null) {
            // AWT stops if this is not set, and asks Linux for its fonts only if there is a "lib" in it
            System.setProperty("java.home", "/usr");
        }
        if (nativeImage && System.getProperty("os.name").startsWith("Mac")) {
            nativeMac(args);
        } else {
            open(args);
        }
    }

    /** Whether this is a GraalVM native image, not a program on the JVM. */
    static boolean nativeImage() {
        return System.getProperty("org.graalvm.nativeimage.imagecode") != null;
    }

    /**
     * macOS draws windows only from the first thread of a program. The java command keeps that thread free for AWT; a native image
     * runs main on it, and AWT would wait for it forever. So the demo opens on another thread, and this one serves macOS.
     */
    private static void nativeMac(String[] args) throws Exception {
        // AWT for macOS reads a font configuration from the JDK, which is not there either
        try (InputStream packed = Main.class.getResourceAsStream("/face-expressions/fontconfig.properties")) {
            Path fonts = Files.createTempFile("face-expressions", ".properties");
            fonts.toFile().deleteOnExit();
            Files.write(fonts, packed.readAllBytes());
            System.setProperty("sun.awt.fontconfig", fonts.toString());
        }
        Thread.ofPlatform().name("main").start(() -> {
            try {
                open(args);
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
        });
        MethodHandle serve = Linker.nativeLinker().downcallHandle(
                SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", Arena.global())
                        .findOrThrow("CFRunLoopRun"), FunctionDescriptor.ofVoid());
        try {
            while (true) {
                serve.invokeExact(); // returns at once until AWT has given it something to do
                Thread.sleep(5);
            }
        } catch (Throwable t) {
            throw new IllegalStateException("The macOS event loop failed", t);
        }
    }

    private static void open(String[] args) throws Exception {
        desktop();
        boolean bench = args.length > 0 && args[0].equals("--bench");
        if (bench) {
            System.setProperty("java.awt.headless", "true");
        }
        List<Face> faces;
        // Demo.java packs the faces into the program, so that it runs in any folder
        try (InputStream packed = Main.class.getResourceAsStream("/face-expressions/faces.zip")) {
            Path data = Path.of(args.length > 0 && !bench ? args[0] : "data/faces.zip");
            if (packed != null && (args.length == 0 || bench)) {
                faces = Face.load(packed);
            } else if (Files.exists(data)) {
                faces = Face.load(data);
            } else {
                System.err.println("No faces at " + data.toAbsolutePath() + ". README.md says how to make them.");
                System.exit(1);
                return;
            }
        }
        if (bench) {
            for (int i = 1; i < Math.max(2, args.length); i++) {
                Bench.run(faces, args.length > i ? Long.parseLong(args[i]) : 3);
            }
            System.exit(0);
        }
        SwingUtilities.invokeLater(() -> new Window(faces).setVisible(true));
    }

    /**
     * On Linux Java does not see that the desktop draws at double size when GNOME scales by a fraction, as on most 4K screens, and
     * everything would be tiny. The X server knows it as the text resolution. Sideways scrolling arrives there as extra mouse buttons,
     * which Java reports as nonexistent, with a stack trace; they are not used. Both have to be set before the first use of AWT.
     */
    private static void desktop() {
        if (!System.getProperty("os.name").startsWith("Linux")) {
            return;
        }
        System.setProperty("sun.awt.enableExtraMouseButtons", "false");
        if (System.getProperty("sun.java2d.uiScale") != null || System.getenv("GDK_SCALE") != null) {
            return;
        }
        try {
            Process p = new ProcessBuilder("xrdb", "-query").redirectError(ProcessBuilder.Redirect.DISCARD).start();
            for (String l : new String(p.getInputStream().readAllBytes()).split("\n")) {
                if (l.startsWith("Xft.dpi:")) {
                    long times = Math.round(Double.parseDouble(l.substring(8).strip()) / 96);
                    if (times > 1) {
                        System.setProperty("sun.java2d.uiScale", Long.toString(times));
                    }
                }
            }
        } catch (IOException | NumberFormatException e) {
            // not known: Java's own choice stays
        }
    }
}
