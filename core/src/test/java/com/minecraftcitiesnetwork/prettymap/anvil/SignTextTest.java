package com.minecraftcitiesnetwork.prettymap.anvil;

import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

final class SignTextTest {

    private static String front(String... json) {
        List<Object> lines = Arrays.stream(json).map(line -> SignText.tree(JsonParser.parseString(line))).toList();
        String look = SignText.look(SignText.of("black", false, lines), null);
        if (look == null) {
            return null;
        }
        SignText[] sides = SignText.sides(look);
        Assertions.assertNull(sides[1]);
        Assertions.assertEquals(look, SignText.look(sides[0], null), "it can be read again");
        return look.substring("sign:black\n".length());
    }

    @Test
    void partsKeepTheStyleOfWhatTheyLieIn() {
        Assertions.assertEquals("§#ffaa00;Gold §l#ff5555;red§#ffaa00; gold", front(
                "{'text':'Gold ','color':'gold','extra':[{'text':'red','color':'red','bold':true},' gold']}"));
        Assertions.assertEquals("§#123abc;first, second", front("[{'text':'first','color':'#123ABC'},', second']"));
        Assertions.assertEquals("plain§o;leaning§nm;both", front("['plain',{'text':'leaning','italic':true},{'text':'both','underlined':true,'strikethrough':true}]"));
    }

    @Test
    void oldLettersForStylesCountAsInTheGame() {
        Assertions.assertEquals("§#0000aa;[Buy]\n§l#ff5555;Big§#55ff55;small", front("'§1[Buy]'", "'§c§lBig§asmall'"));
        Assertions.assertEquals("§#ffaa00;a§l#ffaa00;b§#ffaa00;c", front("{'text':'a§lb§rc','color':'gold'}"), "back to the style of the part");
        Assertions.assertEquals("a", front("'a§'"));
    }

    @Test
    void nothingButLettersComesThrough() {
        Assertions.assertNull(front("{'translate':'block.minecraft.stone'}", "{'keybind':'key.jump'}", "{'selector':'@a'}", "{'text':'   '}"));
        Assertions.assertEquals("instead", front("{'translate':'x.y','fallback':'instead','hover_event':{'action':'show_text','value':'hidden'}}"));
        Assertions.assertEquals("abc", front("'a\\nb\\u0000\\fc'"), "no line and no side can begin within a line");
        Assertions.assertEquals("a      b", front("{'text':'a','extra':[{'text':'secret','obfuscated':true},'b']}"), "what the game keeps scrambled is not told");
        Assertions.assertEquals("x".repeat(64), front("'" + "x".repeat(5000) + "'"));
        Assertions.assertEquals("1\n2\n3\n4", front("'1'", "'2'", "'3'", "'4'", "'5'"));
        Assertions.assertNull(front("{'extra':[".repeat(100) + "'deep'" + "]}".repeat(100)));
    }

    @Test
    void bothSidesHaveTheirOwnColour() {
        SignText front = SignText.of("red", true, List.of("one"));
        SignText back = SignText.of("no such colour", false, List.of("", "two"));
        String look = SignText.look(front, back);
        Assertions.assertEquals("sign:red*\none\fblack\n\ntwo", look);
        Assertions.assertArrayEquals(new SignText[] {front, back}, SignText.sides(look));
        Assertions.assertArrayEquals(new SignText[] {null, back}, SignText.sides(SignText.look(null, back)));
        Assertions.assertNull(SignText.look(null, null));
    }
}
