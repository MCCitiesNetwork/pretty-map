package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LandIconsTest {

    private static final Icon GEM = icon("test:gem", "");
    private static final Icon HEAD = icon("test:gem", Icon.PLAYER + "Steve");

    @TempDir
    private Path pack;
    private final Map<String, byte[]> shelf = new TreeMap<>();
    private byte[] skin;
    private int edition = 1;
    private int drawings;
    private final LandIcons icons = new LandIcons(new LandIcons.Packs() {
        @Override
        public int edition() {
            return LandIconsTest.this.edition;
        }

        @Override
        public int draw(Consumer<ItemPictures> use) throws IOException {
            LandIconsTest.this.drawings++;
            if (LandIconsTest.this.edition > 0) {
                try (Assets assets = new Assets(List.of(LandIconsTest.this.pack), Logger.getAnonymousLogger())) {
                    use.accept(new ItemPictures(assets));
                }
            }
            return LandIconsTest.this.edition;
        }
    }, head -> this.skin, (name, png) -> {
        this.shelf.put(name, png);
        return "own." + name;
    }, Logger.getAnonymousLogger());

    private static Icon icon(String item, String head) {
        return new Icon(new ItemLook(item, ItemPictures.PLACE, 0, -1), head);
    }

    @BeforeEach
    void write() throws IOException {
        Files.createDirectories(this.pack.resolve("assets/test/items"));
        Files.createDirectories(this.pack.resolve("assets/test/models"));
        Files.createDirectories(this.pack.resolve("assets/test/textures"));
        Files.writeString(this.pack.resolve("assets/test/items/gem.json"), "{\"model\": {\"type\": \"model\", \"model\": \"test:gem\"}}");
        Files.writeString(this.pack.resolve("assets/test/models/gem.json"),
                "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"test:gem\"}}");
        paint(0xff3070b0);
    }

    private void paint(int colour) throws IOException {
        BufferedImage picture = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 100; i++) {
            picture.setRGB(3 + i % 10, 3 + i / 10, colour);
        }
        ImageIO.write(picture, "png", this.pack.resolve("assets/test/textures/gem.png").toFile());
    }

    private String look(Icon icon, String kind) {
        this.icons.begin();
        String name = this.icons.of(icon, kind);
        return this.icons.draw() ? this.icons.of(icon, kind) : name;
    }

    @Test
    void eachIsDrawnOnceForEachKindOfLand() {
        String land = look(GEM, LandSettings.LAND);
        Assertions.assertTrue(land.matches("own\\.lands-item-[0-9a-f]{24}"), land);
        Assertions.assertEquals(land, look(GEM, LandSettings.LAND));
        Assertions.assertEquals(1, this.drawings);
        Assertions.assertFalse(this.icons.isBehind());
        Assertions.assertNotEquals(land, look(GEM, LandSettings.CAPITAL));
        Assertions.assertEquals(2, this.shelf.size());
    }

    @Test
    void whatNobodyCanDrawIsNotTriedAgain() {
        Assertions.assertNull(look(icon("test:unknown", ""), LandSettings.LAND));
        Assertions.assertNull(look(icon("test:unknown", ""), LandSettings.LAND));
        Assertions.assertEquals(1, this.drawings);
        Assertions.assertFalse(this.icons.isBehind());
    }

    @Test
    void aHeadWaitsForItsSkinWithoutHoldingUpOthers() {
        Assertions.assertNull(look(HEAD, LandSettings.LAND));
        Assertions.assertEquals(0, this.drawings);
        Assertions.assertTrue(this.icons.isBehind());
        this.skin = new byte[] {1};
        Assertions.assertNull(look(HEAD, LandSettings.LAND), "that is no skin");
        Assertions.assertFalse(this.icons.isBehind());
        Assertions.assertNotNull(look(GEM, LandSettings.LAND));
    }

    @Test
    void otherPacksGiveOtherPicturesUnderOtherNames() throws IOException {
        this.edition = -1;
        Assertions.assertNull(look(GEM, LandSettings.LAND), "there is no map yet");
        this.edition = 1;
        Assertions.assertTrue(this.icons.isBehind());
        String before = look(GEM, LandSettings.LAND);
        paint(0xffb07030);
        this.edition = 2;
        Assertions.assertTrue(this.icons.isBehind());
        Assertions.assertNotEquals(before, look(GEM, LandSettings.LAND));
    }
}
