package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One layer of the design of a banner.
 *
 * @param colour the name of a dye
 * @param name   of the pattern, without {@code minecraft:}
 */
public record BannerPattern(@NotNull String colour, @NotNull String name) {

    /** The game draws no more either. */
    private static final int MOST = 16;
    private static final String STANDARD = "minecraft:";
    private static final Pattern NAME = Pattern.compile("([a-z0-9_.-]{1,60}:)?[a-z0-9_./-]{1,100}");
    /** In the order of their old numbers. */
    private static final List<String> COLOURS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
    /** What patterns were called before Minecraft 1.20.5. */
    private static final Map<String, String> OLD_NAMES = Map.ofEntries(Map.entry("b", "base"), Map.entry("bl", "square_bottom_left"),
            Map.entry("br", "square_bottom_right"), Map.entry("tl", "square_top_left"), Map.entry("tr", "square_top_right"),
            Map.entry("bs", "stripe_bottom"), Map.entry("ts", "stripe_top"), Map.entry("ls", "stripe_left"),
            Map.entry("rs", "stripe_right"), Map.entry("cs", "stripe_center"), Map.entry("ms", "stripe_middle"),
            Map.entry("drs", "stripe_downright"), Map.entry("dls", "stripe_downleft"), Map.entry("ss", "small_stripes"),
            Map.entry("cr", "cross"), Map.entry("sc", "straight_cross"), Map.entry("bt", "triangle_bottom"),
            Map.entry("tt", "triangle_top"), Map.entry("bts", "triangles_bottom"), Map.entry("tts", "triangles_top"),
            Map.entry("ld", "diagonal_left"), Map.entry("rd", "diagonal_up_right"), Map.entry("lud", "diagonal_up_left"),
            Map.entry("rud", "diagonal_right"), Map.entry("mc", "circle"), Map.entry("mr", "rhombus"), Map.entry("vh", "half_vertical"),
            Map.entry("hh", "half_horizontal"), Map.entry("vhr", "half_vertical_right"), Map.entry("hhb", "half_horizontal_bottom"),
            Map.entry("bo", "border"), Map.entry("cbo", "curly_border"), Map.entry("gra", "gradient"), Map.entry("gru", "gradient_up"),
            Map.entry("bri", "bricks"), Map.entry("glb", "globe"), Map.entry("cre", "creeper"), Map.entry("sku", "skull"),
            Map.entry("flo", "flower"), Map.entry("moj", "mojang"), Map.entry("pig", "piglin"));

    static boolean isColour(@Nullable String name) {
        return name != null && COLOURS.contains(name);
    }

    /** Null when it cannot be one. */
    public static @Nullable BannerPattern of(@Nullable String colour, @Nullable String name) {
        if (name == null || !isColour(colour) || !NAME.matcher(name).matches()) {
            return null;
        }
        return new BannerPattern(colour, name.startsWith(STANDARD) ? name.substring(STANDARD.length()) : name);
    }

    /** One as chunks have it, from any version of the game, or null. */
    static @Nullable BannerPattern read(@Nullable Object saved) {
        if (!(saved instanceof Map<?, ?> facts)) {
            return null;
        }
        if (facts.get("Pattern") instanceof String old) {
            int colour = facts.get("Color") instanceof Number number ? number.intValue() : 0;
            return of(COLOURS.get(Math.clamp(colour, 0, COLOURS.size() - 1)), OLD_NAMES.get(old));
        }
        // A command can also give one that no data pack knows
        Object name = facts.get("pattern") instanceof Map<?, ?> own ? own.get("asset_id") : facts.get("pattern");
        return of(facts.get("color") instanceof String colour ? colour : null, name instanceof String text ? text : null);
    }

    /** What a {@link BlockDetail} says of a banner with these, or null when it has none. Those that are null are left out. */
    public static @Nullable String look(@NotNull List<@Nullable BannerPattern> patterns) {
        StringBuilder look = new StringBuilder(BlockDetail.BANNER);
        int count = 0;
        for (BannerPattern pattern : patterns) {
            if (pattern != null && count < MOST) {
                look.append(count++ == 0 ? "" : " ").append(pattern.colour).append('=').append(pattern.name);
            }
        }
        return count == 0 ? null : look.toString();
    }

    /** All in a text that {@link #look} made, without its first word. */
    public static @NotNull List<BannerPattern> all(@NotNull String patterns) {
        List<BannerPattern> all = new ArrayList<>();
        for (String one : patterns.split(" ")) {
            int middle = one.indexOf('=');
            BannerPattern pattern = middle < 0 ? null : of(one.substring(0, middle), one.substring(middle + 1));
            if (pattern != null) {
                all.add(pattern);
            }
        }
        return all;
    }
}
