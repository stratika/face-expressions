package faces;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.SwingUtilities;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        desktop();
        List<Face> faces;
        // Demo.java packs the faces into the program, so that it runs in any folder
        try (InputStream packed = Main.class.getResourceAsStream("/face-expressions/faces.zip")) {
            if (args.length == 0 && packed != null) {
                faces = Face.load(packed);
            } else {
                Path data = Path.of(args.length > 0 ? args[0] : "data/faces.zip");
                if (!Files.exists(data)) {
                    System.err.println("No faces at " + data.toAbsolutePath() + ". README.md says how to make them.");
                    System.exit(1);
                }
                faces = Face.load(data);
            }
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
