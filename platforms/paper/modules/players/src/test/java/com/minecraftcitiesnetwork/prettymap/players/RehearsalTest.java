package com.minecraftcitiesnetwork.prettymap.players;

import com.destroystokyo.paper.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RehearsalTest {

    /** Nobody would notice on a server, as only the first look takes longer then. */
    @Test
    void goesThrough() {
        PlayerTextures textures = PlayerWatchTest.standIn(PlayerTextures.class, name -> given -> null);
        PlayerProfile nobody = PlayerWatchTest.standIn(PlayerProfile.class, name -> given -> textures);
        Assertions.assertDoesNotThrow(() -> Rehearsal.run(nobody));
    }
}
