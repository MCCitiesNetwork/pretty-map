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
import com.plotsquared.core.plot.flag.implementations.DenyTeleportFlag;
import com.plotsquared.core.plot.flag.implementations.DescriptionFlag;
import com.plotsquared.core.plot.flag.implementations.DoneFlag;
import com.plotsquared.core.plot.flag.implementations.HideInfoFlag;
import com.plotsquared.core.plot.flag.implementations.PriceFlag;
import com.plotsquared.core.plot.flag.implementations.ServerPlotFlag;
import com.plotsquared.core.plot.flag.implementations.UntrustedVisitFlag;
import com.plotsquared.core.util.EconHandler;
import com.plotsquared.core.util.PlotExpression;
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

    /** @param plots goes into it as it is, to be filled later */
    @NotNull AreaFacts area(@NotNull PlotArea area, @NotNull List<PlotFacts> plots) {
        String part = area.getId();
        // Areas that are the whole world have no first and last plot
        PlotId first = area.getType() == PlotAreaType.PARTIAL ? area.getMin() : null;
        PlotId last = area.getType() == PlotAreaType.PARTIAL ? area.getMax() : null;
        Rectangle ids = first == null || last == null ? null : new Rectangle(first.getX(), first.getY(), last.getX() + 1, last.getY() + 1);
        PlotManager manager = area.getPlotManager();
        return new AreaFacts(area.getWorldName(), part == null ? "" : part, plots, this.settings.mostFree() == 0 ? null
                : PlotGrid.find((x, y) -> land(manager, PlotId.of(x, y))), new AreaFacts.Limits(ids, area.getBorder(false)), claimPrice(area));
    }

    private static @NotNull Rectangle land(@NotNull PlotManager manager, @NotNull PlotId id) {
        Location bottom = manager.getPlotBottomLocAbs(id);
        Location top = manager.getPlotTopLocAbs(id);
        return new Rectangle(bottom.getX(), bottom.getZ(), top.getX() + 1, top.getZ() + 1);
    }

    /** Whether plots cost anything there, and somebody can pay it. */
    private static boolean hasPrices(@NotNull PlotArea area) {
        EconHandler economy = PlotSquared.platform().econHandler();
        return economy.isEnabled(area) && economy.isSupported();
    }

    private static double claimPrice(@NotNull PlotArea area) {
        PlotExpression price = area.getPrices().get("claim");
        if (price == null || !hasPrices(area)) {
            return 0;
        }
        double now = price.evaluate(0);
        return now == price.evaluate(1) && now == price.evaluate(SOME) ? now : 0;
    }

    /** Null for a plot without an owner. */
    @Nullable PlotFacts plot(@NotNull PlotArea area, @NotNull Plot plot) {
        UUID owner = plot.getOwnerAbs();
        if (owner == null) {
            return null;
        }
        boolean[] isMerged = plot.getMerged();
        int merged = 0;
        for (int side = 0; side < SIDES.length; side++) {
            merged |= isMerged[side] ? SIDES[side] : 0;
        }
        boolean isOfServer = owner.equals(DBFunc.SERVER) || plot.getFlag(ServerPlotFlag.class);
        PlotCluster cluster = area.getClusters().isEmpty() ? null : plot.getCluster();
        double price = plot.getFlag(PriceFlag.class);
        return new PlotFacts(plot.getId().getX(), plot.getId().getY(), land(area.getPlotManager(), plot.getId()), merged, isOfServer ? null : owner,
                plot.getAlias(), plot.getTimestamp(), this.settings.showsTrusted() ? players(plot.getTrusted()) : List.of(),
                this.settings.showsTrusted() ? players(plot.getMembers()) : List.of(),
                this.settings.showsDenied() ? players(plot.getDenied()) : List.of(), price > 0 && hasPrices(area) ? price : 0,
                seconds(plot.getFlag(DoneFlag.class)), plot.getFlag(DescriptionFlag.class), cluster == null ? "" : Objects.requireNonNullElse(cluster.getName(), ""),
                plot.getFlag(HideInfoFlag.class), canVisit(plot), rating(plot.getSettings().getRatings().values()));
    }

    private static @NotNull List<UUID> players(@NotNull Set<UUID> players) {
        return players.stream().map(player -> player.equals(DBFunc.EVERYONE) ? PlotCards.EVERYBODY : player).toList();
    }

    private static long seconds(@NotNull String done) {
        try {
            return done.isEmpty() ? 0 : Long.parseLong(done);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static boolean canVisit(@NotNull Plot plot) {
        return plot.getFlag(UntrustedVisitFlag.class) && switch (plot.getFlag(DenyTeleportFlag.class)) {
            case NONE, MEMBERS, TRUSTED -> true;
            default -> false;
        };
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
