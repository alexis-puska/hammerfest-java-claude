package hammerfest.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FreezeNestedTest {

    private static final String SHOW = "        <item type=\"ShowFrameTag\" forceWriteAsLong=\"false\"/>\n";

    private static String place(int depth, int id) {
        return "        <item type=\"PlaceObject2Tag\" characterId=\"" + id + "\" depth=\"" + depth
                + "\" placeFlagHasCharacter=\"true\" placeFlagMove=\"false\"/>\n";
    }

    private static String sprite(int id, int frames, String tags) {
        return "    <item type=\"DefineSpriteTag\" forceWriteAsLong=\"true\" frameCount=\"" + frames
                + "\" hasEndTag=\"true\" spriteId=\"" + id + "\">\n      <subTags>\n" + tags + "      </subTags>\n    </item>\n";
    }

    private static SwfLayout layout(Path xml) throws Exception {
        SwfLayout l = new SwfLayout();
        try (InputStream in = Files.newInputStream(xml)) {
            l.parse(in);
        }
        return l;
    }

    /** Mort de Tuberculoz : la bouffée (3 images, removeMovieClip sur la dernière, vide) ne doit pas reboucler. */
    @Test
    void selfRemovingChildIsRemovedFromItsParent(@TempDir Path dir) throws Exception {
        String remove = "        <item type=\"DoActionTag\" actionBytes=\"07" + SwfLayout.REMOVE_MOVIE_CLIP_HEX
                + "00\" forceWriteAsLong=\"true\"/>\n";
        String puff = place(1, 1) + SHOW + SHOW + "        <item type=\"RemoveObject2Tag\" depth=\"1\" forceWriteAsLong=\"false\"/>\n"
                + remove + SHOW;
        Path xml = dir.resolve("t.xml");
        Files.writeString(xml, "<swf type=\"SWF\">\n  <tags>\n" + sprite(2, 3, puff)
                + sprite(3, 8, place(4, 1) + SHOW + place(9, 2) + SHOW + SHOW.repeat(6)) + "  </tags>\n</swf>\n");

        Map<Integer, Map<Integer, Set<Integer>>> finished = FreezeNested.finishedChildren(layout(xml), Set.of());
        assertEquals(Map.of(3, Map.of(4, Set.of(9))), finished, "posée image 2, vide à sa 3e image : image 4 du parent");
        assertTrue(FreezeNested.finishedChildren(layout(xml), Set.of(2)).isEmpty(), "clip figé : rien à retirer");

        assertEquals(1, FreezeNested.removeFinished(xml, finished));
        SwfLayout after = layout(xml);
        assertEquals(8, after.sprites.get(3).frames.size());
        for (int f = 1; f <= 8; f++) {
            assertEquals(f == 2 || f == 3, after.sprites.get(3).frames.get(f - 1).containsKey(9), "bouffée, image " + f);
            assertTrue(after.sprites.get(3).frames.get(f - 1).containsKey(4), "corps gardé, image " + f);
        }
    }
}
