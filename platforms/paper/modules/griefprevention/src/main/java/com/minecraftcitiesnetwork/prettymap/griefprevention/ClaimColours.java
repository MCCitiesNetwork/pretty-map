package com.minecraftcitiesnetwork.prettymap.griefprevention;

import java.awt.Color;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Which colour a claim has.
 *
 * @param isOneForEachOwner whether owners without a choice of their own get a colour made from their UUID
 * @param ofOwners by the name in small letters or the UUID
 * @param ofClaims by the number of the claim
 */
record ClaimColours(int claims, int adminClaims, int subdivisions, boolean isOneForEachOwner,
                    @NotNull Map<String, Integer> ofOwners, @NotNull Map<String, Integer> ofClaims) {

    /** Steps of this part of the circle around the colours keep them well apart. */
    private static final float GOLDEN = .618034f;

    int of(@NotNull Land claim, @NotNull Names names) {
        Integer chosen = this.ofClaims.get(claim.id());
        if (chosen != null) {
            return chosen;
        }
        if (claim.isPart()) {
            return this.subdivisions;
        }
        return claim.owner() == null ? this.adminClaims : ofOwner(claim.owner(), names);
    }

    private int ofOwner(@NotNull UUID owner, @NotNull Names names) {
        if (!this.ofOwners.isEmpty()) {
            Integer chosen = this.ofOwners.get(owner.toString());
            if (chosen == null) {
                chosen = names.of(owner).map(name -> this.ofOwners.get(name.toLowerCase(Locale.ROOT))).orElse(null);
            }
            if (chosen != null) {
                return chosen;
            }
        }
        // Strong and light, so that all of them stand out from the land
        return this.isOneForEachOwner ? Color.HSBtoRGB((owner.hashCode() & 0xFFFF) * GOLDEN, .8f, 1) & 0xFFFFFF : this.claims;
    }
}
