package com.minecraftcitiesnetwork.prettymap.lands;

import org.jetbrains.annotations.NotNull;

/** The layers of the module. */
enum LandLayer {
    LANDS("lands", "Lands", true), NATIONS("nations", "Nations", false);

    private final String setting;
    private final String usualName;
    private final boolean isUsuallyShown;

    LandLayer(@NotNull String setting, @NotNull String usualName, boolean isUsuallyShown) {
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
