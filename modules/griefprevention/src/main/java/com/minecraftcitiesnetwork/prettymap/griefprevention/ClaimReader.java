package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;

/** Copies what is shown out of GriefPrevention, which changes its claims on the main thread. For that thread only. */
final class ClaimReader {

    private final ClaimSettings settings;
    private final ShapedClaims shaped = ShapedClaims.find();

    ClaimReader(@NotNull ClaimSettings settings) {
        this.settings = settings;
    }

    /** Worlds without a claim that shows are there as well, or the last claim of a world would stay on the map. */
    @NotNull Map<World, List<Land>> read(@NotNull List<World> worlds) {
        Map<World, List<Land>> claims = new HashMap<>();
        worlds.forEach(world -> claims.put(world, new ArrayList<>()));
        Set<World> hidden = worlds.stream().filter(world -> !this.settings.filter().mayShow(ClaimMap.names(world)))
                .collect(Collectors.toSet());
        for (Claim claim : GriefPrevention.instance.dataStore.getClaims()) {
            World world = claim.getLesserBoundaryCorner().getWorld();
            List<Land> ofWorld = claims.get(world);
            if (ofWorld == null || hidden.contains(world)) {
                continue;
            }
            String key = String.valueOf(claim.getID());
            ofWorld.add(land(claim, key, false));
            if (this.settings.showsSubdivisions()) {
                addParts(ofWorld, claim, key);
            }
        }
        return claims;
    }

    /** Parts of parts are there with GriefPrevention3D only. */
    private void addParts(@NotNull List<Land> to, @NotNull Claim of, @NotNull String key) {
        for (Claim part : of.children) {
            String keyOfPart = key + "/" + part.getID();
            to.add(land(part, keyOfPart, true));
            addParts(to, part, keyOfPart);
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
