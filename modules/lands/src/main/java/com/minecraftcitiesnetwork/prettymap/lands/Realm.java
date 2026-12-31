package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the owner of the server, and Lands itself, let everybody see of all lands and nations. Nothing else may reach a card, not
 * even as a part of a number or a list.
 */
final class Realm {

    /** How much of a nation is shown. */
    record Sums(int lands, int chunks) {

        private static final Sums NONE = new Sums(0, 0);

        private @NotNull Sums and(@NotNull Sums more) {
            return new Sums(this.lands + more.lands, this.chunks + more.chunks);
        }
    }

    /** What is shown of a land in one world. */
    record Here(@NotNull LandFacts land, @NotNull Blocks chunks) {
    }

    private final LandSettings settings;
    private final Names names;
    /** All that Lands tells of, by id. */
    private final Map<String, LandFacts> all = new HashMap<>();
    private final Map<String, LandFacts> lands = new HashMap<>();
    private final Map<String, NationFacts> nations = new HashMap<>();
    /** By the name of the world. */
    private final Map<String, List<Here>> ofWorlds = new LinkedHashMap<>();
    private final Map<String, Integer> chunks = new HashMap<>();
    private final Map<String, Sums> sums = new HashMap<>();
    /** The nations of lands that nobody is to see. */
    private final Set<String> withHidden = new HashSet<>();

    /** @param worlds all names of each world, the usual one first */
    Realm(@NotNull LandSettings settings, @NotNull Names names, @NotNull List<List<String>> worlds, @NotNull List<LandFacts> lands,
          @NotNull List<NationFacts> nations) {
        this.settings = settings;
        this.names = names;
        lands.forEach(land -> this.all.put(land.facts().id(), land));
        for (NationFacts nation : nations) {
            // Lands lists a nation only with its capital
            LandFacts capital = this.all.get(nation.capital());
            if (capital != null && mayShow(capital)) {
                this.nations.put(nation.facts().id(), nation);
            }
        }
        for (List<String> world : worlds) {
            this.ofWorlds.put(world.getFirst(), landsIn(world, lands));
        }
        for (LandFacts land : lands) {
            if (land.nation() == null) {
                continue;
            }
            if (this.lands.containsKey(land.facts().id())) {
                this.sums.merge(land.nation(), new Sums(1, chunks(land)), Sums::and);
            } else if (!mayShow(land) || !settings.filter().showsAll()) {
                this.withHidden.add(land.nation());
            }
        }
    }

    private @NotNull List<Here> landsIn(@NotNull List<String> world, @NotNull List<LandFacts> lands) {
        List<Here> shown = new ArrayList<>();
        for (LandFacts land : lands) {
            long[] claimed = land.chunks().get(world.getFirst());
            if (claimed != null && claimed.length > 0 && mayShow(land) && shows(world, land)) {
                Here here = new Here(land, Blocks.of(claimed));
                shown.add(here);
                this.lands.put(land.facts().id(), land);
                this.chunks.merge(land.facts().id(), here.chunks.count(), Integer::sum);
            }
        }
        return shown;
    }

    private boolean mayShow(@NotNull LandFacts land) {
        return switch (land.kind()) {
            case LAND -> true;
            case CAMP -> this.settings.showsCamps();
            case ADMIN -> switch (this.settings.adminLands()) {
                case ALL -> true;
                case LISTED -> land.isListed();
                case NONE -> false;
            };
        };
    }

    private boolean shows(@NotNull List<String> world, @NotNull LandFacts land) {
        ShownFilter filter = this.settings.filter();
        if (filter.showsAll()) {
            return true;
        }
        List<String> about = new ArrayList<>(entries("land:", land.facts()));
        NationFacts nation = land.nation() == null ? null : this.nations.get(land.nation());
        if (nation != null) {
            about.addAll(entries("nation:", nation.facts()));
        }
        return filter.shows(world, owners(land.facts()), about);
    }

    /** What an entry in the settings can call it. */
    private static @NotNull List<String> entries(@NotNull String kind, @NotNull Facts of) {
        return List.of(kind + of.name(), kind + of.name().replace(' ', '_'), kind + of.id());
    }

    private @NotNull List<String> owners(@NotNull Facts of) {
        UUID owner = of.owner();
        return owner == null ? List.of() : List.of(owner.toString(), this.names.of(owner));
    }

    @NotNull List<Here> landsIn(@NotNull String world) {
        return this.ofWorlds.getOrDefault(world, List.of());
    }

    int chunks(@NotNull LandFacts land) {
        return this.chunks.getOrDefault(land.facts().id(), 0);
    }

    @NotNull Sums sums(@NotNull NationFacts nation) {
        return this.sums.getOrDefault(nation.facts().id(), Sums.NONE);
    }

    /** Without this, the number of members would tell of lands that are hidden. */
    boolean showsAllOf(@NotNull NationFacts nation) {
        return !this.withHidden.contains(nation.facts().id());
    }

    /** Null when there is none that may be shown there. */
    @Nullable NationFacts nation(@NotNull List<String> world, @Nullable String id) {
        NationFacts nation = id == null ? null : this.nations.get(id);
        return nation != null && (this.settings.filter().showsAll()
                || this.settings.filter().shows(world, owners(nation.facts()), entries("nation:", nation.facts()))) ? nation : null;
    }

    /** Null when nobody may see it anywhere. */
    @Nullable LandFacts land(@NotNull String id) {
        return this.lands.get(id);
    }
}
