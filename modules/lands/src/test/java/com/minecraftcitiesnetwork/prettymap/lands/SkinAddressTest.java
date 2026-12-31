package com.minecraftcitiesnetwork.prettymap.lands;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SkinAddressTest {

    private static String profile(String address) {
        return Base64.getEncoder().encodeToString(("{\"textures\": {\"CAPE\": {\"url\": \"http://textures.minecraft.net/texture/cafe\"}, \"SKIN\": {\"url\": \""
                + address + "\"}}}").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aProfileNamesItsSkin() {
        Assertions.assertEquals("12ab", SkinAddress.inProfile(profile("http://textures.minecraft.net/texture/12ab")));
        Assertions.assertEquals("12ab", SkinAddress.inProfile(profile("https://textures.minecraft.net/texture/12ab")));
    }

    @Test
    void noOtherAddressIsEverTaken() {
        for (String other : new String[] {"http://10.0.0.1/texture/12ab", "https://textures.minecraft.net.example.org/texture/12ab",
                "https://textures.minecraft.net/texture/../12ab", "https://textures.minecraft.net/texture/12ab?x", "https://a@textures.minecraft.net/texture/12ab", ""}) {
            Assertions.assertNull(SkinAddress.inProfile(profile(other)), other);
            Assertions.assertNull(SkinAddress.inAnswer("{\"skin\": \"" + other + "\"}"), other);
        }
        for (String broken : new String[] {"", "!", "bm90aGluZw==", "e30=", "W10=", "eyJ0ZXh0dXJlcyI6IFtdfQ=="}) {
            Assertions.assertNull(SkinAddress.inProfile(broken), broken);
        }
    }

    @Test
    void severalWebsitesAreUnderstood() {
        String playerDb = "{\"code\": \"player.found\", \"data\": {\"player\": {\"username\": \"Steve\", \"properties\": [{\"name\": \"textures\", \"value\": \""
                + profile("http://textures.minecraft.net/texture/12ab") + "\"}]}}, \"success\": true}";
        Assertions.assertEquals("12ab", SkinAddress.inAnswer(playerDb));
        String mojang = "{\"id\": \"1\", \"name\": \"Steve\", \"properties\": [{\"name\": \"textures\", \"value\": \""
                + profile("http://textures.minecraft.net/texture/34cd") + "\"}]}";
        Assertions.assertEquals("34cd", SkinAddress.inAnswer(mojang));
        Assertions.assertEquals("56ef", SkinAddress.inAnswer("{\"cape\": {\"url\": \"https://textures.minecraft.net/texture/cafe\"},"
                + " \"skin_texture\": \"https://textures.minecraft.net/texture/56ef\"}"));
        Assertions.assertEquals("78", SkinAddress.inAnswer("{\"textures\": {\"skin\": {\"url\": \"https://textures.minecraft.net/texture/78\"}}}"));
    }

    @Test
    void anAnswerWithoutASkinIsNone() {
        for (String answer : new String[] {"", "<html>", "null", "[]", "{\"success\": false}", "{\"skin\": null}", "{\"cape\": \"https://textures.minecraft.net/texture/cafe\"}"}) {
            Assertions.assertNull(SkinAddress.inAnswer(answer), answer);
        }
    }
}
