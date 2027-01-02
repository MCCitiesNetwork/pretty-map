package com.minecraftcitiesnetwork.prettymap.nexo;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataAdapterContext;
import org.bukkit.persistence.PersistentDataContainer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NotesTest {

    private final Notes notes = new Notes();

    /** Notes as the server keeps them: equal when the same is written there. */
    private static @NotNull PersistentDataContainer container(@NotNull Map<String, String> all) {
        return (PersistentDataContainer) Proxy.newProxyInstance(NotesTest.class.getClassLoader(), new Class<?>[] {PersistentDataContainer.class},
                (self, method, with) -> switch (method.getName()) {
                    case "getAdapterContext" -> (PersistentDataAdapterContext) () -> container(new TreeMap<>());
                    case "getKeys" -> Set.copyOf(all.keySet().stream().map(NamespacedKey::fromString).toList());
                    case "remove" -> all.remove(with[0].toString());
                    case "copyTo" -> {
                        all.forEach((key, value) -> ((PersistentDataContainer) with[0]).set(NamespacedKey.fromString(key), null, value));
                        yield null;
                    }
                    case "set" -> all.put(with[0].toString(), (String) with[2]);
                    case "serializeToBytes" -> all.toString().getBytes(StandardCharsets.UTF_8);
                    case "hashCode" -> all.hashCode();
                    case "equals" -> with[0] instanceof PersistentDataContainer && with[0].toString().equals(all.toString());
                    case "toString" -> all.toString();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static @NotNull PersistentDataContainer of(@NotNull String... notes) {
        Map<String, String> all = new TreeMap<>();
        for (int i = 0; i < notes.length; i += 2) {
            all.put(notes[i], notes[i + 1]);
        }
        return container(all);
    }

    @Test
    void onlyWhatIsSeenCounts() throws IOException {
        Piece.Values sofa = this.notes.of(of("nexo:furniture", "sofa"));
        Assertions.assertEquals(sofa, this.notes.of(of("nexo:furniture", "sofa", "nexo:evolution", "7", "other:owner", "somebody")));
        Assertions.assertNotEquals(sofa, this.notes.of(of("nexo:furniture", "sofa", "nexo:furniture_dye", "red")));
    }

    @Test
    void theSameNotesAreReadOnlyOnce() throws IOException {
        Assertions.assertSame(this.notes.of(of("nexo:furniture", "sofa")), this.notes.of(of("nexo:furniture", "sofa")));
    }

    @Test
    void whatIsWrittenLaterIsSeen() throws IOException {
        PersistentDataContainer piece = of("nexo:furniture", "sofa");
        Piece.Values before = this.notes.of(piece);
        piece.set(new NamespacedKey("nexo", "furniture_dye"), null, "red");
        Assertions.assertNotEquals(before, this.notes.of(piece));
        Assertions.assertEquals(before, this.notes.of(of("nexo:furniture", "sofa")));
    }
}
