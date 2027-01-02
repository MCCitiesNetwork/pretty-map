package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What changes about blocks without being seen, such as how old sugar cane is, or how far leaves are from their trunk. These
 * properties are taken as they are in a new block. Otherwise a city is drawn again all day while nobody builds.
 */
final class Unseen {

    /**
     * @param mayVary whether blocks of this kind can differ without being seen
     */
    record Kind(@NotNull String name, boolean mayVary) {
    }

    /**
     * @param usual  all properties of a new block, in the order of the alphabet as in the files, which leave them out
     * @param unseen those that the game's own models do not ask for
     */
    private record Rule(@NotNull String usual, @NotNull Set<String> unseen) {
    }

    private static final Rule AGE = new Rule("age=0", Set.of("age"));
    private static final Rule TRIGGERED = new Rule("facing=north,triggered=false", Set.of("triggered"));

    private static final Map<String, Rule> BLOCKS = Map.ofEntries(
            Map.entry("bamboo", new Rule("age=0,leaves=none,stage=0", Set.of("stage"))),
            Map.entry("bell", new Rule("attachment=floor,facing=north,powered=false", Set.of("powered"))),
            Map.entry("bubble_column", new Rule("drag=true", Set.of("drag"))),
            Map.entry("cactus", AGE),
            Map.entry("cave_vines", new Rule("age=0,berries=false", Set.of("age"))),
            Map.entry("daylight_detector", new Rule("inverted=false,power=0", Set.of("power"))),
            Map.entry("dispenser", TRIGGERED),
            Map.entry("dropper", TRIGGERED),
            Map.entry("fire", new Rule("age=0,east=false,north=false,south=false,up=false,west=false", Set.of("age"))),
            Map.entry("hopper", new Rule("enabled=true,facing=down", Set.of("enabled"))),
            Map.entry("jukebox", new Rule("has_record=false", Set.of("has_record"))),
            Map.entry("kelp", AGE),
            Map.entry("lectern", new Rule("facing=north,has_book=false,powered=false", Set.of("has_book", "powered"))),
            Map.entry("mangrove_propagule", new Rule("age=0,hanging=false,stage=0,waterlogged=false", Set.of("stage"))),
            Map.entry("scaffolding", new Rule("bottom=false,distance=7,waterlogged=false", Set.of("distance"))),
            Map.entry("sugar_cane", AGE),
            Map.entry("target", new Rule("power=0", Set.of("power"))),
            Map.entry("tnt", new Rule("unstable=false", Set.of("unstable"))),
            Map.entry("twisting_vines", AGE),
            Map.entry("weeping_vines", AGE));

    /** For all blocks whose names end like this. */
    private static final Map<String, Rule> ENDINGS = Map.of(
            "_bed", new Rule("facing=north,occupied=false,part=foot", Set.of("occupied")),
            "_door", new Rule("facing=north,half=lower,hinge=left,open=false,powered=false", Set.of("powered")),
            "_fence_gate", new Rule("facing=north,in_wall=false,open=false,powered=false", Set.of("powered")),
            "_leaves", new Rule("distance=7,persistent=false,waterlogged=false", Set.of("distance", "persistent")),
            "_sapling", new Rule("stage=0", Set.of("stage")),
            "_trapdoor", new Rule("facing=north,half=bottom,open=false,powered=false,waterlogged=false", Set.of("powered")));

    private static final String GAME = "minecraft:";
    private static final String FARMLAND = GAME + "farmland[moisture=";
    /** Only as wet as it can be does it look wet. */
    private static final String WET = FARMLAND + "7]";

    /** There are only so many kinds of block, and each comes up in thousands of chunks. */
    private static final Map<String, Kind> KNOWN = new ConcurrentHashMap<>();

    private Unseen() {
    }

    /** The kind of block that looks the same and has nothing unusual that nobody sees. */
    static @NotNull Kind kind(@NotNull String name) {
        Kind known = KNOWN.get(name);
        if (known == null) {
            known = find(name);
            KNOWN.put(name, known);
        }
        return known;
    }

    private static @NotNull Kind find(@NotNull String name) {
        int end = name.indexOf('[');
        String block = end < 0 ? name : name.substring(0, end);
        if (block.equals(GAME + "farmland")) {
            return new Kind(name.equals(WET) ? name : block, true);
        }
        Rule rule = rule(block);
        if (rule == null || end < 0) {
            return new Kind(name, rule != null);
        }
        Map<String, String> usual = new HashMap<>();
        for (String pair : rule.usual.split(",")) {
            usual.put(pair.substring(0, pair.indexOf('=')), pair);
        }
        String[] pairs = name.substring(end + 1, name.length() - 1).split(",");
        for (int i = 0; i < pairs.length; i++) {
            String property = pairs[i].substring(0, Math.max(0, pairs[i].indexOf('=')));
            if (rule.unseen.contains(property)) {
                pairs[i] = usual.get(property);
            }
        }
        String properties = String.join(",", pairs);
        return new Kind(properties.equals(rule.usual) ? block : block + "[" + properties + "]", true);
    }

    private static @Nullable Rule rule(@NotNull String block) {
        if (!block.startsWith(GAME)) {
            return null;
        }
        Rule rule = BLOCKS.get(block.substring(GAME.length()));
        if (rule != null) {
            return rule;
        }
        return ENDINGS.entrySet().stream().filter(ending -> block.endsWith(ending.getKey())).map(Map.Entry::getValue)
                .findAny().orElse(null);
    }
}
