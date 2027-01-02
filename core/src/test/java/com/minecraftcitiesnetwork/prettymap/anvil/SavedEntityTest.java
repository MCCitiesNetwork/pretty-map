package com.minecraftcitiesnetwork.prettymap.anvil;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SavedEntityTest {

    private static @NotNull SavedEntity read(int version, @NotNull Map<String, Object> entity) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        TestWorld.writeFact(new DataOutputStream(bytes), "", Map.of("DataVersion", version, "Entities", List.of(entity)));
        return new ChunkNbt().entities(ByteBuffer.wrap(bytes.toByteArray())).getFirst();
    }

    private static @NotNull String said(@NotNull Object text) {
        return DisplayText.of(text, "center", DisplayText.USUAL_WIDTH, DisplayText.USUAL_BACKGROUND, -1, false, "fixed").written();
    }

    @Test
    void textsOfOldWorldsAreJson() throws IOException {
        String json = "{\"text\":\"Hello\",\"color\":\"red\"}";
        Map<String, Object> now = Map.of("text", "Hello", "color", "red");
        Assertions.assertEquals(said(now), said(read(4189, Map.of("id", "minecraft:text_display", "text", json)).facts().get("text")));
        Assertions.assertEquals(said(json), said(read(4325, Map.of("id", "minecraft:text_display", "text", json)).facts().get("text")), "somebody wrote just that");
        SavedEntity below = read(4189, Map.of("id", "minecraft:block_display", "Passengers", List.of(Map.of("id", "minecraft:text_display", "text", json))));
        List<?> riders = (List<?>) below.facts().get("Passengers");
        Assertions.assertEquals(said(now), said(((Map<?, ?>) riders.getFirst()).get("text")), "of one that rides on another, too");
    }
}
