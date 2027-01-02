package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.build.DrawingRules;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * What stands in server.yml: how the map is drawn, and what the game knows of it.
 *
 * @param redrawSamePlaceEvery  in seconds
 * @param waitWhileNobodyLooks  in seconds
 * @param playerHeads           whether the heads of players show their skins
 * @param bannerPatterns        whether banners show their patterns
 * @param signText              whether pages show what stands on signs
 * @param paintings             whether paintings show
 * @param itemFrames            whether item frames show, with what is in them
 * @param mapsInFrames          whether maps in item frames show what is on them
 * @param displays              whether displays of items and blocks show
 * @param displayText           whether displays of text show
 * @param headsFrom             the website that knows which skins players have, as in {@link SkinWebsites}
 * @param skinsFrom             the website that has the pictures of skins
 * @param hideBlocks            names of blocks, with their namespace
 * @param mapFolder             where the map lies, or an empty text for its usual place
 * @param gameMenu              the name of the map in the pause menu, an empty text for none, or null for that of the page
 */
@ConfigSerializable
public record ServerSettings(
        @Setting("accept-mojang-download") boolean acceptMojangDownload,
        @Setting("core-percent") int corePercent,
        @Setting("core-percent-while-busy") int corePercentWhileBusy,
        @Setting("pause-above-mspt") double pauseAboveMspt,
        @Setting("redraw-same-place-every") @Nullable Double redrawSamePlaceEvery,
        @Setting("wait-while-nobody-looks") @Nullable Integer waitWhileNobodyLooks,
        @Setting("night") @Nullable Boolean night,
        @Setting("player-heads") @Nullable Boolean playerHeads,
        @Setting("banner-patterns") @Nullable Boolean bannerPatterns,
        @Setting("sign-text") @Nullable Boolean signText,
        @Setting("paintings") @Nullable Boolean paintings,
        @Setting("item-frames") @Nullable Boolean itemFrames,
        @Setting("maps-in-frames") @Nullable Boolean mapsInFrames,
        @Setting("displays") @Nullable Boolean displays,
        @Setting("display-text") @Nullable Boolean displayText,
        @Setting("heads-from") @Nullable String headsFrom,
        @Setting("skins-from") @Nullable String skinsFrom,
        @Setting("hide-blocks") @Nullable List<String> hideBlocks,
        @Setting("resource-packs") @Required @NotNull List<String> resourcePacks,
        @Setting("map-folder") @Nullable String mapFolder,
        @Setting("game-menu") @Nullable String gameMenu,
        @Setting("aliases") @Nullable List<String> aliases
) {

    private static final int DEFAULT_PERCENT = 50;
    private static final int DEFAULT_PERCENT_WHILE_BUSY = 5;
    /** In milliseconds for each tick, of which the server has 50. */
    private static final double DEFAULT_MSPT = 45;
    private static final double LEAST_MSPT = 10;
    private static final double MOST_MSPT = 50;
    /** More often would show nobody more, and take time from others who build. */
    private static final double LEAST_REST = .4;
    private static final int DEFAULT_WAIT = 30;
    private static final int HOUR = 3600;
    private static final double MILLIS = 1000;
    private static final List<String> DEFAULT_ALIASES = List.of("map");

    public ServerSettings {
        // A number that is missing arrives as 0. There is no highest one, as BuildThreads looks at how many cores there are
        corePercent = corePercent <= 0 ? DEFAULT_PERCENT : corePercent;
        corePercentWhileBusy = Math.min(corePercent, corePercentWhileBusy <= 0 ? DEFAULT_PERCENT_WHILE_BUSY : corePercentWhileBusy);
        pauseAboveMspt = pauseAboveMspt > 0 ? Math.clamp(pauseAboveMspt, LEAST_MSPT, MOST_MSPT) : DEFAULT_MSPT;
        redrawSamePlaceEvery = redrawSamePlaceEvery == null || !(redrawSamePlaceEvery >= LEAST_REST) ? LEAST_REST
                : Math.min(HOUR, redrawSamePlaceEvery);
        waitWhileNobodyLooks = waitWhileNobodyLooks == null ? DEFAULT_WAIT : Math.clamp(waitWhileNobodyLooks, 0, HOUR);
        night = night == null || night;
        playerHeads = playerHeads == null || playerHeads;
        bannerPatterns = bannerPatterns == null || bannerPatterns;
        signText = signText == null || signText;
        paintings = paintings == null || paintings;
        itemFrames = itemFrames == null || itemFrames;
        mapsInFrames = mapsInFrames == null || mapsInFrames;
        displays = displays == null || displays;
        // As with signs
        displayText = displayText == null || displayText;
        SkinWebsites websites = SkinWebsites.of(headsFrom, skinsFrom, problem -> { });
        headsFrom = websites.players();
        skinsFrom = websites.skins();
        hideBlocks = hideBlocks == null ? List.of() : hideBlocks.stream().map(ServerSettings::blockName)
                .filter(name -> !name.isEmpty()).distinct().sorted().toList();
        resourcePacks = resourcePacks.stream().map(String::strip).filter(pack -> !pack.isEmpty()).toList();
        mapFolder = mapFolder == null ? "" : mapFolder.strip();
        gameMenu = gameMenu == null ? null : gameMenu.strip();
        aliases = (aliases == null ? DEFAULT_ALIASES : aliases).stream().map(ServerSettings::commandName)
                .filter(name -> !name.isEmpty()).distinct().toList();
    }

    /** What people type after the slash, which some will write as well. A command cannot have spaces. */
    private static @NotNull String commandName(@NotNull String written) {
        return written.replaceAll("^/+|\\s", "").toLowerCase(Locale.ROOT);
    }

    /** As worlds have it. */
    private static @NotNull String blockName(@NotNull String written) {
        String name = written.strip().toLowerCase(Locale.ROOT);
        return name.isEmpty() || name.contains(":") ? name : "minecraft:" + name;
    }

    /** For the thread that draws. */
    public @NotNull DrawingRules drawing() {
        Set<BlockDetail.Kind> details = EnumSet.noneOf(BlockDetail.Kind.class);
        if (this.playerHeads) {
            details.add(BlockDetail.Kind.HEAD);
        }
        if (this.bannerPatterns) {
            details.add(BlockDetail.Kind.BANNER);
        }
        if (this.signText) {
            details.add(BlockDetail.Kind.SIGN);
        }
        if (this.paintings) {
            details.add(BlockDetail.Kind.PAINTING);
        }
        if (this.itemFrames) {
            details.add(BlockDetail.Kind.FRAME);
        }
        if (this.itemFrames && this.mapsInFrames) {
            details.add(BlockDetail.Kind.MAP);
        }
        if (this.displays) {
            details.add(BlockDetail.Kind.DISPLAY);
        }
        if (this.displayText) {
            details.add(BlockDetail.Kind.TEXT);
        }
        return new DrawingRules(this.corePercent, this.corePercentWhileBusy, Math.round(this.redrawSamePlaceEvery * MILLIS),
                Math.round(this.waitWhileNobodyLooks * MILLIS), this.night, details);
    }

    /** Who is asked for the skins of heads, those of items as well. */
    public @NotNull SkinWebsites skinWebsites() {
        return new SkinWebsites(this.headsFrom, this.skinsFrom);
    }

    /** The same for heads that stand in the world. Nobody while those do not show. */
    public @NotNull SkinWebsites placedHeadsFrom() {
        return this.playerHeads ? skinWebsites() : SkinWebsites.NONE;
    }

    /** The same after the owner has agreed to the download. */
    @NotNull ServerSettings accepted() {
        return new ServerSettings(true, this.corePercent, this.corePercentWhileBusy, this.pauseAboveMspt, this.redrawSamePlaceEvery,
                this.waitWhileNobodyLooks, this.night, this.playerHeads, this.bannerPatterns, this.signText, this.paintings, this.itemFrames, this.mapsInFrames, this.displays, this.displayText, this.headsFrom, this.skinsFrom,
                this.hideBlocks, this.resourcePacks, this.mapFolder, this.gameMenu, this.aliases);
    }
}
