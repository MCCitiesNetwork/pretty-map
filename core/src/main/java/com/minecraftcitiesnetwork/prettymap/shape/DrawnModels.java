package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/**
 * The models that the game has in its code and not in its files, with the game's own numbers: a box is its sides, its
 * place on the picture, its first corner and its size. They stand in their block as if it looked south.
 */
final class DrawnModels {

    private static final String ALL = BoxModel.ALL;

    /** The lid lies over the topmost row of the box below it, and neither shows its inside. */
    static final BoxModel CHEST = BoxModel.on(64, 64)
            .box("wedns", 0, 19, 1, 0, 1, 14, 9, 14)
            .box("weuns", 0, 0, 1, 9, 1, 14, 5, 14)
            .box("wedus", 0, 0, 7, 7, 15, 2, 4, 1);
    /** Halves of a double chest are open where they meet. */
    static final BoxModel LEFT_CHEST = BoxModel.on(64, 64)
            .box("edns", 0, 19, 0, 0, 1, 15, 9, 14)
            .box("euns", 0, 0, 0, 9, 1, 15, 5, 14)
            .box("edus", 0, 0, 0, 7, 15, 1, 4, 1);
    static final BoxModel RIGHT_CHEST = BoxModel.on(64, 64)
            .box("wdns", 0, 19, 1, 0, 1, 15, 9, 14)
            .box("wuns", 0, 0, 1, 9, 1, 15, 5, 14)
            .box("wdus", 0, 0, 15, 7, 15, 1, 4, 1);

    /** All four sides of a shulker box wear the picture of one: they hardly differ, and there are 17 colours. */
    private static final BoxModel SHULKER_SIDE = BoxModel.on(64, 64)
            .box("n", 0, 0, -8, -16, -8, 16, 12, 16)
            .box("n", 0, 28, -8, -8, -8, 16, 8, 16);
    /** Around its middle, and looking up. The game has it upside down. */
    static final BoxModel SHULKER_BOX = BoxModel.on(64, 64)
            .box("d", 0, 0, -8, -16, -8, 16, 12, 16)
            .box("u", 0, 28, -8, -8, -8, 16, 8, 16)
            .with(SHULKER_SIDE).with(SHULKER_SIDE.turned(0, 90, 0))
            .with(SHULKER_SIDE.turned(0, 180, 0)).with(SHULKER_SIDE.turned(0, 270, 0))
            .moved(0, 8, 0).turned(180, 0, 0);

    private static final BoxModel SKULL = BoxModel.on(64, 32).box(ALL, 0, 0, -4, -8, -4, 8, 8, 8);
    private static final BoxModel HAIRY_SKULL = BoxModel.on(64, 64).box(ALL, 0, 0, -4, -8, -4, 8, 8, 8)
            .box(ALL, 32, 0, -4, -8, -4, 8, 8, 8, .25);
    private static final BoxModel PIGLIN_SKULL = BoxModel.on(64, 64)
            .box(ALL, 0, 0, -5, -8, -4, 10, 8, 8)
            .box(ALL, 31, 1, -2, -4, -5, 4, 4, 1)
            .box(ALL, 2, 4, 2, -2, -5, 1, 2, 1)
            .box(ALL, 2, 0, -3, -2, -5, 1, 2, 1)
            .with(BoxModel.on(64, 64).box(ALL, 51, 6, 0, 0, -2, 1, 5, 4).turned(0, 0, -40.1).moved(4.5, -6, 0))
            .with(BoxModel.on(64, 64).box(ALL, 39, 6, -1, 0, -2, 1, 5, 4).turned(0, 0, 40.1).moved(-4.5, -6, 0));
    private static final BoxModel DRAGON_HORN = BoxModel.on(256, 256)
            .box(ALL, 0, 0, 3, -12, -4, 2, 4, 6)
            .box(ALL, 112, 0, 3, -3, -22, 2, 2, 4);
    private static final BoxModel DRAGON_SKULL = BoxModel.on(256, 256)
            .box(ALL, 176, 44, -6, -1, -24, 12, 5, 16)
            .box(ALL, 112, 30, -8, -8, -10, 16, 16, 16)
            .with(DRAGON_HORN).with(DRAGON_HORN.mirrored())
            .with(BoxModel.on(256, 256).box(ALL, 176, 65, -6, 0, -16, 12, 4, 16).turned(11.5, 0, 0).moved(0, 4, -8))
            .scaled(.75).moved(0, -7.99, 0);

    static final BoxModel BANNER_POLE = BoxModel.on(64, 64)
            .box("wens", 44, 0, -1, -42, -1, 2, 42, 2)
            .box(ALL, 0, 42, -10, -44, -1, 20, 2, 2);
    static final BoxModel BANNER_CLOTH = BoxModel.on(64, 64).box(ALL, 0, 0, -10, -44, -2, 20, 40, 1);
    static final BoxModel WALL_BANNER_BAR = BoxModel.on(64, 64).box(ALL, 0, 42, -10, -20.5, 9.5, 20, 2, 2);
    static final BoxModel WALL_BANNER_CLOTH = BoxModel.on(64, 64).box(ALL, 0, 0, -10, -20.5, 8.5, 20, 40, 1);

    static final BoxModel BELL = BoxModel.on(32, 32)
            .box(ALL, 0, 0, 5, 6, 5, 6, 7, 6)
            .box(ALL, 0, 13, 4, 4, 4, 8, 2, 8);

    static final BoxModel POT = BoxModel.on(32, 32)
            .box("weuns", 0, 0, 4, 17, 4, 8, 3, 8, -.1)
            .box("weuns", 0, 5, 5, 20, 5, 6, 1, 6, .2)
            .turned(180, 0, 0).moved(0, 37, 16)
            .box("u", -14, 13, 1, 16, 1, 14, 0, 14)
            .box("d", -14, 13, 1, 0, 1, 14, 0, 14);
    private static final BoxModel POT_SIDE = BoxModel.on(16, 16).box("n", 1, 0, 0, 0, 0, 14, 16, 0);
    static final BoxModel POT_SIDES = POT_SIDE.turned(0, 0, 180).moved(15, 16, 1)
            .with(POT_SIDE.turned(0, -90, 180).moved(1, 16, 1))
            .with(POT_SIDE.turned(0, 90, 180).moved(15, 16, 15))
            .with(POT_SIDE.turned(180, 0, 0).moved(1, 16, 15));

    /** Waits for somebody to come near. */
    static final BoxModel CLOSED_BOOK = book(0).turned(0, 0, 80).moved(8, 13.6, 8);
    /** Lies on a lectern. */
    static final BoxModel OPEN_BOOK = book(86).moved(0, -2, 0).turned(0, 0, 67.5).turned(0, -90, 0).moved(8, 17, 8);

    private static final BoxModel GOLEM = BoxModel.on(64, 64);

    static final BoxModel CONDUIT = BoxModel.on(32, 16).box(ALL, 0, 0, 5, 5, 5, 6, 6, 6);

    /** Nobody can say where a portal leads, so it is as dark as the sky behind it. */
    static final BoxModel END_PORTAL = BoxModel.on(256, 256).box("du", 0, 0, 0, 6, 0, 16, 6, 16);
    static final BoxModel END_GATEWAY = BoxModel.on(256, 256).box(ALL, 0, 0, 0, 0, 0, 16, 16, 16);

    private DrawnModels() {
    }

    /** @param open how far each half is turned away from the closed book, in degrees */
    private static @NotNull BoxModel book(double open) {
        BoxModel sheet = BoxModel.on(64, 32);
        double apart = Math.sin(Math.toRadians(open));
        return sheet.box("ns", 0, 0, -6, -5, 0, 6, 10, 0).turned(0, 180 + open, 0).moved(0, 0, -1)
                .with(sheet.box("ns", 16, 0, 0, -5, 0, 6, 10, 0).turned(0, -open, 0).moved(0, 0, 1))
                .with(sheet.box("ns", 12, 0, -1, -5, 0, 2, 10, 0).turned(0, 90, 0))
                .with(sheet.box(ALL, 0, 10, 0, -4, -.99, 5, 8, 1).turned(0, open, 0).moved(apart, 0, 0))
                .with(sheet.box(ALL, 12, 10, 0, -4, -.01, 5, 8, 1).turned(0, -open, 0).moved(apart, 0, 0));
    }

    /** @param kind as in the name of the block. It stands on its neck, in the middle of the origin, and looks north */
    static @NotNull BoxModel skull(@NotNull String kind) {
        BoxModel model = switch (kind) {
            case "player", "zombie" -> HAIRY_SKULL;
            case "piglin" -> PIGLIN_SKULL;
            case "dragon" -> DRAGON_SKULL;
            default -> SKULL;
        };
        return model.turned(0, 0, 180);
    }

    /** @param pose as the block names it. Stands on its feet in the middle of the origin, and looks north */
    static @NotNull BoxModel golem(@NotNull String pose) {
        BoxModel model = switch (pose) {
            case "running" -> golemHead(-5.1, -5).moved(.7, -5.6, -1.8)
                    .with(GOLEM.box(ALL, 0, 15, -4.02, -6.116, -3.5, 8, 6, 6).turned(6.9, -.4, -4.5).moved(1.1, .1, .7))
                    .with(GOLEM.box(ALL, 36, 16, -3.052, -1.11, -2.036, 3, 10, 4).turned(57.5, 0, 0).moved(-3.3, -6.248, -1.62))
                    .with(GOLEM.box(ALL, 50, 16, .032, -1.1, -2, 3, 10, 4).turned(-49.9, -3.1, -2.6).moved(4.732, -6, 0))
                    .moved(-1.064, -5, 0)
                    .with(GOLEM.box(ALL, 0, 27, -1.856, -.1, -1.09, 4, 5, 4).turned(-50, 0, 0).moved(-2.016, -5, -.9))
                    .with(GOLEM.box(ALL, 16, 27, -2.088, -.1, -2, 4, 5, 4).turned(45, 0, 0).moved(1.936, -5, 0));
            case "sitting" -> golemHead(-3, -7.325).moved(0, -6, -.2)
                    .with(GOLEM.box(ALL, 0, 15, -4, -3, -3.525, 8, 6, 6))
                    .with(GOLEM.box(ALL, 36, 16, -3.075, -.973, -1.997, 3, 10, 4).turned(-60, 0, 0).moved(0, .089, .12)
                            .turned(25, 0, 0).moved(-4, -5.6, -1.8))
                    .with(GOLEM.box(ALL, 50, 16, .075, -1.044, -1.9, 3, 10, 4).turned(-60, 0, 0).moved(0, -.002, -.081)
                            .turned(25, 0, 0).moved(4, -5.6, -1.7))
                    .with(GOLEM.box(ALL, 3, 19, -3, -4, -4.525, 6, 1, 6))
                    .with(GOLEM.box(ALL, 3, 18, -4, -3, -2.2, 8, 6, 3).turned(0, 0, 180).moved(0, -1, -4.325))
                    .moved(0, -3, 2.325)
                    .with(GOLEM.box(ALL, 0, 27, -2, .975, 0, 4, 5, 4).turned(-90, 0, 0).moved(-2.05, -4, -1))
                    .with(GOLEM.box(ALL, 16, 27, -2, .975, 0, 4, 5, 4).turned(-90, 0, 0).moved(2.05, -4, -1));
            case "star" -> golemHead(-5, -5).moved(0, -6, 0)
                    .with(GOLEM.box(ALL, 0, 15, -4, -6, -3, 8, 6, 6))
                    .with(GOLEM.box(ALL, 36, 16, -1.5, -5, -2, 3, 10, 4).turned(0, 0, 110).moved(-3, -5, 0))
                    .with(GOLEM.box(ALL, 50, 16, -1.5, -5, -2, 3, 10, 4).turned(0, 0, -110).moved(3, -5, 0))
                    .moved(0, -5, 0)
                    .with(GOLEM.box(ALL, 0, 27, -2, -2.5, -2, 4, 5, 4).turned(0, 0, 15).moved(-2.65, -3, .01))
                    .with(GOLEM.box(ALL, 16, 27, -2, -2.5, -2, 4, 5, 4).turned(0, 0, -15).moved(2.65, -3, 0));
            default -> golemHead(-5, -5).moved(0, -6, 0)
                    .with(GOLEM.box(ALL, 0, 15, -4, -6, -3, 8, 6, 6))
                    .with(GOLEM.box(ALL, 36, 16, -3, -1, -2, 3, 10, 4).moved(-4, -6, 0))
                    .with(GOLEM.box(ALL, 50, 16, 0, -1, -2, 3, 10, 4).moved(4, -6, 0))
                    .moved(0, -5, 0)
                    .with(GOLEM.box(ALL, 0, 27, -4, 0, -2, 4, 5, 4).moved(0, -5, 0))
                    .with(GOLEM.box(ALL, 16, 27, 0, 0, -2, 4, 5, 4).moved(0, -5, 0));
        };
        return model.turned(0, 0, 180);
    }

    /** With nose, rod and ball. It lies as the first corner says, and its middle over that of the body. */
    private static @NotNull BoxModel golemHead(double y, double z) {
        return GOLEM.box(ALL, 0, 0, -4, y, z, 8, 5, 10, .015)
                .box(ALL, 56, 0, -1, y + 3, z - 1, 2, 3, 2)
                .box(ALL, 37, 8, -1, y - 4, z + 4, 2, 4, 2, -.015)
                .box(ALL, 37, 0, -2, y - 8, z + 3, 4, 4, 4, -.015);
    }
}
