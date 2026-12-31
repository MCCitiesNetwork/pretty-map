package com.minecraftcitiesnetwork.prettymap.plotsquared;

import org.jetbrains.annotations.NotNull;

/** The layers of the module, in the order in which they are drawn. */
enum PlotLayer {
    PLOTS("plots", "Plots", true), FOR_SALE("for-sale", "Plots for sale", false), FREE("free-plots", "Free plots", false);

    private final String setting;
    private final String usualName;
    private final boolean isUsuallyShown;

    PlotLayer(@NotNull String setting, @NotNull String usualName, boolean isUsuallyShown) {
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
