package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BannerBookTest {

    @TempDir
    private Path folder;

    @Test
    void designsAfterADamagedPlaceNeverPassForOthers() throws IOException {
        Path file = this.folder.resolve("banners.log");
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            all.add("white red=pattern_" + i);
        }
        BannerBook book = new BannerBook(file, design -> Assertions.fail());
        book.write(all.subList(0, 100), 0);
        book.write(all, 100);
        List<String> read = new ArrayList<>();
        Assertions.assertEquals(book.salt(), new BannerBook(file, read::add).salt());
        Assertions.assertEquals(all, read);
        new NoteFile(file).remove(new ChunkPlace(1, 0));
        read.clear();
        BannerBook again = new BannerBook(file, read::add);
        Assertions.assertEquals(all.subList(0, 256), read);
        Assertions.assertNotEquals(book.salt(), again.salt(), "browsers know the others under these numbers");
        read.add("black");
        again.write(read, 256);
        List<String> last = new ArrayList<>();
        Assertions.assertEquals(again.salt(), new BannerBook(file, last::add).salt());
        Assertions.assertEquals(read, last);
    }
}
