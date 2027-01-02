package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.steps.KeptMarkers.Found;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.util.ArrayList;
import java.util.List;
import me.ryanhamshire.GriefPrevention.Claim;
import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;

/** Copies what is shown out of GriefPrevention, which changes its claims on the main thread. For that thread only. */
final class ClaimReader {

    private final ClaimSettings settings;
    private final ShapedClaims shaped = ShapedClaims.find();

    ClaimReader(@NotNull ClaimSettings settings) {
        this.settings = settings;
    }

    /** Whether claims in this world may show at all. */
    boolean mayShow(@NotNull Where world) {
        return this.settings.filter().mayShow(world.names());
    }

    /** Adds a claim and its parts, as far as they show. */
    void read(@NotNull List<Found<Land>> to, @NotNull Claim claim, @NotNull Where where) {
        String key = String.valueOf(claim.getID());
        to.add(new Found<>(key, where, key, land(claim, key, false)));
        if (this.settings.showsSubdivisions()) {
            addParts(to, claim, where, key, key);
        }
    }

    /** Parts of parts are there with GriefPrevention3D only. */
    private void addParts(@NotNull List<Found<Land>> to, @NotNull Claim of, @NotNull Where where, @NotNull String whole, @NotNull String key) {
        for (Claim part : of.children) {
            String keyOfPart = key + "/" + part.getID();
            to.add(new Found<>(whole, where, keyOfPart, land(part, keyOfPart, true)));
            addParts(to, part, where, whole, keyOfPart);
        }
    }

    private @NotNull Land land(@NotNull Claim claim, @NotNull String key, boolean isPart) {
        Location low = claim.getLesserBoundaryCorner();
        Location high = claim.getGreaterBoundaryCorner();
        boolean hasHeights = this.shaped.hasHeights(claim);
        List<Shape.Corner> outline = this.shaped.outline(claim);
        return new Land(key, String.valueOf(claim.getID()), claim.getOwnerID(), isPart, claim.children.size(),
                outline == null ? Outline.ofBox(low.getBlockX(), low.getBlockZ(), high.getBlockX(), high.getBlockZ()) : outline,
                low.getBlockY(), hasHeights ? high.getBlockY() : low.getWorld().getMaxHeight() - 1, hasHeights,
                this.settings.showsTrusted() ? trust(claim) : Trust.NOBODY);
    }

    private static @NotNull Trust trust(@NotNull Claim claim) {
        ArrayList<String> builders = new ArrayList<>();
        ArrayList<String> containers = new ArrayList<>();
        ArrayList<String> accessors = new ArrayList<>();
        ArrayList<String> managers = new ArrayList<>();
        claim.getPermissions(builders, containers, accessors, managers);
        return new Trust(managers, builders, containers, accessors);
    }
}
