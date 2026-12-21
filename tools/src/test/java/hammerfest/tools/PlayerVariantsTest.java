package hammerfest.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PlayerVariantsTest {

    /** Forme du chapeau d'Igorette réduite : un tracé du cône, puis la fleur après un changement de styles. */
    private static final String HAT_SHAPE = ""
            + "    <item type=\"DefineShape2Tag\" forceWriteAsLong=\"true\" shapeId=\"423\">\n"
            + "      <shapes type=\"SHAPEWITHSTYLE\" numFillBits=\"3\" numLineBits=\"0\">\n"
            + "        <shapeRecords>\n"
            + "          <item type=\"StyleChangeRecord\" fillStyle1=\"1\" stateMoveTo=\"true\" stateNewStyles=\"false\"/>\n"
            + "          <item type=\"StraightEdgeRecord\" deltaX=\"90\" deltaY=\"22\" note=\"cone\"/>\n"
            + "          <item type=\"StyleChangeRecord\" fillStyle0=\"0\" stateMoveTo=\"true\" stateNewStyles=\"true\">\n"
            + "            <fillStyles/>\n"
            + "          </item>\n"
            + "          <item type=\"StraightEdgeRecord\" deltaX=\"5\" deltaY=\"7\" note=\"fleur\"/>\n"
            + "          <item type=\"EndShapeRecord\"/>\n"
            + "        </shapeRecords>\n"
            + "      </shapes>\n"
            + "    </item>\n";

    /** Clip des chapeaux figé sur une image (FreezeNested.rewrite) : placements accumulés puis l'image affichée. */
    private static final String HAT_CLIP = ""
            + "    <item type=\"DefineSpriteTag\" forceWriteAsLong=\"true\" frameCount=\"1\" hasEndTag=\"true\" spriteId=\"429\">\n"
            + "      <subTags>\n"
            + "        <item type=\"PlaceObject2Tag\" characterId=\"426\" depth=\"1\" placeFlagMove=\"true\"/>\n"
            + "        <item type=\"ShowFrameTag\" forceWriteAsLong=\"false\"/>\n"
            + "      </subTags>\n"
            + "    </item>\n";

    @Test
    void sandetteGetsTheFlowerOnSandysHat(@TempDir Path dir) throws Exception {
        Path xml = dir.resolve("anims-sandette.xml");
        Files.writeString(xml, "<swf>\n" + HAT_SHAPE + HAT_CLIP + "</swf>\n", StandardCharsets.UTF_8);
        PlayerVariants.addFlower(xml);
        String out = Files.readString(xml, StandardCharsets.UTF_8);

        // forme d'origine gardée, copie de la fleur seule (sans le tracé du cône) juste après
        assertTrue(out.contains("shapeId=\"423\""));
        int flower = out.indexOf("shapeId=\"" + PlayerVariants.FLOWER_SHAPE + "\"");
        assertTrue(flower > out.indexOf("shapeId=\"423\""));
        String copy = out.substring(flower, out.indexOf("spriteId=\"429\""));
        assertFalse(copy.contains("note=\"cone\""));
        assertTrue(copy.contains("note=\"fleur\""));
        assertTrue(copy.contains("stateNewStyles=\"true\""));
        assertTrue(copy.contains("EndShapeRecord"));

        // fleur posée au-dessus du chapeau de Sandy, avant l'image affichée
        String clip = out.substring(out.indexOf("spriteId=\"429\""));
        int place = clip.indexOf("characterId=\"" + PlayerVariants.FLOWER_SHAPE + "\" depth=\"3\"");
        assertTrue(place > clip.indexOf("characterId=\"426\""));
        assertTrue(place < clip.indexOf("ShowFrameTag"));
        assertTrue(clip.contains("translateX=\"" + PlayerVariants.FLOWER_X + "\""));
    }

    @Test
    void missingHatShapeIsAnError(@TempDir Path dir) throws Exception {
        Path xml = dir.resolve("anims-sandette.xml");
        Files.writeString(xml, "<swf>\n" + HAT_CLIP + "</swf>\n", StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, () -> PlayerVariants.addFlower(xml));
    }

    @Test
    void translateBitsAreSigned() {
        assertEquals(0, PlayerVariants.translateBits(0, 0));
        assertEquals(9, PlayerVariants.translateBits(240, 0)); // -256..255
        assertEquals(10, PlayerVariants.translateBits(65, 261));
    }
}
