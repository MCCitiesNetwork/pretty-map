package com.minecraftcitiesnetwork.prettymap.claims;

import java.awt.Color;
import org.jetbrains.annotations.NotNull;

/** A colour for a town, nation or land that has none, always the same for the same one. For modules. */
public final class OwnColour {

    /** Steps of this part of the circle around the colours keep them well apart. */
    private static final double GOLDEN = .618034;
    private static final int HUES = 0xFFFF;
    /** Neighbours that happen to get nearly the same hue may still differ in how strong and light it is. */
    private static final float[][] TONES = {{.85f, 1}, {.55f, 1}, {.9f, .72f}};

    private OwnColour() {
    }

    /** @param id a text or a UUID, as those have the same hash code after every start */
    public static int of(@NotNull Object id) {
        int number = id.hashCode();
        float[] tone = TONES[Math.floorMod(number >>> 16, TONES.length)];
        return Color.HSBtoRGB((float) ((number & HUES) * GOLDEN % 1), tone[0], tone[1]) & 0xFFFFFF;
    }
}
