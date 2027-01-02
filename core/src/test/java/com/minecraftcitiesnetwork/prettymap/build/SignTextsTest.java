package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.city.SeenSigns;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignTextsTest {

    private final SignTexts texts = new SignTexts(Path.of("nowhere"), new byte[] {1, 2, 3});

    @Test
    void onlyWhichSidesGlowIsNotedOfASign() {
        List<BlockDetail> noted = this.texts.withoutText(List.of(new BlockDetail(3, 5, 0, BlockDetail.SIGN + "red*\none\fblack\ntwo"),
                new BlockDetail(2, 5, 0, BlockDetail.SIGN + "red\none\fblack*\ntwo"), new BlockDetail(1, 5, 0, BlockDetail.SIGN + "red*\none\fblack*\ntwo"),
                new BlockDetail(4, 5, 0, BlockDetail.SIGN + "red\none")));
        Assertions.assertEquals(List.of(1, 2, 3, 4), noted.stream().map(BlockDetail::x).toList(), "in the same order however they were found");
        Assertions.assertEquals(List.of(SeenSigns.FRONT_GLOWS + SeenSigns.BACK_GLOWS, SeenSigns.BACK_GLOWS, SeenSigns.FRONT_GLOWS, 0),
                noted.stream().map(sign -> SignTexts.glowOf(sign.look())).toList());
        Assertions.assertTrue(noted.stream().noneMatch(sign -> sign.look().contains("one") || sign.look().contains("two")));
    }
}
