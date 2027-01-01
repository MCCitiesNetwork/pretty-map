package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the owner of the server lets everybody see of all towns and nations. Nothing else may reach a card, not even as a part
 * of a number or a list.
 */
final class Realm {

    /** How much of a nation is shown. */
    record Sums(int towns, int residents, int blocks) {

        private static final Sums NONE = new Sums(0, 0, 0);

        private @NotNull Sums and(@NotNull Sums more) {
            return new Sums(this.towns + more.towns, this.residents + more.residents, this.blocks + more.blocks);
        }
    }

    private final ShownFilter filter;
    private final Map<UUID, TownFacts> towns = new HashMap<>();
    private final Map<UUID, NationFacts> nations = new HashMap<>();
    /** By the name of the world. */
    private final Map<String, List<TownFacts>> ofWorlds = new LinkedHashMap<>();
    private final Map<UUID, Integer> blocks = new HashMap<>();
    private final Map<UUID, Sums> sums = new HashMap<>();

    /** @param worlds all names of each world, the usual one first */
    Realm(@NotNull ShownFilter filter, @NotNull List<List<String>> worlds, @NotNull List<TownFacts> towns,
          @NotNull List<NationFacts> nations) {
        this.filter = filter;
        nations.forEach(nation -> this.nations.put(nation.facts().id(), nation));
        for (List<String> world : worlds) {
            String name = world.getFirst();
            List<TownFacts> shown = new ArrayList<>();
            for (TownFacts town : towns) {
                TownFacts.Land land = town.land().get(name);
                if (land != null && land.blocks().count() > 0 && (filter.showsAll() || filter.shows(world, entries(town), List.of()))) {
                    shown.add(town);
                    this.towns.put(town.facts().id(), town);
                    this.blocks.merge(town.facts().id(), land.blocks().count(), Integer::sum);
                }
            }
            this.ofWorlds.put(name, shown);
        }
        for (TownFacts town : this.towns.values()) {
            if (town.nation() != null) {
                this.sums.merge(town.nation(), new Sums(1, town.facts().residents(), blocks(town)), Sums::and);
            }
        }
    }

    /** What an entry in the settings can call it. */
    private @NotNull List<String> entries(@NotNull TownFacts town) {
        List<String> entries = new ArrayList<>(entries("town:", town.facts()));
        NationFacts nation = town.nation() == null ? null : this.nations.get(town.nation());
        if (nation != null) {
            entries.addAll(entries("nation:", nation.facts()));
        }
        return entries;
    }

    private static @NotNull List<String> entries(@NotNull String kind, @NotNull Facts of) {
        return List.of(kind + of.name(), kind + of.title(), kind + of.id());
    }

    @NotNull List<TownFacts> townsIn(@NotNull String world) {
        return this.ofWorlds.getOrDefault(world, List.of());
    }

    int blocks(@NotNull TownFacts town) {
        return this.blocks.getOrDefault(town.facts().id(), 0);
    }

    @NotNull Sums sums(@NotNull NationFacts nation) {
        return this.sums.getOrDefault(nation.facts().id(), Sums.NONE);
    }

    /** Null when there is none that may be shown there. */
    @Nullable NationFacts nation(@NotNull List<String> world, @Nullable UUID id) {
        NationFacts nation = id == null ? null : this.nations.get(id);
        return nation != null && (this.filter.showsAll() || this.filter.shows(world, entries("nation:", nation.facts()), List.of())) ? nation : null;
    }

    /** Null when nobody may see it anywhere. */
    @Nullable TownFacts town(@Nullable UUID id) {
        return id == null ? null : this.towns.get(id);
    }
}
