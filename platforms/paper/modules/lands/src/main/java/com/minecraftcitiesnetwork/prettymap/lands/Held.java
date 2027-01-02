package com.minecraftcitiesnetwork.prettymap.lands;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps what pages know while changes are held back, as a claim that shows at once tells where somebody is. For one thread only.
 *
 * <p>Only what Lands itself hides from now on goes at once. That tells no more than that somebody changed a setting. Land that is
 * gone stays until all changes show: whoever gives it up often stands on it.
 */
final class Held {

    private @Nullable Found shown;

    /**
     * What the map is to show now, or null when it stays as it is.
     *
     * @param isShown whether it is time to show all changes
     */
    @Nullable Found next(@NotNull Found now, boolean isShown) {
        if (isShown) {
            return now;
        }
        if (this.shown == null) {
            return null;
        }
        Map<String, LandFacts> lands = new HashMap<>();
        now.lands().forEach(land -> lands.put(land.facts().id(), land));
        boolean isLess = false;
        LandFacts[] left = this.shown.lands().toArray(LandFacts[]::new);
        for (int i = 0; i < left.length; i++) {
            LandFacts land = lands.get(left[i].facts().id());
            if (land != null && hides(land, left[i])) {
                left[i] = without(left[i], land);
                isLess = true;
            }
        }
        return isLess ? new Found(List.of(left), this.shown.nations()) : null;
    }

    /** What pages know, or null while they know nothing. */
    @Nullable Found shown() {
        return this.shown;
    }

    /** Say so only once pages have it. Otherwise what became private would stay when something went wrong on the way. */
    void hasShown(@NotNull Found found) {
        this.shown = found;
    }

    private static boolean hides(@NotNull LandFacts now, @NotNull LandFacts shown) {
        return !now.isPublic() && shown.isPublic() || !now.isListed() && shown.isListed();
    }

    /** A land that is not listed any more may have become one of the server just now, and only those can be left out for that. */
    private static @NotNull LandFacts without(@NotNull LandFacts shown, @NotNull LandFacts now) {
        return new LandFacts(shown.facts(), now.isListed() ? shown.kind() : now.kind(), shown.isListed() && now.isListed(), shown.nation(),
                now.isPublic() ? shown.spawn() : null, shown.category(), shown.title(), shown.icon(), shown.upkeep(), shown.chunks());
    }
}
