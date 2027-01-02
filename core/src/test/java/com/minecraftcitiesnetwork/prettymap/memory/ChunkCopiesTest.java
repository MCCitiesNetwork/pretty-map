package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ChunkCopiesTest {

    private static final ChunkPlace CHUNK = new ChunkPlace(3, -4);
    private static final ChunkPlace OTHER = new ChunkPlace(5, 6);

    /** Happens while a copy is being read, as if the main thread did it. */
    private Runnable meanwhile = () -> { };
    private final ChunkCopies<String> copies = new ChunkCopies<>(this::read);

    private @NotNull List<ChunkSection> read(@NotNull String copy) {
        this.meanwhile.run();
        if (copy.equals("bad")) {
            throw new IllegalStateException("made up by a test");
        }
        return List.of(new ChunkSection(0, new String[] {copy}, null));
    }

    private @NotNull String kind(@NotNull ChunkPlace place) {
        List<ChunkSection> sections = this.copies.blocks(place);
        return sections == null ? "file" : sections.getFirst().kinds()[0];
    }

    @Test
    void aCopyIsReadOnceAndKept() {
        this.copies.add(CHUNK, "stone");
        Assertions.assertEquals("file", kind(CHUNK));
        Assertions.assertEquals(List.of(CHUNK), List.copyOf(this.copies.read()));
        Assertions.assertEquals(List.of(), List.copyOf(this.copies.read()));
        Assertions.assertEquals("stone", kind(CHUNK));
        this.copies.forget(CHUNK);
        Assertions.assertEquals("file", kind(CHUNK));
    }

    @Test
    void aChunkThatIsUnloadedWhileItIsReadStaysAway() {
        this.copies.add(CHUNK, "stone");
        this.meanwhile = () -> this.copies.forget(CHUNK);
        Assertions.assertEquals(List.of(), List.copyOf(this.copies.read()));
        Assertions.assertEquals("file", kind(CHUNK));
    }

    @Test
    void othersAreKeptWhenOneIsUnloaded() {
        this.copies.add(CHUNK, "stone");
        this.copies.add(OTHER, "gold");
        this.meanwhile = () -> this.copies.forget(CHUNK);
        Assertions.assertTrue(this.copies.read().contains(OTHER));
        Assertions.assertEquals("gold", kind(OTHER));
        Assertions.assertEquals("file", kind(CHUNK));
    }

    @Test
    void aNewerCopyThatComesMeanwhileIsReadNext() {
        this.copies.add(CHUNK, "stone");
        this.meanwhile = () -> {
            this.meanwhile = () -> { };
            this.copies.forget(CHUNK);
            this.copies.add(CHUNK, "gold");
        };
        this.copies.read();
        Assertions.assertNotEquals("stone", kind(CHUNK));
        this.copies.read();
        Assertions.assertEquals("gold", kind(CHUNK));
    }

    /** Whichever comes first: there are good ones before and after the bad one. */
    @Test
    void whatWasReadIsStillNamedWhenAnotherCannotBeRead() {
        Set<ChunkPlace> good = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            good.add(new ChunkPlace(i, i));
            this.copies.add(new ChunkPlace(i, i), "stone");
        }
        this.copies.add(CHUNK, "bad");
        Assertions.assertThrows(IllegalStateException.class, this.copies::read);
        Assertions.assertEquals(good, Set.copyOf(this.copies.read()));
        Assertions.assertEquals(List.of(), List.copyOf(this.copies.read()));
        good.forEach(place -> Assertions.assertEquals("stone", kind(place)));
        Assertions.assertEquals("file", kind(CHUNK));
    }
}
