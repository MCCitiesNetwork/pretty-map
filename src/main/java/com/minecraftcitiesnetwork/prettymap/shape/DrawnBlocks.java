package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Says which blocks the game draws by code, alone or on top of their model, and with which model, picture and paint. */
final class DrawnBlocks {

    /** In degrees, as the game counts them. */
    private static final Map<String, Integer> TURN_OF = Map.of("south", 0, "west", 90, "north", 180, "east", 270);
    private static final double DEGREES_PER_ROTATION = 22.5;
    /** The colours of dyes. */
    private static final Map<String, Integer> DYES = Map.ofEntries(Map.entry("white", 0xf9fffe),
            Map.entry("orange", 0xf9801d), Map.entry("magenta", 0xc74ebd), Map.entry("light_blue", 0x3ab3da),
            Map.entry("yellow", 0xfed83d), Map.entry("lime", 0x80c71f), Map.entry("pink", 0xf38baa),
            Map.entry("gray", 0x474f52), Map.entry("light_gray", 0x9d9d97), Map.entry("cyan", 0x169c9c),
            Map.entry("purple", 0x8932b8), Map.entry("blue", 0x3c44aa), Map.entry("brown", 0x835432),
            Map.entry("green", 0x5e7c16), Map.entry("red", 0xb02e26), Map.entry("black", 0x1d1d21));
    private static final Map<String, String> SKULL_PICTURES = Map.of("skeleton", "skeleton/skeleton",
            "wither_skeleton", "skeleton/wither_skeleton", "zombie", "zombie/zombie", "creeper", "creeper/creeper",
            "dragon", "enderdragon/dragon", "piglin", "piglin/piglin", "player", "player/slim/steve");
    /** All heads of players look like this one. Whoever knows whose they are draws the right skin over it. */
    private static final Pattern SKULL = Pattern.compile("(" + String.join("|", SKULL_PICTURES.keySet()) + ")_(wall_)?(head|skull)");
    private static final Pattern BANNER = Pattern.compile("(\\w+?)_(wall_)?banner");
    private static final Pattern CHEST = Pattern.compile("(trapped_|ender_)?chest");
    /** Wax cannot be seen. */
    private static final Pattern COPPER = Pattern.compile("(?:waxed_)?(?:(exposed|weathered|oxidized)_)?copper_(chest|golem_statue)");
    private static final Pattern SHULKER_BOX = Pattern.compile("(?:(\\w+)_)?shulker_box");
    /** In blocks. */
    private static final double HALF_HEAD = .25;
    /** The game shows the sky of the End in this colour. */
    private static final int END_SKY = 0x4d8c8c;

    private DrawnBlocks() {
    }

    /** The picture of a head, such as that of a creeper. Null for a kind that is not known. */
    static @Nullable String skullPicture(@NotNull String kind) {
        String picture = SKULL_PICTURES.get(kind);
        return picture == null ? null : "entity/" + picture;
    }

    /** How the head of a player stands in this block, as {@link com.minecraftcitiesnetwork.prettymap.city.Looks#head} says it, or null. */
    static float @Nullable [] head(@NotNull String block, @NotNull Map<String, String> properties) {
        boolean isOnWall = block.equals("player_wall_head");
        if (!isOnWall && !block.equals("player_head")) {
            return null;
        }
        double turn = turn(properties);
        double[][] middle = {{0, 0, isOnWall ? -HALF_HEAD : 0}};
        double[][] turned = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        Geometry.rotate(middle, 1, -turn, new double[3]);
        Geometry.rotate(turned, 1, isOnWall ? 180 - turn : -turn, new double[3]);
        float[] all = new float[3 + 3 * 3];
        all[0] = (float) (.5 + middle[0][0]);
        all[1] = (float) (isOnWall ? 2 * HALF_HEAD : HALF_HEAD);
        all[2] = (float) (.5 + middle[0][2]);
        for (int i = 0; i < 3 * 3; i++) {
            all[3 + i] = (float) turned[i / 3][i % 3];
        }
        return all;
    }

    private static double turn(@NotNull Map<String, String> properties) {
        return properties.containsKey("rotation")
                ? Integer.parseInt(properties.get("rotation")) * DEGREES_PER_ROTATION
                : TURN_OF.getOrDefault(properties.getOrDefault("facing", "south"), 0);
    }

    /** Empty when the files of the game say all about the block. */
    static @NotNull List<Face> faces(@NotNull String block, @NotNull Map<String, String> properties, @NotNull ShapeTable table) {
        double turn = turn(properties);
        switch (block) {
            case "decorated_pot" -> {
                List<Face> faces = faces(table, DrawnModels.POT, 180 - turn, "decorated_pot/decorated_pot_base");
                faces.addAll(faces(table, DrawnModels.POT_SIDES, 180 - turn, "decorated_pot/decorated_pot_side"));
                return faces;
            }
            case "bell" -> {
                return faces(table, DrawnModels.BELL, 0, "bell/bell_body");
            }
            case "conduit" -> {
                return faces(table, DrawnModels.CONDUIT, 0, "conduit/base");
            }
            case "enchanting_table" -> {
                return faces(table, DrawnModels.CLOSED_BOOK, 0, "enchantment/enchanting_table_book");
            }
            case "lectern" -> {
                return "true".equals(properties.get("has_book"))
                        ? faces(table, DrawnModels.OPEN_BOOK, -turn, "enchantment/enchanting_table_book") : List.of();
            }
            case "end_portal" -> {
                return DrawnModels.END_PORTAL.faces(table, "entity/end_portal/end_portal", END_SKY);
            }
            case "end_gateway" -> {
                return DrawnModels.END_GATEWAY.faces(table, "entity/end_portal/end_portal", END_SKY);
            }
            default -> {
                return family(block, properties, turn, table);
            }
        }
    }

    /** Blocks of which there are several kinds. */
    private static @NotNull List<Face> family(@NotNull String block, @NotNull Map<String, String> properties, double turn,
                                              @NotNull ShapeTable table) {
        Matcher copper = COPPER.matcher(block);
        if (copper.matches()) {
            String stage = copper.group(1) == null ? "" : "_" + copper.group(1);
            return copper.group(2).equals("chest") ? chest("copper" + stage, properties, turn, table)
                    : faces(table, DrawnModels.golem(properties.getOrDefault("copper_golem_pose", "standing"))
                            .moved(8, 0, 8), 180 - turn, "copper_golem/copper_golem" + stage);
        }
        Matcher chest = CHEST.matcher(block);
        if (chest.matches()) {
            return chest(chest.group(1) == null ? "normal" : chest.group(1).replace("_", ""), properties, turn, table);
        }
        Matcher skull = SKULL.matcher(block);
        if (skull.matches()) {
            BoxModel model = DrawnModels.skull(skull.group(1));
            return faces(table, skull.group(2) == null ? model.moved(8, 0, 8) : model.turned(0, 180, 0).moved(8, 4, 4),
                    -turn, SKULL_PICTURES.get(skull.group(1)));
        }
        Matcher banner = BANNER.matcher(block);
        if (banner.matches() && DYES.containsKey(banner.group(1))) {
            return banner(DYES.get(banner.group(1)), banner.group(2) != null, turn, table);
        }
        Matcher shulker = SHULKER_BOX.matcher(block);
        if (shulker.matches()) {
            return shulkerBox(shulker.group(1), properties.getOrDefault("facing", "up"), table);
        }
        return List.of();
    }

    private static @NotNull List<Face> chest(@NotNull String picture, @NotNull Map<String, String> properties, double turn,
                                             @NotNull ShapeTable table) {
        return switch (properties.getOrDefault("type", "single")) {
            case "left" -> faces(table, DrawnModels.LEFT_CHEST, -turn, "chest/" + picture + "_left");
            case "right" -> faces(table, DrawnModels.RIGHT_CHEST, -turn, "chest/" + picture + "_right");
            default -> faces(table, DrawnModels.CHEST, -turn, "chest/" + picture);
        };
    }

    private static @NotNull List<Face> banner(int dye, boolean isOnWall, double turn, @NotNull ShapeTable table) {
        List<Face> faces = new ArrayList<>(standing(hung(isOnWall ? DrawnModels.WALL_BANNER_BAR : DrawnModels.BANNER_POLE), -turn)
                .faces(table, "entity/banner/banner_base", Pictures.UNPAINTED));
        faces.addAll(standing(hung(isOnWall ? DrawnModels.WALL_BANNER_CLOTH : DrawnModels.BANNER_CLOTH), -turn)
                .faces(table, "entity/banner/base", dye));
        return faces;
    }

    /** The game has banners upside down, and larger than they are. */
    private static @NotNull BoxModel hung(@NotNull BoxModel banner) {
        return banner.scaled(2 / 3.).turned(180, 0, 0).moved(8, 0, 8);
    }

    private static @NotNull List<Face> shulkerBox(@Nullable String colour, @NotNull String facing, @NotNull ShapeTable table) {
        BoxModel upright = DrawnModels.SHULKER_BOX;
        BoxModel turned = switch (facing) {
            case "down" -> upright.turned(180, 0, 0);
            case "north" -> upright.turned(0, 0, 180).turned(90, 0, 0);
            case "south" -> upright.turned(90, 0, 0);
            case "west" -> upright.turned(0, 0, 90).turned(90, 0, 0);
            case "east" -> upright.turned(0, 0, -90).turned(90, 0, 0);
            default -> upright;
        };
        return turned.moved(8, 8, 8).faces(table, "entity/shulker/shulker" + (colour == null ? "" : "_" + colour),
                Pictures.UNPAINTED);
    }

    private static @NotNull List<Face> faces(@NotNull ShapeTable table, @NotNull BoxModel model, double turn,
                                             @NotNull String picture) {
        return standing(model, turn).faces(table, "entity/" + picture, Pictures.UNPAINTED);
    }

    /** Turned around the middle of its block. */
    private static @NotNull BoxModel standing(@NotNull BoxModel model, double turn) {
        return model.moved(-8, 0, -8).turned(0, turn, 0).moved(8, 0, 8);
    }
}
