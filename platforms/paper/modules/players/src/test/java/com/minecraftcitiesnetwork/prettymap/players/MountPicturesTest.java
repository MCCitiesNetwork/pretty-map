package com.minecraftcitiesnetwork.prettymap.players;

import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MountPicturesTest {

    @Test
    void eachNameLeadsToItsTexture() {
        Map.of("ghast", "ghast/happy_ghast", "harness-light-blue", "equipment/happy_ghast_body/light_blue_harness",
                "chestraft-bamboo", "chest_boat/bamboo", "boat-dark-oak", "boat/dark_oak", "strider-strider-cold", "strider/strider_cold",
                "carpet-trader-llama", "equipment/llama_body/trader_llama", "marks-whitedots", "horse/horse_markings_whitedots",
                "camelsaddle-camel-husk", "equipment/camel_husk_saddle/saddle", "donkey-mule", "horse/mule", "pigsaddle", "equipment/pig_saddle/saddle")
                .forEach((name, texture) -> Assertions.assertEquals("entity/" + texture, MountPictures.texture(name)));
    }

    @Test
    void nothingElseCanBeHad() {
        for (String name : new String[] {"", "-", "creeper", "ghast-red", "boat", "harness", "sheep-red"}) {
            Assertions.assertNull(MountPictures.texture(name), name);
        }
    }
}
