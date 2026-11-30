package hammerfest.tools;

import hammerfest.data.SpriteLibrary;
import hammerfest.json.Jsons;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HdSpritesTest {

    /** Les tests tournent dans assets/ : la table est dans tools/. */
    static final File TABLE = new File("../tools/sprites-hd.txt");

    @Test
    void diamantDuNiveauParfaitEnX4() {
        Map<Integer, Float> anims = HdSprites.parse(TABLE, "anims");
        assertEquals(4f, anims.get(1676)); // hammer_supa_item
        assertTrue(HdSprites.parse(TABLE, "gfx").isEmpty());
    }

    @Test
    void resAbsentDuJsonPourLesAutresClips() {
        SpriteLibrary.Clip c = new SpriteLibrary.Clip();
        assertEquals(1f, c.texelScale());
        assertFalse(Jsons.write(c).contains("res"));
        c.res = 4f;
        assertEquals(4f, Jsons.read(Jsons.write(c), SpriteLibrary.Clip.class).texelScale());
        assertNull(new SpriteLibrary.Clip().res);
    }
}
