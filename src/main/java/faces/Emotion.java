package faces;

import java.awt.Color;

/** The expressions the network tells apart. */
public enum Emotion {
    HAPPY("Happy", 0x2E9E5B), SURPRISED("Surprised", 0xD98A1F), DISAPPOINTED("Disappointed", 0x2F7FD6), DISGUSTED("Disgusted", 0x8A5BD1);

    public static final int COUNT = values().length;
    public final String label;
    public final Color colour;

    Emotion(String label, int rgb) {
        this.label = label;
        colour = new Color(rgb);
    }

    static Emotion named(String label) {
        for (Emotion e : values()) {
            if (e.label.equals(label)) {
                return e;
            }
        }
        throw new IllegalArgumentException("no such emotion: " + label);
    }
}
