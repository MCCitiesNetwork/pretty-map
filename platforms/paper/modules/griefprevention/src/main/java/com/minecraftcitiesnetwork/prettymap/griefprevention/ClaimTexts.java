package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** The words that the owner of the server wants for each kind of claim. */
record ClaimTexts(@NotNull String claim, @NotNull String adminClaim, @NotNull String subdivision,
                  @NotNull List<String> details) {

    @NotNull CardText of(@NotNull Land claim) {
        return new CardText(claim.isPart() ? this.subdivision : claim.owner() == null ? this.adminClaim : this.claim,
                this.details);
    }
}
