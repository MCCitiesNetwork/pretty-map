package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.plotsquared.core.PlotSquared;
import com.plotsquared.core.configuration.Settings;
import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.location.Location;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import com.plotsquared.core.plot.PlotAreaType;
import com.plotsquared.core.plot.PlotCluster;
import com.plotsquared.core.plot.PlotId;
import com.plotsquared.core.plot.PlotManager;
import com.plotsquared.core.plot.Rating;
import com.plotsquared.core.plot.flag.FlagContainer;
import com.plotsquared.core.plot.flag.implementations.DenyTeleportFlag;
import com.plotsquared.core.plot.flag.implementations.DescriptionFlag;
import com.plotsquared.core.plot.flag.implementations.DoneFlag;
import com.plotsquared.core.plot.flag.implementations.HideInfoFlag;
import com.plotsquared.core.plot.flag.implementations.PriceFlag;
import com.plotsquared.core.plot.flag.implementations.ServerPlotFlag;
import com.plotsquared.core.plot.flag.implementations.UntrustedVisitFlag;
import com.plotsquared.core.util.EconHandler;
import com.plotsquared.core.util.PlotExpression;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Copies what PlotSquared knows. Main thread only, as it keeps most of that in maps that no other thread may read. Never asks which
 * plots are merged together or which one is the first of them: to answer that, PlotSquared may repair its plots and write its database.
 */
final class PlotReader {

    private static final int[] SIDES = {PlotFacts.NORTH, PlotFacts.EAST, PlotFacts.SOUTH, PlotFacts.WEST};
    /** The best rating, and the best one where people rate several things. */
    private static final int BEST = 10;
    private static final int BEST_OF_SEVERAL = 8;
    /** So many plots somebody may have, to find out whether the next one always costs the same. */
    private static final double SOME = 7;

    private final PlotSettings settings;

    PlotReader(@NotNull PlotSettings settings) {
        this.settings = settings;
    }

    /** What flags say about a plot. */
    private record Flags(double price, long done, @NotNull String description, boolean isOfServer, boolean hidesInfo, boolean canVisit) {

        private static @NotNull Flags of(@NotNull FlagContainer from) {
            return new Flags(from.getFlag(PriceFlag.class).getValue(), seconds(from.getFlag(DoneFlag.class).getValue()),
                    from.getFlag(DescriptionFlag.class).getValue(), from.getFlag(ServerPlotFlag.class).getValue(),
                    from.getFlag(HideInfoFlag.class).getValue(), from.getFlag(UntrustedVisitFlag.class).getValue()
                    && switch (from.getFlag(DenyTeleportFlag.class).getValue()) {
                        case NONE, MEMBERS, TRUSTED -> true;
                        default -> false;
                    });
        }
    }

    /** One plot area, with what is the same for most of its plots. */
    final class Area {

        private final PlotArea area;
        private final AreaFacts facts;
        private final Flags usual;
        private final boolean hasPrices;
        private final boolean hasClusters;

        private Area(@NotNull PlotArea area) {
            this.area = area;
            this.usual = Flags.of(area.getFlagContainer());
            this.hasClusters = !area.getClusters().isEmpty();
            this.hasPrices = canPay(area);
            // Areas that are the whole world have no first and last plot
            boolean isPart = area.getType() == PlotAreaType.PARTIAL;
            PlotId first = area.getMin();
            PlotId last = area.getMax();
            this.facts = new AreaFacts(area.getWorldName(), area.getId() == null ? "" : area.getId(), new ArrayList<>(),
                    PlotGrid.find((x, y) -> land(PlotId.of(x, y))), new AreaFacts.Limits(isPart
                    ? new Rectangle(first.getX(), first.getY(), last.getX() + 1, last.getY() + 1) : null, area.getBorder(false)), claimPrice());
        }

        /** All that is known of the area, with the plots that were read so far. */
        @NotNull AreaFacts facts() {
            return this.facts;
        }

        private @NotNull Rectangle land(@NotNull PlotId id) {
            PlotManager manager = this.area.getPlotManager();
            Location bottom = manager.getPlotBottomLocAbs(id);
            Location top = manager.getPlotTopLocAbs(id);
            return new Rectangle(bottom.getX(), bottom.getZ(), top.getX() + 1, top.getZ() + 1);
        }

        private double claimPrice() {
            PlotExpression price = this.area.getPrices().get("claim");
            if (price == null || !this.hasPrices) {
                return 0;
            }
            double now = price.evaluate(0);
            return now == price.evaluate(1) && now == price.evaluate(SOME) ? now : 0;
        }

        void read(@NotNull Plot plot) {
            UUID owner = plot.getOwnerAbs();
            if (owner == null) {
                return;
            }
            boolean[] isMerged = plot.getMerged();
            int merged = 0;
            for (int side = 0; side < SIDES.length; side++) {
                merged |= isMerged[side] ? SIDES[side] : 0;
            }
            PlotId id = plot.getId();
            Flags flags = plot.getFlagContainer().getFlagMap().isEmpty() ? this.usual : Flags.of(plot.getFlagContainer());
            PlotCluster cluster = this.hasClusters ? plot.getCluster() : null;
            boolean showsTrusted = PlotReader.this.settings.showsTrusted();
            this.facts.plots().add(new PlotFacts(id.getX(), id.getY(), this.facts.grid() == null ? land(id) : this.facts.grid().of(id.getX(), id.getY()),
                    merged, flags.isOfServer || owner.equals(DBFunc.SERVER) ? null : owner, plot.getAlias(), plot.getTimestamp(),
                    showsTrusted ? players(plot.getTrusted()) : List.of(), showsTrusted ? players(plot.getMembers()) : List.of(),
                    PlotReader.this.settings.showsDenied() ? players(plot.getDenied()) : List.of(), this.hasPrices ? flags.price : 0, flags.done,
                    flags.description, cluster == null ? "" : Objects.requireNonNullElse(cluster.getName(), ""), flags.hidesInfo, flags.canVisit,
                    rating(plot.getSettings().getRatings().values())));
        }
    }

    /** Whether prices count there. */
    private static boolean canPay(@NotNull PlotArea area) {
        try {
            EconHandler economy = PlotSquared.platform().econHandler();
            return economy.isEnabled(area) && economy.isSupported();
        } catch (NullPointerException ex) {
            // PlotSquared looks for the money of the server only once the server has started, and never when it was loaded after that
            return false;
        }
    }

    @NotNull Area area(@NotNull PlotArea area) {
        return new Area(area);
    }

    private static @NotNull List<UUID> players(@NotNull Set<UUID> players) {
        if (players.isEmpty()) {
            return List.of();
        }
        // Without a stream, as there are several of these for each plot
        UUID[] all = players.toArray(new UUID[0]);
        for (int i = 0; i < all.length; i++) {
            all[i] = all[i].equals(DBFunc.EVERYONE) ? PlotCards.EVERYBODY : all[i];
        }
        return List.of(all);
    }

    private static long seconds(@NotNull String done) {
        try {
            return done.isEmpty() ? 0 : Long.parseLong(done);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static @Nullable PlotFacts.Rating rating(@NotNull Collection<Integer> ratings) {
        if (ratings.isEmpty()) {
            return null;
        }
        List<Rating> all = ratings.stream().map(Rating::new).toList();
        if (Settings.Ratings.USE_LIKES) {
            return new PlotFacts.Rating(all.stream().filter(Rating::getLike).count() / (double) all.size(), 1, true);
        }
        return new PlotFacts.Rating(all.stream().mapToDouble(Rating::getAverageRating).average().orElse(0),
                Settings.Ratings.CATEGORIES == null || Settings.Ratings.CATEGORIES.isEmpty() ? BEST : BEST_OF_SEVERAL, false);
    }
}
