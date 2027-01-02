package com.minecraftcitiesnetwork.prettymap.players;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.minecraftcitiesnetwork.prettymap.steps.ClassesAhead;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Pose;
import org.bukkit.profile.PlayerTextures;
import org.jetbrains.annotations.NotNull;

/**
 * Does once what happens when somebody opens the map, with a made-up player and without telling anybody. Otherwise the first look would
 * take many times as long as any other, and on the main thread, just when somebody plays.
 */
final class Rehearsal {

    static final UUID NOBODY = new UUID(0, 1);

    private Rehearsal() {
    }

    /** For any thread but the main one. @param nobody belongs to no player, so any thread may ask it */
    static void run(@NotNull PlayerProfile nobody) {
        ClassesAhead.load(PlayerWatch.class, Scene.class, PlayerFaces.class, MountReader.class, Horse.class, PlayerTextures.class);
        nobody.getTextures().getSkin();
        tell();
    }

    /** What pages hear when somebody comes, and when they move. */
    private static void tell() {
        PlayerNews news = new PlayerNews(new LiveFeed());
        news.tell(List.of(rider(0)), List.of(mount(0)));
        news.tell(List.of(rider(1)), List.of(mount(1)));
    }

    private static @NotNull Spot rider(int x) {
        return Spot.of(NOBODY, "", "", x, 0, 0, 0, Doing.of(false, false, false, false, Pose.STANDING));
    }

    private static @NotNull Mount mount(int x) {
        return new Mount(0, "", "", x, 0, 0, 0, 0, List.of(new Mount.Rider(NOBODY, 0)));
    }
}
