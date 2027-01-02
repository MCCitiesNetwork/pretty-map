package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.marker.bukkit.ItemReader;
import com.minecraftcitiesnetwork.prettymap.settings.PlainText;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import me.angeschossen.lands.api.flags.type.Flags;
import me.angeschossen.lands.api.land.Area;
import me.angeschossen.lands.api.land.ChunkCoordinate;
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
 * threads no more than to look up what is at one place. What has nothing to do with Lands any more, such as taking the colours out of
 * names, is left to whoever takes the facts.
 */
final class LandReader {

    private static final int ALL_COLOURS = 0xFFFFFF;
    private static final int MOST_NAMES = 20_000;
    /** How many chunks to read in one step. */
    private static final int CHUNKS = 500;

    /** The chunks of a land in one world. */
    private static final class Chunks {
        private final Object[] from;
        private final long[] to;
        private int count;

        private Chunks(@NotNull Object @NotNull [] from) {
            this.from = from;
            this.to = new long[from.length];
        }
    }

    private final NewerLands newer;
    private final Function<Location, @Nullable Area> areaAt;
    /** By names with their codes, as reading those takes time and all lands are read again and again. Not for the main thread. */
    private final Map<String, Optional<Integer>> colours = new HashMap<>();
    /** The chunks of the land that was read last. */
    private final Deque<Chunks> chunksLeft = new ArrayDeque<>();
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

    /** Reads some of the chunks of the lands that were read before, as one can have very many. Returns whether there were any. */
    boolean readChunks() {
        Chunks chunks = this.chunksLeft.peek();
        if (chunks == null) {
            return false;
        }
        for (int end = Math.min(chunks.count + CHUNKS, chunks.from.length); chunks.count < end; chunks.count++) {
            ChunkCoordinate chunk = (ChunkCoordinate) chunks.from[chunks.count];
            chunks.to[chunks.count] = Blocks.at(chunk.getX(), chunk.getZ());
        }
        if (chunks.count == chunks.from.length) {
            this.chunksLeft.remove();
        }
        return true;
    }

    /** Lets go of what is left of a reading that failed. */
    void forgetChunks() {
        this.chunksLeft.clear();
    }

    /**
     * Returns what makes the facts of all that was read here. Ask it on another thread, once {@link #readChunks} has read everything.
     *
     * @param worlds the names of the worlds of which anything shows
     */
    @NotNull Supplier<LandFacts> land(@NotNull Land land, @NotNull Set<String> worlds) {
        LandFacts.Kind kind = kind(land.getLandType());
        Nation nation = land.getNation();
        LandCategory ofLand = land.getCategory();
        String category = ofLand == null ? null : ofLand.getName();
        String title = this.wantsTitle ? land.getTitleMessage(null) : null;
        LandFacts.Spot spawn = publicSpawn(land);
        double upkeep = this.wantsUpkeep ? land.getUpkeepCosts() : 0;
        boolean isOfServer = kind == LandFacts.Kind.ADMIN;
        UUID owner = isOfServer ? null : land.getOwnerUID();
        Supplier<Facts> facts = facts(land, owner, isOfServer ? land.getMembersAmount() : land.getPlayersAmount());
        boolean isListed = !isOfServer || this.newer.isListed(land);
        String nationId = nation == null ? null : this.newer.id(nation);
        ItemIcon icon = this.wantsIcon ? ItemReader.icon(this.newer.icon(land), this.showsOwners ? null : owner) : null;
        Map<String, Chunks> chunks = chunks(land, worlds);
        return () -> {
            Map<String, Blocks> blocks = new HashMap<>();
            chunks.forEach((world, there) -> blocks.put(world, Blocks.of(there.to)));
            return new LandFacts(facts.get(), kind, isListed, nationId, spawn, PlainText.of(category), PlainText.of(title), icon,
                    upkeep > 0 ? upkeep : null, blocks);
        };
    }

    /** The same for a nation. */
    @NotNull Supplier<NationFacts> nation(@NotNull Nation nation) {
        Land capital = nation.getCapital();
        String id = this.newer.id(capital);
        Supplier<Facts> facts = facts(nation, kind(capital.getLandType()) == LandFacts.Kind.ADMIN ? null : nation.getOwnerUID(),
                nation.getPlayersAmount());
        return () -> new NationFacts(facts.get(), id);
    }

    private static @NotNull LandFacts.Kind kind(@NotNull LandType type) {
        if (type == LandType.ADMIN) {
            return LandFacts.Kind.ADMIN;
        }
        return type == LandType.CAMP ? LandFacts.Kind.CAMP : LandFacts.Kind.LAND;
    }

    /** @param owner null for one of the server, whose owner is nobody in particular */
    private @NotNull Supplier<Facts> facts(@NotNull MemberHolder of, @Nullable UUID owner, int members) {
        String id = this.newer.id(of);
        String name = of.getName();
        String tag = this.wantsTag ? of.getTag() : null;
        String level = of.getLevel().getName();
        String coloured = of.getColorName();
        // What Lands has for web maps can be one colour for all, as its owner chose, so the colour of the name comes first
        Integer fill = of.getWebMapFillColor();
        Integer onMaps = fill == null ? of.getWebMapBorderColor() : fill;
        long founded = of.getCreationTime();
        Double bank = this.wantsBank ? of.getBalance() : null;
        List<UUID> people = this.wantsNames ? List.copyOf(of.getTrustedPlayers()) : List.of();
        List<String> allies = this.wantsAllies ? ids(of.getAllies()) : List.of();
        List<String> enemies = this.wantsEnemies ? ids(of.getEnemies()) : List.of();
        return () -> {
            Integer ofName = colour(coloured);
            Integer colour = ofName == null && onMaps != null ? Integer.valueOf(onMaps & ALL_COLOURS) : ofName;
            return new Facts(id, PlainText.of(name), PlainText.of(tag), colour, owner, members, founded, PlainText.of(level), bank, people, allies, enemies);
        };
    }

    private @NotNull List<String> ids(@NotNull Collection<? extends MemberHolder> of) {
        return of.stream().map(this.newer::id).toList();
    }

    private @Nullable Integer colour(@NotNull String name) {
        if (this.colours.size() > MOST_NAMES) {
            this.colours.clear();
        }
        return this.colours.computeIfAbsent(name, any -> Optional.ofNullable(PlainText.colourOf(name))).orElse(null);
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

    private @NotNull Map<String, Chunks> chunks(@NotNull Land land, @NotNull Set<String> worlds) {
        Map<String, Chunks> chunks = new HashMap<>();
        for (Container container : land.getContainers()) {
            String world = container.getWorld().getName();
            if (worlds.contains(world)) {
                Chunks there = new Chunks(container.getChunks().toArray());
                chunks.put(world, there);
                this.chunksLeft.add(there);
            }
        }
        return chunks;
    }
}
