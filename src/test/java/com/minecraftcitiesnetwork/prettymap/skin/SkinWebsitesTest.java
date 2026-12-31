package com.minecraftcitiesnetwork.prettymap.skin;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SkinWebsitesTest {

    private final List<String> problems = new ArrayList<>();

    @Test
    void nobodyAsksMojangUnlessTheOwnerWantsIt() {
        SkinWebsites usual = SkinWebsites.of(null, null, this.problems::add);
        Assertions.assertEquals(SkinWebsites.USUAL, usual);
        for (String address : List.of(usual.players(), usual.skins())) {
            Assertions.assertFalse(address.contains("mojang") || address.contains("minecraft.net"), address);
        }
        String mojang = "https://textures.minecraft.net/texture/{skin}";
        Assertions.assertEquals(mojang, SkinWebsites.of(null, mojang, this.problems::add).skins());
        Assertions.assertEquals(List.of(), this.problems);
    }

    @Test
    void whatMakesNoSenseIsTheUsualOne() {
        Assertions.assertEquals(SkinWebsites.USUAL, SkinWebsites.of("https://example.org/{skin}", "https://example.org/{player}", this.problems::add));
        Assertions.assertEquals(List.of("heads-from has to be an address with {player} in it, or none",
                "skins-from has to be an address with {skin} in it, or none"), this.problems);
    }

    @Test
    void withNoneNobodyIsAsked() {
        SkinWebsites noPlayers = SkinWebsites.of("none", null, this.problems::add);
        Assertions.assertTrue(noPlayers.canTell(false));
        Assertions.assertFalse(noPlayers.canTell(true));
        SkinWebsites noSkins = SkinWebsites.of(null, " none ", this.problems::add);
        Assertions.assertFalse(noSkins.canTell(false) || noSkins.canTell(true));
        Assertions.assertEquals(SkinWebsites.NONE, SkinWebsites.of("", "none", this.problems::add));
    }
}
