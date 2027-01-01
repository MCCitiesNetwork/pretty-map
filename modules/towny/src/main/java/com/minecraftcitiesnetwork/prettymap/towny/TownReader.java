package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.settings.PlainText;
import com.palmergames.bukkit.towny.TownyEconomyHandler;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.object.Government;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.PlotGroup;
import com.palmergames.bukkit.towny.object.Position;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownyWorld;
import com.palmergames.bukkit.towny.object.WorldCoord;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Copies what is shown out of Towny. Whatever must not be told is not even asked for.
 *
 * <p>One of these is for one look. A town or nation can have thousands of residents, so {@link #readPeople} brings those of large
 * ones later, some at a time.
 *
 * <p>Towny keeps town blocks in maps that any thread may read, and changes them on several threads itself, so
 * {@link #land} may run anywhere. Everything else is for the main thread.
 */
final class TownReader {

    /** How many residents to read in one step. */
    private static final int PEOPLE = 50;
    private static final int DIGITS = 6;

    /** Whoever is still to be read of a town or nation. */
    private record People(@NotNull Iterator<Resident> left, @NotNull Function<Resident, List<String>> ranksOf, @NotNull List<String> names,
                          @NotNull Map<String, List<String>> ranks) {
    }

    private final TownSettings settings;
    private final boolean wantsNames;
    private final boolean wantsRanks;
    private final boolean wantsBank;
    private final boolean wantsUpkeep;
    private final Deque<People> peopleLeft = new ArrayDeque<>();

    TownReader(@NotNull TownSettings settings) {
        this.settings = settings;
        TownTexts texts = settings.texts();
        this.wantsNames = settings.showsResidents() && texts.want("names");
        this.wantsRanks = settings.showsResidents() && texts.want("ranks");
        this.wantsBank = settings.showsMoney() && texts.want("bank");
        this.wantsUpkeep = settings.showsMoney() && texts.want("upkeep");
    }

    /** Reads some of the residents of what was read before. Returns whether there were any. */
    boolean readPeople() {
        People people = this.peopleLeft.peek();
        if (people == null) {
            return false;
        }
        readSome(people);
        if (!people.left.hasNext()) {
            this.peopleLeft.remove();
        }
        return true;
    }

    private void readSome(@NotNull People people) {
        for (int i = 0; i < PEOPLE && people.left.hasNext(); i++) {
            Resident resident = people.left.next();
            if (resident.isNPC()) {
                continue;
            }
            if (this.wantsNames) {
                people.names.add(resident.getName());
            }
            if (this.wantsRanks) {
                for (String rank : people.ranksOf.apply(resident)) {
                    people.ranks.computeIfAbsent(rank, key -> new ArrayList<>()).add(resident.getName());
                }
            }
        }
    }

    /** All but its land, which {@link #land} knows. */
    @NotNull TownFacts town(@NotNull Town town) {
        Nation nation = town.getNationOrNull();
        TownyWorld world = town.getHomeblockWorld();
        boolean isRuined = town.isRuined();
        Facts facts = facts(town, isRuined ? null : town.getMayor(), town.getNumResidents(), TownySettings.isConfigAllowingPublicTownSpawnTravel(),
                this.wantsNames || this.wantsRanks ? town.getResidents() : List.of(), Resident::getTownRanks,
                this.settings.showsMoney() ? money(town, town.isTaxPercentage(), this.wantsUpkeep ? TownySettings.getTownUpkeepCost(town) : 0) : null,
                town.getAlliesUUIDs(), town.getEnemiesUUIDs());
        return new TownFacts(facts, nation == null ? null : nation.getUUID(), town.isCapital(), isRuined ? town.getRuinedTime() : null,
                this.settings.showsLeaders() ? town.getFounder() : null, town.isForSale() ? town.getForSalePrice() : null,
                new TownFacts.Rules(!town.isAdminDisabledPVP() && (town.isPVP() || world.isForcePVP()), town.isFire() || world.isForceFire(),
                        town.hasMobs() || town.isAdminEnabledMobs() || world.isForceTownMobs(), town.isExplosion() || world.isForceExpl()), Map.of());
    }

    @NotNull NationFacts nation(@NotNull Nation nation) {
        Town capital = nation.getCapital();
        Facts facts = facts(nation, nation.hasKing() ? nation.getKing() : null, 0, TownySettings.isConfigAllowingPublicNationSpawnTravel(),
                this.wantsNames || this.wantsRanks ? nation.getResidents() : List.of(), Resident::getNationRanks,
                this.settings.showsMoney() ? money(nation, nation.isTaxPercentage(), this.wantsUpkeep ? TownySettings.getNationUpkeepCost(nation) : 0) : null,
                nation.getAlliesUUIDs(), nation.getEnemiesUUIDs());
        return new NationFacts(facts, capital == null ? null : capital.getUUID());
    }

    private @NotNull Facts facts(@NotNull Government of, @Nullable Resident leader, int residents, boolean canVisit,
                                 @NotNull Collection<Resident> people, @NotNull Function<Resident, List<String>> ranksOf,
                                 @Nullable Facts.Money money, @NotNull List<UUID> allies, @NotNull List<UUID> enemies) {
        List<String> names = this.wantsNames ? new ArrayList<>() : List.of();
        Map<String, List<String>> ranks = this.wantsRanks ? new HashMap<>() : Map.of();
        if (people.size() <= PEOPLE) {
            // As in most towns. A step of its own would take longer than reading them
            readSome(new People(people.iterator(), ranksOf, names, ranks));
        } else {
            // Towny changes its own list
            this.peopleLeft.add(new People(List.copyOf(people).iterator(), ranksOf, names, ranks));
        }
        boolean isTold = this.settings.showsLeaders() && leader != null && !leader.isNPC();
        return new Facts(of.getUUID(), of.getName(), this.settings.hasColoursOfTowny() ? colour(of) : null, isTold ? leader.getName() : null,
                residents, of.getRegistered(), of.isOpen(), of.isPublic(), of.isNeutral(), canVisit, of.isPublic() ? spot(of.spawnPosition()) : null,
                of.getBoard(), money, names, ranks, List.copyOf(allies), List.copyOf(enemies));
    }

    /** Another plugin may have a say in this, as Towny asks all of them. */
    private static @Nullable Integer colour(@NotNull Government of) {
        String code = of.getMapColorHexCode();
        int first = code != null && code.startsWith("#") ? 1 : 0;
        if (code == null || code.length() - first != DIGITS) {
            return null;
        }
        for (int i = first; i < code.length(); i++) {
            if (!HexFormat.isHexDigit(code.charAt(i))) {
                return null;
            }
        }
        return HexFormat.fromHexDigits(code, first, code.length());
    }

    private static @Nullable Facts.Spot spot(@Nullable Position spawn) {
        return spawn == null ? null : new Facts.Spot(spawn.world().getName(), spawn.x(), spawn.y(), spawn.z());
    }

    /** Towny knows what was in a bank a while ago, and finds out what is there now on a thread of its own. */
    private @NotNull Facts.Money money(@NotNull Government of, boolean isShare, double upkeep) {
        return new Facts.Money(this.wantsBank && TownyEconomyHandler.isActive() ? of.getAccount().getCachedBalance() : null,
                of.getTaxes(), isShare, upkeep > 0 ? upkeep : null);
    }

    /** @param worlds the names of the worlds of which anything shows */
    @NotNull TownFacts land(@NotNull Town of, @NotNull TownFacts town, @NotNull Set<String> worlds) {
        Map<String, Land> land = new HashMap<>();
        for (Map.Entry<WorldCoord, TownBlock> entry : of.getTownBlockMap().entrySet()) {
            WorldCoord place = entry.getKey();
            if (worlds.contains(place.getWorldName())) {
                land.computeIfAbsent(place.getWorldName(), world -> new Land()).add(entry.getValue(), Blocks.at(place.getX(), place.getZ()));
            }
        }
        Map<String, TownFacts.Land> done = new HashMap<>();
        land.forEach((world, there) -> done.put(world, new TownFacts.Land(Blocks.of(Arrays.copyOf(there.blocks, there.count)), there.plots, there.outposts)));
        return new TownFacts(town.facts(), town.nation(), town.isCapital(), town.ruined(), town.founder(), town.price(), town.rules(), done);
    }

    /** What was found of a town in one world so far. */
    private final class Land {

        private long[] blocks = new long[16];
        private int count;
        private final List<TownFacts.Plot> plots = new ArrayList<>();
        private final Set<Long> outposts = new HashSet<>();

        private void add(@NotNull TownBlock block, long at) {
            if (this.count == this.blocks.length) {
                this.blocks = Arrays.copyOf(this.blocks, this.count * 2);
            }
            this.blocks[this.count++] = at;
            if (block.isOutpost()) {
                this.outposts.add(at);
            }
            PlotKinds kinds = TownReader.this.settings.plots();
            PlotGroup group = block.getPlotObjectGroup();
            double price = group == null ? block.getPlotPrice() : group.getPrice();
            boolean isForSale = kinds.showsForSale() && price >= 0;
            if (isForSale || kinds.shows(block.getTypeName())) {
                Resident owner = TownReader.this.settings.showsResidents() ? block.getResidentOrNull() : null;
                String name = group == null ? block.getName() : group.getName();
                this.plots.add(new TownFacts.Plot(at, block.getType().getFormattedName(), PlainText.of(name).replace('_', ' '),
                        isForSale ? price : null, group == null ? null : group.getUUID(), owner == null ? null : owner.getName()));
            }
        }
    }
}
