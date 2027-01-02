package com.minecraftcitiesnetwork.prettymap.towny;

import org.jetbrains.annotations.NotNull;

/** The layers of the module. Those with land come before those with plots, so that plots are drawn over it. */
enum TownLayer {
    TOWNS("towns", "Towns", true), NATIONS("nations", "Nations", false), FOR_SALE("for-sale", "Plots for sale", false),
    PLOTS("plots", "Town plots", false);

    private final String setting;
    private final String usualName;
    private final boolean isUsuallyShown;

    TownLayer(@NotNull String setting, @NotNull String usualName, boolean isUsuallyShown) {
        this.setting = setting;
        this.usualName = usualName;
        this.isUsuallyShown = isUsuallyShown;
    }

    /** Its name in the settings and in the id of the layer. */
    @NotNull String setting() {
        return this.setting;
    }

    @NotNull String usualName() {
        return this.usualName;
    }

    boolean isUsuallyShown() {
        return this.isUsuallyShown;
    }
}
