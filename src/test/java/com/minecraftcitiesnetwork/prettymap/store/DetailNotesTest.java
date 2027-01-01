package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.logging.Logger;
import java.util.zip.DeflaterOutputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DetailNotesTest {

    private static final ChunkPlace REGION = new ChunkPlace(-3, 7);

    @TempDir
    private Path folder;

    private DetailNotes.@NotNull Note read(@NotNull String name) throws IOException {
        Map<ChunkPlace, DetailNotes.Note> all = DetailNotes.ofBlocks(this.folder.resolve(name)).read(Logger.getLogger("test"));
        Assertions.assertEquals(Set.of(REGION), all.keySet());
        return all.get(REGION);
    }

    @Test
    void whatWasNotedComesBack() throws IOException {
        Random random = new Random(5);
        List<BlockDetail> all = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            all.add(new BlockDetail(random.nextInt(), random.nextInt(-64, 320), random.nextInt(-60_000_000, 60_000_000),
                    List.of("skin:12", "banner:red=creeper", "sign:red\nä 中\f").get(i % 3) + i));
        }
        all.add(new BlockDetail(Integer.MIN_VALUE, Integer.MAX_VALUE, 0, "skin:"));
        DetailNotes.ofBlocks(this.folder).write(Map.of(REGION, new DetailNotes.Note(7, 9, all)));
        DetailNotes.Note note = read("");
        Assertions.assertEquals(7, note.area());
        Assertions.assertEquals(9, note.readAt());
        Assertions.assertEquals(all.size(), note.details().size());
        Assertions.assertEquals(Set.copyOf(all), Set.copyOf(note.details()));
        DetailNotes.ofBlocks(this.folder).write(Map.of(REGION, new DetailNotes.Note(7, 9, List.of())));
        Assertions.assertEquals(List.of(), read("").details());
        BitSet ahead = new BitSet();
        ahead.set(3);
        ahead.set(1023);
        DetailNotes.ofBlocks(this.folder).write(Map.of(REGION, new DetailNotes.Note(7, 9, all, ahead)));
        Assertions.assertEquals(ahead, read("").ahead());
        Assertions.assertEquals(all.size(), read("").details().size());
        DetailNotes.ofBlocks(this.folder).write(Map.of(REGION, new DetailNotes.Note(7, 9, List.of(), ahead)));
        Assertions.assertEquals(new DetailNotes.Note(7, 9, List.of(), ahead), read(""));
    }

    @Test
    void notesOfOlderVersionsAreRead() throws IOException {
        List<BlockDetail> all = List.of(new BlockDetail(-1500, 70, 3600, "skin:12ab"), new BlockDetail(-1501, -3, 3601, "player:Steve"));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream head = new DataOutputStream(bytes);
        head.writeInt(5);
        head.writeInt(6);
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeInt(all.size());
            for (BlockDetail detail : all) {
                out.writeInt(detail.x());
                out.writeInt(detail.y());
                out.writeInt(detail.z());
                out.writeUTF(detail.look());
            }
        }
        new NoteFile(this.folder.resolve("heads.log")).put(REGION, bytes.toByteArray());
        Assertions.assertEquals(new DetailNotes.Note(5, 6, all), read(""));
    }
}
