package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.marker.bukkit.ItemReader;
import com.minecraftcitiesnetwork.prettymap.settings.PlainText;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import me.angeschossen.lands.api.flags.type.Flags;
import me.angeschossen.lands.api.land.Area;
import me.angeschossen.lands.api.land.Container;
import me.angeschossen.lands.api.land.Land;
import me.angeschossen.lands.api.land.LandCategory;
import me.angeschossen.lands.api.land.enums.LandType;
import me.angeschossen.lands.api.memberholder.MemberHolder;
import me.angeschossen.lands.api.nation.Nation;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Copies what is shown out of Lands. Whatever must not be told is not even asked for. Main thread only, as Lands promises other
 * threads no more than to look up what is at one place.
 */
final class LandReader {

    private static final int ALL_COLOURS = 0xFFFFFF;
    private static final int MOST_NAMES = 20_000;

    private final NewerLands newer;
    private final Function<Location, @Nullable Area> areaAt;
    /** By names with their codes, as reading those takes time and all lands are read again and again. */
    private final Map<String, Optional<Integer>> colours = new HashMap<>();
    private final boolean wantsNames;
    private final boolean wantsTitle;
    private final boolean wantsTag;
    private final boolean wantsIcon;
    private final boolean showsOwners;
    private final boolean wantsBank;
    private final boolean wantsUpkeep;
    private final boolean wantsAllies;
    private final boolean wantsEnemies;

    /** @param areaAt the part of a land that is at some place, or null */
    LandReader(@NotNull LandSettings settings, @NotNull NewerLands newer, @NotNull Function<Location, @Nullable Area> areaAt) {
        this.newer = newer;
        this.areaAt = areaAt;
        LandTexts texts = settings.texts();
        this.wantsNames = settings.showsMembers() && texts.want("names");
        this.wantsTitle = texts.want("title");
        this.wantsTag = texts.want("tag");
        this.wantsIcon = settings.icons().containsValue(LandSettings.FROM_LANDS);
        this.showsOwners = settings.showsOwners();
        this.wantsBank = settings.showsMoney() && texts.want("bank");
        this.wantsUpkeep = settings.showsMoney() && texts.want("upkeep");
        this.wantsAllies = texts.want("allies");
        this.wantsEnemies = texts.want("enemies");
    }

    /** @param worlds the names of the worlds of which anything shows */
    @NotNull LandFacts land(@NotNull Land land, @NotNull Set<String> worlds) {
        LandFacts.Kind kind = kind(land.getLandType());
        Nation nation = land.getNation();
        LandCategory category = land.getCategory();
        LandFacts.Spot spawn = publicSpawn(land);
        double upkeep = this.wantsUpkeep ? land.getUpkeepCosts() : 0;
        boolean isOfServer = kind == LandFacts.Kind.ADMIN;
        Facts facts = facts(land, isOfServer, isOfServer ? land.getMembersAmount() : land.getPlayersAmount());
        return new LandFacts(facts, kind, !isOfServer || this.newer.isListed(land),
                nation == null ? null : this.newer.id(nation), spawn, category == null ? "" : PlainText.of(category.getName()),
                this.wantsTitle ? PlainText.of(land.getTitleMessage(null)) : "",
                this.wantsIcon ? ItemReader.icon(this.newer.icon(land), this.showsOwners ? null : facts.owner()) : null, upkeep > 0 ? upkeep : null, chunks(land, worlds));
    }

    @NotNull NationFacts nation(@NotNull Nation nation) {
        Land capital = nation.getCapital();
        boolean isOfServer = kind(capital.getLandType()) == LandFacts.Kind.ADMIN;
        return new NationFacts(facts(nation, isOfServer, nation.getPlayersAmount()), this.newer.id(capital));
    }

    private static @NotNull LandFacts.Kind kind(@NotNull LandType type) {
        if (type == LandType.ADMIN) {
            return LandFacts.Kind.ADMIN;
        }
        return type == LandType.CAMP ? LandFacts.Kind.CAMP : LandFacts.Kind.LAND;
    }

    /** @param isOfServer then its owner is nobody in particular */
    private @NotNull Facts facts(@NotNull MemberHolder of, boolean isOfServer, int members) {
        return new Facts(this.newer.id(of), PlainText.of(of.getName()), this.wantsTag ? PlainText.of(of.getTag()) : "", colour(of),
                isOfServer ? null : of.getOwnerUID(), members, of.getCreationTime(), PlainText.of(of.getLevel().getName()),
                this.wantsBank ? of.getBalance() : null, this.wantsNames ? List.<UUID>copyOf(of.getTrustedPlayers()) : List.of(),
                this.wantsAllies ? ids(of.getAllies()) : List.of(), this.wantsEnemies ? ids(of.getEnemies()) : List.of());
    }

    private @NotNull List<String> ids(@NotNull Collection<? extends MemberHolder> of) {
        return of.stream().map(this.newer::id).toList();
    }

    /** What Lands has for web maps can be one colour for all, as its owner chose, so the colour of the name comes first. */
    private @Nullable Integer colour(@NotNull MemberHolder of) {
        if (this.colours.size() > MOST_NAMES) {
            this.colours.clear();
        }
        Integer ofName = this.colours.computeIfAbsent(of.getColorName(), name -> Optional.ofNullable(PlainText.colourOf(name))).orElse(null);
        if (ofName != null) {
            return ofName;
        }
        Integer fill = of.getWebMapFillColor();
        Integer colour = fill == null ? of.getWebMapBorderColor() : fill;
        return colour == null ? null : colour & ALL_COLOURS;
    }

    /** Null unless all that Lands asks for before it takes a visitor there is given. */
    private @Nullable LandFacts.Spot publicSpawn(@NotNull Land land) {
        Location spawn = land.getSpawn();
        World world = spawn == null ? null : worldOf(spawn);
        if (world == null || !this.newer.hasPublicSpawn(land) || !letsVisitorsCome(land.getDefaultArea())
                || !letsVisitorsCome(this.areaAt.apply(spawn))) {
            return null;
        }
        return new LandFacts.Spot(world.getName(), spawn.getX(), spawn.getY(), spawn.getZ());
    }

    private static @Nullable World worldOf(@NotNull Location place) {
        try {
            return place.getWorld();
        } catch (IllegalArgumentException ex) {
            // It was unloaded, and the place only says so in this way
            return null;
        }
    }

    private static boolean letsVisitorsCome(@Nullable Area area) {
        return area != null && Flags.SPAWN_TELEPORT != null && Flags.LAND_ENTER != null
                && area.getVisitorRole().hasFlag(Flags.SPAWN_TELEPORT) && area.getVisitorRole().hasFlag(Flags.LAND_ENTER);
    }

    private static @NotNull Map<String, long[]> chunks(@NotNull Land land, @NotNull Set<String> worlds) {
        Map<String, long[]> chunks = new HashMap<>();
        for (Container container : land.getContainers()) {
            String world = container.getWorld().getName();
            if (worlds.contains(world)) {
                chunks.put(world, container.getChunks().stream().mapToLong(chunk -> Blocks.at(chunk.getX(), chunk.getZ())).toArray());
            }
        }
        return chunks;
    }
}
