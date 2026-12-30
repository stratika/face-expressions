package faces;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;

/**
 * One picture of a face.
 *
 * @param experts the expression all experts agreed on
 * @param unseen true when the network is never shown it, only asked about it
 */
public record Face(String name, Emotion experts, boolean unseen, BufferedImage picture, byte[] pixels) {
    static final int STORED = 96;
    /** width and height of what the network sees */
    static final int SEEN = 64;

    public static List<Face> load(Path zip) throws IOException {
        try (InputStream in = Files.newInputStream(zip)) {
            return load(in);
        }
    }

    static List<Face> load(InputStream zip) throws IOException {
        Map<String, BufferedImage> pictures = new HashMap<>();
        String list = "";
        try (var in = new ZipInputStream(new BufferedInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                byte[] data = in.readAllBytes();
                if (entry.getName().endsWith(".tsv")) {
                    list = new String(data, StandardCharsets.UTF_8);
                } else {
                    pictures.put(entry.getName(), ImageIO.read(new ByteArrayInputStream(data)));
                }
            }
        }
        List<Face> faces = new ArrayList<>();
        for (String line : list.lines().toList()) {
            String[] f = line.split("\t");
            BufferedImage p = pictures.get(f[0]);
            faces.add(new Face(f[0], Emotion.named(f[1]), f[2].equals("unseen"), p, pixels(p)));
        }
        return faces;
    }

    private static byte[] pixels(BufferedImage picture) {
        BufferedImage small = new BufferedImage(STORED, STORED, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(picture, 0, 0, STORED, STORED, null);
        g.dispose();
        byte[] out = new byte[3 * STORED * STORED];
        for (int y = 0, i = 0; y < STORED; y++) {
            for (int x = 0; x < STORED; x++, i++) {
                int rgb = small.getRGB(x, y);
                for (int c = 0; c < 3; c++) {
                    out[c * STORED * STORED + i] = (byte) (rgb >> 16 - 8 * c);
                }
            }
        }
        return out;
    }

    /**
     * Writes the face as the network sees it.
     *
     * @param change null for the face as it is; otherwise it is moved, resized, mirrored and lit a little differently, so
     *     that the network cannot learn the pictures by heart
     */
    void write(float[] out, int at, Random change) {
        double size = STORED, left = 0, top = 0;
        boolean mirror = false;
        float contrast = 1, light = 0;
        if (change != null) {
            size *= .82 + .2 * change.nextDouble();
            left = (STORED - size) / 2 + (change.nextDouble() - .5) * .12 * STORED;
            top = (STORED - size) / 2 + (change.nextDouble() - .5) * .12 * STORED;
            mirror = change.nextBoolean();
            contrast = (float) (.75 + .5 * change.nextDouble());
            light = (float) (change.nextGaussian() * .12);
        }
        for (int y = 0; y < SEEN; y++) {
            double v = top + (y + .5) / SEEN * size - .5;
            int y0 = Math.clamp((int) Math.floor(v), 0, STORED - 2);
            float q = (float) Math.clamp(v - y0, 0, 1);
            for (int x = 0; x < SEEN; x++) {
                double u = left + ((mirror ? SEEN - 1 - x : x) + .5) / SEEN * size - .5;
                int x0 = Math.clamp((int) Math.floor(u), 0, STORED - 2);
                float p = (float) Math.clamp(u - x0, 0, 1);
                for (int c = 0; c < 3; c++) {
                    int k = (c * STORED + y0) * STORED + x0;
                    float z = (1 - q) * ((1 - p) * (pixels[k] & 255) + p * (pixels[k + 1] & 255))
                            + q * ((1 - p) * (pixels[k + STORED] & 255) + p * (pixels[k + STORED + 1] & 255));
                    out[at + (c * SEEN + y) * SEEN + x] = (z / 255 - .45f) / .25f * contrast + light;
                }
            }
        }
    }
}
