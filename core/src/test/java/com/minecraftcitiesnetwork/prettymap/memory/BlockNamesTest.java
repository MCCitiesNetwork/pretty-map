package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BlockNamesTest {

    private final BlockNames names = new BlockNames(
            name -> name.equals("minecraft:lever") ? Map.of("face", "wall", "powered", "false") : Map.of());

    @Test
    void leavesOutWhatIsUsual() {
        Assertions.assertEquals("minecraft:lever", this.names.saved("minecraft:lever", "powered=false,face=wall"));
        Assertions.assertEquals("minecraft:stone", this.names.saved("minecraft:stone", ""));
    }

    @Test
    void namesAllPropertiesInOrderWhenOneIsUnusual() {
        Assertions.assertEquals("minecraft:lever[face=wall,powered=true]",
                this.names.saved("minecraft:lever", "powered=true,face=wall"));
    }

    @Test
    void packsBlocksSoThatTheyUnpackToTheSame() {
        SectionPacker packer = new SectionPacker();
        for (int kinds : new int[] {2, 16, 17, 40}) {
            for (int i = 0; i < 4096; i++) {
                packer.add("kind" + i * 7 % kinds);
            }
            ChunkSection section = packer.take(3, Biomes.PLAINS);
            int[] numbers = new int[4096];
            section.unpack(numbers, IntStream.range(0, section.kinds().length).toArray());
            String[] back = new String[4096];
            String[] wanted = new String[4096];
            for (int i = 0; i < 4096; i++) {
                back[i] = section.kinds()[numbers[i]];
                wanted[i] = "kind" + i * 7 % kinds;
            }
            Assertions.assertArrayEquals(wanted, back);
        }
    }

    @Test
    void needsNoNumbersForOneKind() {
        SectionPacker packer = new SectionPacker();
        for (int i = 0; i < 4096; i++) {
            packer.add("minecraft:air");
        }
        Assertions.assertNull(packer.take(0, Biomes.PLAINS).data());
    }
}
